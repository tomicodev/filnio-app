package local.filehub.android;

import android.media.MediaDataSource;

import java.io.OutputStream;
import java.util.List;

interface RemoteClient {
    interface Progress {
        void update(long transferred, long total);
    }

    void connect(String host, int port, String username, String password, String privateKey, String passphrase) throws Exception;
    String pwd() throws Exception;
    List<FileItem> list(String path) throws Exception;
    void mkdir(String path) throws Exception;
    void rename(String from, String to) throws Exception;
    void delete(String path, boolean directory) throws Exception;
    void download(String remotePath, String localPath) throws Exception;
    void download(String remotePath, String localPath, Progress progress, long total) throws Exception;
    void copyRange(String remotePath, OutputStream output, long start, long length) throws Exception;
    void upload(String localPath, String remotePath) throws Exception;
    void upload(String localPath, String remotePath, Progress progress, long total) throws Exception;
    boolean isDirectory(String path) throws Exception;
    FileItem stat(String path) throws Exception;
    default MediaDataSource openMediaDataSource(String path) throws Exception { return null; }
    void close();
    default void abort() { close(); }
    boolean isConnected();
    String protocol();
}
