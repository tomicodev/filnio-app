package local.filehub.android;

import android.media.MediaDataSource;
import android.util.Log;

import java.io.IOException;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

import jcifs.CIFSContext;
import jcifs.config.PropertyConfiguration;
import jcifs.context.BaseContext;
import jcifs.smb.NtlmPasswordAuthenticator;
import jcifs.smb.SmbFile;
import jcifs.smb.SmbFileInputStream;
import jcifs.smb.SmbFileOutputStream;
import jcifs.smb.SmbRandomAccessFile;
import jcifs.smb.FilnioTransportPool;

final class SmbClient implements RemoteClient {
    private static final String TAG = "FILNIOSmb";
    private String host = "";
    private int port = 445;
    private String username = "";
    private String password = "";
    private volatile CIFSContext context;
    private volatile FilnioTransportPool transportPool;
    private volatile long connectionGeneration;

    @Override
    public void connect(String host, int port, String username, String password, String privateKey, String passphrase) throws Exception {
        ReadScope.checkCurrent();
        close();
        this.host = stripSmbHost(host);
        this.port = port > 0 && port <= 65535 ? port : 445;
        this.username = username == null ? "" : username.trim();
        this.password = password == null ? "" : password;
        String domain = "";
        String user = this.username;
        int slash = Math.max(user.lastIndexOf('\\'), user.lastIndexOf('/'));
        if (slash > 0 && slash < user.length() - 1) {
            domain = user.substring(0, slash);
            user = user.substring(slash + 1);
        }
        Properties properties = new Properties();
        properties.setProperty("jcifs.smb.client.connTimeout", "5000");
        properties.setProperty("jcifs.smb.client.soTimeout", "15000");
        properties.setProperty("jcifs.smb.client.responseTimeout", "15000");
        properties.setProperty("jcifs.smb.client.attrExpirationPeriod", "30000");
        properties.setProperty("jcifs.smb.client.rcv_buf_size", "1048576");
        properties.setProperty("jcifs.smb.client.snd_buf_size", "1048576");
        FilnioTransportPool pool = new FilnioTransportPool();
        transportPool = pool;
        context = new BaseContext(new PropertyConfiguration(properties)) {
            @Override public jcifs.SmbTransportPool getTransportPool() { return pool; }
        }
            .withCredentials(new NtlmPasswordAuthenticator(domain, user, this.password));
        ReadScope.checkCurrent();
    }

    @Override
    public String pwd() {
        return "/";
    }

    @Override
    public List<FileItem> list(String path) throws Exception {
        String clean = normalizePath(path);
        if ("/".equals(clean)) {
            List<FileItem> shares = new ArrayList<>();
            // The library's root enumerator drops the configured port in its RPC connection.
            try (jcifs.dcerpc.DcerpcHandle handle = jcifs.dcerpc.DcerpcHandle.getHandle(
                    "ncacn_np:" + host + ":" + port + "[\\PIPE\\srvsvc]", context)) {
                jcifs.dcerpc.msrpc.MsrpcShareEnum request = new jcifs.dcerpc.msrpc.MsrpcShareEnum(host);
                handle.sendrecv(request);
                if (request.retval != 0) throw new jcifs.smb.SmbException(request.retval, true);
                for (jcifs.smb.FileEntry share : request.getEntries()) {
                    if (share.getType() == jcifs.SmbConstants.TYPE_SHARE)
                        shares.add(new FileItem(share.getName(), "/" + share.getName(), true, 0, 0));
                }
            }
            Collections.sort(shares, (a, b) -> NaturalNameOrder.compare(a.name, b.name));
            return shares;
        }
        SmbFile folder = file(clean, true);
        SmbFile[] files = folder.listFiles();
        List<FileItem> items = new ArrayList<>();
        if (files == null) return items;
        for (SmbFile file : files) {
            String name = stripTrailingSlash(file.getName());
            if (name.isEmpty() || ".".equals(name) || "..".equals(name)) continue;
            boolean dir = file.isDirectory();
            String childPath = "/".equals(clean) ? "/" + name : clean + "/" + name;
            items.add(new FileItem(name, childPath, dir, dir ? 0 : file.length(), file.lastModified()));
        }
        Collections.sort(items, (a, b) -> {
            if (a.directory != b.directory) return a.directory ? -1 : 1;
            return NaturalNameOrder.compare(a.name, b.name);
        });
        return items;
    }

    @Override
    public void mkdir(String path) throws Exception {
        file(path, true).mkdir();
    }

    @Override
    public void rename(String from, String to) throws Exception {
        file(from, false).renameTo(file(to, false));
    }

    @Override
    public void delete(String path, boolean directory) throws Exception {
        file(path, directory).delete();
    }

    @Override
    public void download(String remotePath, String localPath) throws Exception {
        download(remotePath, localPath, null, -1);
    }

    @Override
    public void download(String remotePath, String localPath, Progress progress, long total) throws Exception {
        try (InputStream input = new SmbFileInputStream(file(remotePath, false));
             OutputStream output = new java.io.FileOutputStream(localPath)) {
            copy(input, output, progress, total);
        }
    }

    @Override
    public void copyRange(String remotePath, OutputStream output, long start, long length) throws Exception {
        long generation = connectionGeneration;
        try (SmbRandomAccessFile input = new SmbRandomAccessFile(file(remotePath, false), "r")) {
            input.seek(Math.max(0L, start));
            byte[] buffer = new byte[512 * 1024];
            long remaining = length;
            while (remaining > 0) {
                requireConnection(generation);
                int read = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                if (read < 0) break;
                output.write(buffer, 0, read);
                remaining -= read;
            }
            output.flush();
            requireConnection(generation);
            if (remaining > 0) throw new java.io.EOFException("Remote stream ended early");
        }
    }

