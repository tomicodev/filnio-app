package local.filehub.android;

import com.jcraft.jsch.Channel;
import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.SftpATTRS;
import com.jcraft.jsch.SftpProgressMonitor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.Vector;
import java.io.InputStream;
import java.io.OutputStream;

final class SftpClient implements RemoteClient {
    interface VerifyHost {
        boolean matches(String host, int port, String fingerprint) throws Exception;
    }

    private final VerifyHost verifier;
    SftpClient(VerifyHost verifier) { this.verifier = verifier; }

    private Session session;
    private ChannelSftp sftp;
    private long lastKeepAliveAt;

    @Override
    public void connect(String host, int port, String username, String password, String privateKey, String passphrase) throws Exception {
        ReadScope.checkCurrent();
        close();
        JSch jsch = new JSch();
        if (privateKey != null && !privateKey.trim().isEmpty()) {
            byte[] key = privateKey.getBytes();
            byte[] phrase = passphrase == null || passphrase.isEmpty() ? null : passphrase.getBytes();
            jsch.addIdentity("filehub-key", key, null, phrase);
        }
        jsch.setHostKeyRepository(new com.jcraft.jsch.HostKeyRepository() {
            public int check(String ignored, byte[] key) {
                try {
                    byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(key);
                    String fingerprint = "SHA256:" + java.util.Base64.getEncoder().withoutPadding().encodeToString(digest);
                    return verifier.matches(host, port, fingerprint) ? OK : CHANGED;
                } catch (Exception error) {
                    return CHANGED;
                }
            }
            public void add(com.jcraft.jsch.HostKey key, com.jcraft.jsch.UserInfo user) { }
            public void remove(String host, String type) { }
            public void remove(String host, String type, byte[] key) { }
            public String getKnownHostsRepositoryID() { return "FILNIO"; }
            public com.jcraft.jsch.HostKey[] getHostKey() { return new com.jcraft.jsch.HostKey[0]; }
            public com.jcraft.jsch.HostKey[] getHostKey(String host, String type) { return getHostKey(); }
        });
        session = jsch.getSession(username, host, port);
        ReadScope.checkCurrent();
        session.setTimeout(20000);
        session.setServerAliveInterval(10000);
        session.setServerAliveCountMax(2);
        if (password != null && !password.isEmpty()) {
            session.setPassword(password);
        }
        Properties config = new Properties();
        config.put("StrictHostKeyChecking", "yes");
        session.setConfig(config);
        session.connect(15000);
        Channel channel = session.openChannel("sftp");
        channel.connect(15000);
        sftp = (ChannelSftp) channel;
        // 既定16では1リクエストずつ往復待ちに近く、遅延のある回線で帯域を使い切れない。
        // 未処理リクエストを増やすと読み出しスループットが大きく伸びる（動画のぶつぶつ対策）。
        try {
            sftp.setBulkRequests(128);
        } catch (Exception ignored) {
        }
    }

    @Override
    public String pwd() throws Exception {
        ensureConnected();
        return sftp.pwd();
    }

    @Override
    public List<FileItem> list(String path) throws Exception {
        ensureConnected();
        Vector<?> entries = sftp.ls(path);
        List<FileItem> items = new ArrayList<>();
        for (Object raw : entries) {
            ChannelSftp.LsEntry entry = (ChannelSftp.LsEntry) raw;
            String name = entry.getFilename();
            if (".".equals(name) || "..".equals(name)) continue;
            String childPath = "/".equals(path) ? "/" + name : path + "/" + name;
            boolean dir = entry.getAttrs().isDir();
            long modified = ((long) entry.getAttrs().getMTime()) * 1000L;
            items.add(new FileItem(name, childPath, dir, entry.getAttrs().getSize(), modified));
        }
        Collections.sort(items, (a, b) -> {
            if (a.directory != b.directory) return a.directory ? -1 : 1;
            return NaturalNameOrder.compare(a.name, b.name);
        });
        return items;
    }

