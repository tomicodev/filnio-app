package local.filehub.android;

import org.apache.commons.net.ftp.FTP;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPFile;
import org.apache.commons.net.ftp.FTPReply;
import org.apache.commons.net.ftp.FTPSClient;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class FtpClient implements RemoteClient {
    private final boolean secure;
    private final javax.net.ssl.TrustManager trustManager;
    private volatile FTPClient ftp;
    private volatile InputStream activeInput;
    private volatile java.net.Socket activeDataSocket;
    private long lastNoopAt;

    FtpClient(boolean secure) {
        this(secure, null);
    }

    FtpClient(boolean secure, javax.net.ssl.TrustManager trustManager) {
        this.secure = secure;
        this.trustManager = trustManager;
    }

    @Override
    public void connect(String host, int port, String username, String password, String privateKey, String passphrase) throws Exception {
        ReadScope.checkCurrent();
        close();
        ftp = secure ? new FTPSClient(false) {
            @Override protected java.net.Socket _openDataConnection_(String command, String argument) throws java.io.IOException {
                return trackDataSocket(super._openDataConnection_(command, argument));
            }
        } : new FTPClient() {
            @Override protected java.net.Socket _openDataConnection_(String command, String argument) throws java.io.IOException {
                return trackDataSocket(super._openDataConnection_(command, argument));
            }
        };
        ReadScope.checkCurrent();
        ftp.setControlEncoding("UTF-8");
        ftp.setAutodetectUTF8(true);
        if (ftp instanceof FTPSClient) {
            FTPSClient ftps = (FTPSClient) ftp;
            ftps.setTrustManager(trustManager != null ? trustManager : org.apache.commons.net.util.TrustManagerUtils.getDefaultTrustManager(null));
            ftps.setEndpointCheckingEnabled(true);
            // Android Conscrypt / FTP data-channel shutdown interoperates reliably on TLS 1.2.
            ftps.setEnabledProtocols(new String[]{"TLSv1.2"});
        }
        ftp.setConnectTimeout(15000);
        ftp.setDefaultTimeout(20000);
        ftp.setDataTimeout(20000);
        ftp.setControlKeepAliveTimeout(Duration.ofSeconds(10));
        ftp.setControlKeepAliveReplyTimeout(Duration.ofSeconds(5));
        ftp.connect(host, port);
        int reply = ftp.getReplyCode();
        if (!FTPReply.isPositiveCompletion(reply)) {
            throw new IllegalStateException("FTP connect failed: " + reply);
        }
        String cleanUser = username == null || username.trim().isEmpty() ? "anonymous" : username.trim();
        String cleanPassword = password == null ? "" : password;
        if (!ftp.login(cleanUser, cleanPassword)) {
            throw new IllegalStateException("FTP login failed");
        }
        if (ftp instanceof FTPSClient) {
            FTPSClient ftps = (FTPSClient) ftp;
            ftps.execPBSZ(0);
            ftps.execPROT("P");
        }
        ftp.enterLocalPassiveMode();
        ftp.setFileType(FTP.BINARY_FILE_TYPE);
    }

    @Override
    public String pwd() throws Exception {
        ensureConnected();
        String path = ftp.printWorkingDirectory();
        return path == null || path.isEmpty() ? "/" : path;
    }

    @Override
    public List<FileItem> list(String path) throws Exception {
        ensureConnected();
        String cleanPath = normalizePath(path);
        FTPFile[] files = ftp.listFiles(cleanPath);
        List<FileItem> items = new ArrayList<>();
        for (FTPFile file : files) {
            String name = file.getName();
            if (".".equals(name) || "..".equals(name)) continue;
            String childPath = "/".equals(cleanPath) ? "/" + name : cleanPath + "/" + name;
            long modified = file.getTimestamp() == null ? 0L : file.getTimestamp().getTimeInMillis();
            items.add(new FileItem(name, childPath, file.isDirectory(), file.getSize(), modified));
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
        if (!ftp.makeDirectory(normalizePath(path))) throw new IllegalStateException("Cannot create folder");
    }

    @Override
    public void rename(String from, String to) throws Exception {
        ensureConnected();
        if (!ftp.rename(normalizePath(from), normalizePath(to))) throw new IllegalStateException("Cannot rename");
    }

    @Override
    public void delete(String path, boolean directory) throws Exception {
        ensureConnected();
        boolean ok = directory ? ftp.removeDirectory(normalizePath(path)) : ftp.deleteFile(normalizePath(path));
        if (!ok) throw new IllegalStateException("Cannot delete");
    }

    @Override
    public void download(String remotePath, String localPath) throws Exception {
        download(remotePath, localPath, null, -1);
    }

    @Override
    public void download(String remotePath, String localPath, RemoteClient.Progress progress, long total) throws Exception {
        ensureConnected();
        try (OutputStream output = new FileOutputStream(localPath);
             InputStream input = ftp.retrieveFileStream(normalizePath(remotePath))) {
            if (input == null) throw new IllegalStateException("Cannot download");
            copy(input, output, progress, total);
        }
        if (!ftp.completePendingCommand()) throw new IllegalStateException("Download did not complete");
    }

    @Override
    public void copyRange(String remotePath, OutputStream output, long start, long length) throws Exception {
        ensureConnected();
        ftp.setRestartOffset(Math.max(0L, start));
        try (InputStream input = ftp.retrieveFileStream(normalizePath(remotePath))) {
            activeInput = input;
            if (input == null) throw new IllegalStateException("Cannot stream remote file");
            byte[] buffer = new byte[128 * 1024];
            long remaining = length;
            while (remaining > 0) {
                ReadScope.checkCurrent();
                int read = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                if (read < 0) break;
                output.write(buffer, 0, read);
                remaining -= read;
            }
            output.flush();
            if (remaining > 0) throw new java.io.EOFException("Remote stream ended early");
        } finally {
            try {
                ftp.abort();
            } catch (Exception ignored) {
            }
            try {
                ftp.completePendingCommand();
            } catch (Exception ignored) {
            }
            ftp.setRestartOffset(0);
        }
    }

    @Override
    public void upload(String localPath, String remotePath) throws Exception {
        upload(localPath, remotePath, null, -1);
    }

    @Override
    public void upload(String localPath, String remotePath, RemoteClient.Progress progress, long total) throws Exception {
        ensureConnected();
        ftp.setCopyStreamListener(new org.apache.commons.net.io.CopyStreamAdapter() {
            @Override public void bytesTransferred(long transferred, int count, long streamSize) {
                if (progress != null) progress.update(transferred, total);
            }
        });
        try (InputStream input = new FileInputStream(localPath)) {
            if (progress != null) progress.update(0, total);
            // storeFile closes the TLS data socket as well as its stream before awaiting 226.
            if (!ftp.storeFile(normalizePath(remotePath), input)) throw new IllegalStateException("Upload did not complete");
        } finally {
            ftp.setCopyStreamListener(null);
        }
    }

    @Override
    public boolean isDirectory(String path) throws Exception {
        ensureConnected();
        String current = pwd();
        boolean ok = ftp.changeWorkingDirectory(normalizePath(path));
        if (ok) ftp.changeWorkingDirectory(current);
        return ok;
    }

    @Override
    public FileItem stat(String path) throws Exception {
        ensureConnected();
        String cleanPath = normalizePath(path);
        String parent = parent(cleanPath);
        String name = name(cleanPath);
        for (FTPFile file : ftp.listFiles(parent)) {
            if (!name.equals(file.getName())) continue;
            long modified = file.getTimestamp() == null ? 0L : file.getTimestamp().getTimeInMillis();
            return new FileItem(name, cleanPath, file.isDirectory(), file.getSize(), modified);
        }
        if (isDirectory(cleanPath)) return new FileItem(name, cleanPath, true, 0, 0);
        throw new IllegalStateException("Not found: " + path);
    }

    @Override
    public void abort() {
        FTPClient closing = ftp;
        ftp = null;
        // QUIT waits for a reply and does not close the data socket.
        try { if (activeDataSocket != null) activeDataSocket.close(); } catch (Exception ignored) { }
        try { if (activeInput != null) activeInput.close(); } catch (Exception ignored) { }
        try { if (closing != null) closing.disconnect(); } catch (Exception ignored) { }
    }

    @Override
    public void close() {
        if (ftp != null) {
            try {
                if (ftp.isConnected()) ftp.logout();
            } catch (Exception ignored) {
            }
            try {
                if (ftp.isConnected()) ftp.disconnect();
            } catch (Exception ignored) {
            }
            ftp = null;
        }
    }

    @Override
    public boolean isConnected() {
        if (ftp == null || !ftp.isConnected()) return false;
        long now = System.currentTimeMillis();
        if (now - lastNoopAt < 8000L) return true;
        try {
            boolean ok = ftp.sendNoOp();
            lastNoopAt = now;
            if (!ok) close();
            return ok;
        } catch (Exception ex) {
            close();
            return false;
        }
    }

    @Override
    public String protocol() {
        return secure ? "ftps" : "ftp";
    }

    private void ensureConnected() {
        if (!isConnected()) throw new IllegalStateException((secure ? "FTPS" : "FTP") + " is not connected.");
    }

    private java.net.Socket trackDataSocket(java.net.Socket socket) throws java.io.IOException {
        activeDataSocket = socket;
        try { ReadScope.checkCurrent(); return socket; }
        catch (java.io.IOException cancelled) {
            if (socket != null) socket.close();
            throw cancelled;
        }
    }

    private String normalizePath(String path) {
        String value = path == null || path.trim().isEmpty() ? "/" : path.trim();
        return value.startsWith("/") ? value : "/" + value;
    }

    private String parent(String path) {
        int slash = path.lastIndexOf('/');
        return slash <= 0 ? "/" : path.substring(0, slash);
    }

    private String name(String path) {
        int slash = path.lastIndexOf('/');
        return slash >= 0 && slash < path.length() - 1 ? path.substring(slash + 1) : path;
    }

    private void copy(InputStream input, OutputStream output, RemoteClient.Progress progress, long total) throws Exception {
        activeInput = input;
        byte[] buffer = new byte[128 * 1024];
        long transferred = 0;
        if (progress != null) progress.update(0, total);
        int read;
        while ((read = input.read(buffer)) != -1) {
            ReadScope.checkCurrent();
            output.write(buffer, 0, read);
            transferred += read;
            if (progress != null) progress.update(transferred, total);
        }
        output.flush();
        if (progress != null) progress.update(transferred, total);
    }
}