    @Override
    public void upload(String localPath, String remotePath) throws Exception {
        upload(localPath, remotePath, null, -1);
    }

    @Override
    public void upload(String localPath, String remotePath, Progress progress, long total) throws Exception {
        try (InputStream input = new FileInputStream(localPath);
             OutputStream output = new SmbFileOutputStream(file(remotePath, false))) {
            copy(input, output, progress, total);
        }
    }

    @Override
    public boolean isDirectory(String path) throws Exception {
        if ("/".equals(normalizePath(path))) return true;
        return file(path, true).isDirectory();
    }

    @Override
    public FileItem stat(String path) throws Exception {
        String clean = normalizePath(path);
        if ("/".equals(clean)) return new FileItem(host, "/", true, 0, 0);
        SmbFile file = file(clean, false);
        boolean dir = file.isDirectory();
        return new FileItem(name(clean), clean, dir, dir ? 0 : file.length(), file.lastModified());
    }

    @Override
    public MediaDataSource openMediaDataSource(String path) throws Exception {
        long generation = connectionGeneration;
        SmbRandomAccessFile source = new SmbRandomAccessFile(file(path, false), "r");
        long length = source.length();
        return new MediaDataSource() {
            private long bytesRead;
            private boolean closed;

            @Override
            public synchronized int readAt(long position, byte[] buffer, int offset, int size) throws IOException {
                if (closed) throw new IOException("Media source is closed");
                requireConnection(generation);
                if (position < 0 || size < 0 || offset < 0 || offset + size > buffer.length) throw new IOException("Invalid media read");
                if (position >= length) return -1;
                int requested = (int) Math.min((long) size, length - position);
                source.seek(position);
                int read = source.read(buffer, offset, requested);
                if (read > 0) bytesRead += read;
                return read;
            }

            @Override
            public long getSize() {
                return length;
            }

            @Override
            public synchronized void close() throws IOException {
                if (closed) return;
                closed = true;
                source.close();
                Log.d(TAG, "Seekable media source closed; bytesRead=" + bytesRead + "; fileSize=" + length);
            }
        };
    }

    @Override
    public void abort() {
        FilnioTransportPool pool = transportPool;
        if (pool != null) pool.abort();
        close();
    }

    @Override
    public synchronized void close() {
        connectionGeneration++;
        CIFSContext closing = context;
        context = null;
        host = "";
        username = "";
        password = "";
        if (closing != null) {
            try {
                if (transportPool != null) transportPool.close();
                closing.close();
            } catch (Exception ex) {
                Log.d(TAG, "SMB context close failed: " + ex.getClass().getSimpleName());
            }
        }
    }

    @Override
    public boolean isConnected() {
        return context != null && !host.isEmpty();
    }

    @Override
    public String protocol() {
        return "smb";
    }

    private SmbFile file(String path, boolean directoryHint) throws Exception {
        ReadScope.checkCurrent();
        if (context == null || host.isEmpty()) throw new IllegalStateException("SMB is not connected.");
        String clean = normalizePath(path);
        String rest = clean.substring(1);
        int slash = rest.indexOf('/');
        String share = slash < 0 ? rest : rest.substring(0, slash);
        String child = slash < 0 ? "" : rest.substring(slash + 1);
        if (share.isEmpty()) throw new IllegalArgumentException("SMB share is required.");
        SmbFile current = new SmbFile("smb://" + host + ":" + port + "/" + share + "/", context);
        if (child.isEmpty()) return current;
        String[] segments = child.split("/", -1);
        for (int i = 0; i < segments.length; i++) {
            if (segments[i].isEmpty()) continue;
            boolean trailingSlash = i < segments.length - 1 || directoryHint;
            current = new SmbFile(current, segments[i] + (trailingSlash ? "/" : ""));
        }
        return current;
    }

    private String normalizePath(String path) {
        String value = path == null || path.trim().isEmpty() ? "/" : path.trim().replace('\\', '/');
        while (value.startsWith("//")) value = value.substring(1);
        return value.startsWith("/") ? value : "/" + value;
    }

    private String stripSmbHost(String value) {
        String clean = value == null ? "" : value.trim();
        if (clean.startsWith("smb://")) clean = clean.substring(6);
        if (clean.startsWith("cifs://")) clean = clean.substring(7);
        int slash = clean.indexOf('/');
        if (slash >= 0) clean = clean.substring(0, slash);
        int colon = clean.lastIndexOf(':');
        if (colon > 0 && colon == clean.indexOf(':')) clean = clean.substring(0, colon);
        return clean;
    }

    private String stripTrailingSlash(String name) {
        if (name == null) return "";
        return name.endsWith("/") ? name.substring(0, name.length() - 1) : name;
    }

    private String name(String path) {
        String clean = normalizePath(path);
        int slash = clean.lastIndexOf('/');
        return slash >= 0 && slash < clean.length() - 1 ? clean.substring(slash + 1) : clean;
    }

    private void copy(InputStream input, OutputStream output, Progress progress, long total) throws Exception {
        long generation = connectionGeneration;
        byte[] buffer = new byte[128 * 1024];
        long transferred = 0;
        if (progress != null) progress.update(0, total);
        int read;
        while (true) {
            requireConnection(generation);
            read = input.read(buffer);
            if (read == -1) break;
            output.write(buffer, 0, read);
            transferred += read;
            if (progress != null) progress.update(transferred, total);
        }
        output.flush();
        requireConnection(generation);
        if (progress != null) progress.update(transferred, total);
    }

    private void requireConnection(long generation) throws IOException {
        ReadScope.checkCurrent();
        if (generation != connectionGeneration || !isConnected())
            throw new IOException("SMB connection was closed during transfer");
    }
}