    @Override
    public void mkdir(String path) throws Exception {
        ensureConnected();
        sftp.mkdir(path);
    }

    @Override
    public void rename(String from, String to) throws Exception {
        ensureConnected();
        sftp.rename(from, to);
    }

    @Override
    public void delete(String path, boolean directory) throws Exception {
        ensureConnected();
        if (directory) sftp.rmdir(path);
        else sftp.rm(path);
    }

    @Override
    public void download(String remotePath, String localPath) throws Exception {
        download(remotePath, localPath, null, -1);
    }

    @Override
    public void download(String remotePath, String localPath, RemoteClient.Progress progress, long total) throws Exception {
        ensureConnected();
        sftp.get(remotePath, localPath, monitor(progress, total));
    }

    @Override
    public void copyRange(String remotePath, OutputStream output, long start, long length) throws Exception {
        ensureConnected();
        try (InputStream input = sftp.get(remotePath, null, Math.max(0L, start))) {
            byte[] buffer = new byte[512 * 1024];
            long remaining = length;
            while (remaining > 0) {
                int request = (int) Math.min(buffer.length, remaining);
                int read = input.read(buffer, 0, request);
                if (read < 0) break;
                output.write(buffer, 0, read);
                remaining -= read;
            }
            output.flush();
            if (remaining > 0) throw new java.io.EOFException("Remote stream ended early");
        }
    }

    @Override
    public void upload(String localPath, String remotePath) throws Exception {
        upload(localPath, remotePath, null, -1);
    }

    @Override
    public void upload(String localPath, String remotePath, RemoteClient.Progress progress, long total) throws Exception {
        ensureConnected();
        sftp.put(localPath, remotePath, monitor(progress, total), ChannelSftp.OVERWRITE);
    }

    @Override
    public boolean isDirectory(String path) throws Exception {
        ensureConnected();
        return sftp.stat(path).isDir();
    }

    @Override
    public FileItem stat(String path) throws Exception {
        ensureConnected();
        SftpATTRS attrs = sftp.stat(path);
        int slash = path == null ? -1 : path.lastIndexOf('/');
        String name = slash >= 0 && slash < path.length() - 1 ? path.substring(slash + 1) : path;
        long modified = ((long) attrs.getMTime()) * 1000L;
        return new FileItem(name == null || name.isEmpty() ? path : name, path, attrs.isDir(), attrs.getSize(), modified);
    }

    @Override
    public void close() {
        if (sftp != null) {
            sftp.disconnect();
            sftp = null;
        }
        if (session != null) {
            session.disconnect();
            session = null;
        }
    }

    @Override
    public boolean isConnected() {
        if (session == null || !session.isConnected() || sftp == null || !sftp.isConnected()) return false;
        long now = System.currentTimeMillis();
        if (now - lastKeepAliveAt < 8000L) return true;
        try {
            session.sendKeepAliveMsg();
            lastKeepAliveAt = now;
            return true;
        } catch (Exception ex) {
            close();
            return false;
        }
    }

    @Override
    public String protocol() {
        return "sftp";
    }

    private void ensureConnected() {
        if (!isConnected()) throw new IllegalStateException("SFTP is not connected.");
    }

    private SftpProgressMonitor monitor(RemoteClient.Progress progress, long total) {
        if (progress == null) return null;
        return new SftpProgressMonitor() {
            private long transferred;
            private long expected;

            @Override public void init(int op, String src, String dest, long max) {
                transferred = 0;
                expected = max > 0 ? max : total;
                progress.update(0, expected);
            }

            @Override public boolean count(long count) {
                if (Thread.currentThread().isInterrupted() || (ReadScope.current() != null && ReadScope.current().isCancelled())) return false;
                transferred += count;
                progress.update(transferred, expected);
                return true;
            }

            @Override public void end() {
                progress.update(expected > 0 ? expected : transferred, expected);
            }
        };
    }
}
