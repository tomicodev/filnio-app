package local.filehub.android;

import android.net.Uri;
import android.util.Log;

import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class RemoteStreamServer {
    interface Delegate {
        String mimeFor(String name);
        FileItem itemWithSize(FileItem item);
        void copyRange(FileItem item, OutputStream output, long start, long length) throws Exception;
        boolean isExpectedClose(Throwable ex);
        void onFailure(FileItem item, Exception ex);
    }

    private static final String TAG = "FILNIO";
    /** HTTPの行区切り。ソースにエスケープを書かずに済ませる。 */
    private static final String CRLF = "" + (char) 13 + (char) 10;
    private static final long IDLE_EXPIRY_MS = 6L * 60 * 60 * 1000;
    private static final int MAX_ITEMS = 24;
    private static final int MAX_CLIENTS = 8;
    private final Set<Socket> clients = new HashSet<>();
    private final ServerSocket serverSocket;
    private final Map<String, StreamItem> items;
    private final Delegate delegate;
    private volatile boolean closed;

    RemoteStreamServer(Map<String, StreamItem> items, Delegate delegate) throws IOException {
        this.items = items;
        this.delegate = delegate;
        serverSocket = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
        serverSocket.setReuseAddress(true);
        Thread thread = new Thread(this::serve, "FILNIORemoteStream");
        thread.setDaemon(true);
        thread.start();
    }

    synchronized Uri register(FileItem item) {
        if (closed) throw new IllegalStateException("Stream server is closed");
        long now = android.os.SystemClock.elapsedRealtime();
        for (Map.Entry<String, StreamItem> entry : items.entrySet()) {
            if (now - entry.getValue().lastAccessAt >= IDLE_EXPIRY_MS) items.remove(entry.getKey(), entry.getValue());
        }
        for (Map.Entry<String, StreamItem> entry : items.entrySet()) {
            StreamItem existing = entry.getValue();
            if (existing != null && existing.item != null && existing.item.path.equals(item.path)) {
                existing.lastAccessAt = now;
                return streamUri(entry.getKey(), item);
            }
        }
        if (items.size() >= MAX_ITEMS) {
            List<Map.Entry<String, StreamItem>> oldest = new ArrayList<>(items.entrySet());
            oldest.sort(Comparator.comparingLong(entry -> entry.getValue().lastAccessAt));
            for (int i = 0; i <= oldest.size() - MAX_ITEMS; i++) items.remove(oldest.get(i).getKey());
        }
        String token = UUID.randomUUID().toString();
        items.put(token, new StreamItem(item));
        return streamUri(token, item);
    }

    private Uri streamUri(String token, FileItem item) {
        return Uri.parse("http://127.0.0.1:" + serverSocket.getLocalPort() + "/sftp/" + token + "/" + Uri.encode(item.name));
    }

    synchronized void close() {
        closed = true;
        try {
            serverSocket.close();
        } catch (Exception ignored) {
        }
        for (Socket socket : clients) closeSocket(socket);
        clients.clear();
        for (StreamItem item : items.values()) item.reads.cancel();
        items.clear();
    }

    synchronized void revoke(String path) {
        for (Map.Entry<String, StreamItem> entry : items.entrySet()) {
            if (entry.getValue().item.path.equals(path) && items.remove(entry.getKey(), entry.getValue()))
                entry.getValue().reads.cancel();
        }
    }

    boolean isClosed() {
        return closed || serverSocket.isClosed();
    }

    private synchronized StreamItem findActiveItem(String token) {
        StreamItem item = items.get(token);
        if (closed || item == null) return null;
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - item.lastAccessAt >= IDLE_EXPIRY_MS) {
            items.remove(token, item);
            return null;
        }
        item.lastAccessAt = now;
        return item;
    }

    private static void closeSocket(Socket socket) {
        try { socket.close(); } catch (IOException ignored) {}
    }

    private synchronized boolean admit(Socket socket) {
        return !closed && clients.size() < MAX_CLIENTS && clients.add(socket);
    }

    private void serve() {
        while (!closed) {
            try {
                Socket socket = serverSocket.accept();
                if (!admit(socket)) {
                    closeSocket(socket);
                    continue;
                }
                Thread thread = new Thread(() -> handle(socket), "FILNIORemoteStreamClient");
                thread.setDaemon(true);
                thread.start();
            } catch (IOException ex) {
                if (!closed) close();
            }
        }
    }

    /**
     * 1本のソケットで複数リクエストを処理する（HTTP keep-alive）。
     *
     * 以前は毎レスポンスに Connection: close を付けていたため、ExoPlayer がシークや
     * 再接続をするたびに TCP ハンドシェイク＋スレッド生成＋リモート再オープンが走り、
     * そのたびに映像が止まっていた。長さは常に Content-Length で明示しているので
     * 持続接続にしても曖昧さは無い。
     */
    private void handle(Socket socket) {
        FileItem[] requestItem = new FileItem[1];
        try (Socket s = socket;
             BufferedReader reader = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.ISO_8859_1));
             BufferedOutputStream output = new BufferedOutputStream(s.getOutputStream(), 256 * 1024)) {
            s.setKeepAlive(true);
            s.setTcpNoDelay(true);
            s.setSendBufferSize(1024 * 1024);
            s.setSoTimeout(30_000);
            while (!closed && serveOneRequest(reader, output, requestItem, s)) {
                requestItem[0] = null;
            }
        } catch (Exception ex) {
            if (delegate.isExpectedClose(ex)) {
                Log.d(TAG, "Remote stream closed by player");
            } else if (!closed && requestItem[0] != null) {
                Log.w(TAG, "Remote stream request failed: " + ex.getClass().getSimpleName());
                delegate.onFailure(requestItem[0], ex);
            }
        } finally {
            synchronized (this) { clients.remove(socket); }
        }
    }

    private static String readHttpLine(BufferedReader reader) throws IOException {
        StringBuilder line = new StringBuilder();
        for (int c; (c = reader.read()) != -1;) {
            if (c == '\n') {
                int last = line.length() - 1;
                if (last >= 0 && line.charAt(last) == '\r') line.setLength(last);
                return line.toString();
            }
            if (line.length() >= 8192) throw new IOException("HTTP line too long");
            line.append((char) c);
        }
        return null;
    }

    /** 1リクエストを処理する。接続を続けてよければ true。 */
    private boolean serveOneRequest(BufferedReader reader, BufferedOutputStream output, FileItem[] requestItem, Socket socket) throws Exception {
        String request;
        try {
            request = readHttpLine(reader);
        } catch (java.net.SocketTimeoutException idle) {
            return false;
        }
        if (request == null || request.trim().isEmpty()) return false;
        String[] parts = request.split(" ");
        if (parts.length < 2) {
            writeStatus(output, 400, "Bad Request", "text/plain", "Bad Request".getBytes(StandardCharsets.UTF_8));
            return false;
        }
        String method = parts[0];
        String path = parts[1];
        if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
            writeMethodNotAllowed(output);
            return false;
        }
        String marker = "/sftp/";
        if (!path.startsWith(marker)) {
            writeStatus(output, 404, "Not Found", "text/plain", "Not Found".getBytes(StandardCharsets.UTF_8));
            return false;
        }
        String tail = path.substring(marker.length());
        int slash = tail.indexOf(0x2F);
        String token = slash >= 0 ? tail.substring(0, slash) : tail;
        StreamItem streamItem = findActiveItem(token);
        if (streamItem == null || streamItem.item == null) {
            writeStatus(output, 404, "Not Found", "text/plain", "Not Found".getBytes(StandardCharsets.UTF_8));
            return false;
        }
        String line;
        String rangeHeader = null;
        boolean clientWantsClose = false;
        int headerChars = 0;
        while ((line = readHttpLine(reader)) != null && !line.isEmpty()) {
            headerChars += line.length() + 2;
            if (headerChars > 32 * 1024) return false;
            String lower = line.toLowerCase(Locale.US);
            if (lower.startsWith("range:")) rangeHeader = line.substring(line.indexOf(0x3A) + 1).trim();
            else if (lower.startsWith("connection:") && lower.contains("close")) clientWantsClose = true;
        }
        if (line == null || closed) return false;
        ReadScope reads = streamItem.reads.child();
        ReadScope.Resource registration = reads.track(socket);
        final String requestedRange = rangeHeader;
        final boolean closeAfter = clientWantsClose;
        try {
            return reads.call(() -> serveItemBody(method, requestedRange, closeAfter, streamItem, output, requestItem));
        } finally { registration.release(); reads.cancel(); }
    }

    private boolean serveItemBody(String method, String rangeHeader, boolean clientWantsClose,
            StreamItem streamItem, BufferedOutputStream output, FileItem[] requestItem) throws Exception {
        requestItem[0] = streamItem.resolvedItem == null ? streamItem.item : streamItem.resolvedItem;
        FileItem item = requestItem[0].size > 0 ? requestItem[0] : delegate.itemWithSize(requestItem[0]);
        requestItem[0] = item;
        if (item != null && item.size > 0) streamItem.resolvedItem = item;
        if (item == null || item.size <= 0) {
            writeStatus(output, 503, "Service Unavailable", "text/plain", "Remote file size is unavailable".getBytes(StandardCharsets.UTF_8));
            return false;
        }
        long size = Math.max(0L, item.size);
        long start = 0L;
        long end = size > 0 ? size - 1 : 0L;
        boolean partial = false;
        boolean invalidRange = false;
        if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
            String spec = rangeHeader.substring("bytes=".length());
            int comma = spec.indexOf(0x2C);
            if (comma >= 0) spec = spec.substring(0, comma).trim();
            int dash = spec.indexOf(0x2D);
            try {
                if (dash >= 0) {
                    String left = spec.substring(0, dash).trim();
                    String right = spec.substring(dash + 1).trim();
                    if (left.isEmpty() && !right.isEmpty() && size > 0) {
                        long suffixLength = Long.parseLong(right);
                        start = Math.max(0L, size - suffixLength);
                        end = size - 1;
                    } else {
                        if (!left.isEmpty()) start = Long.parseLong(left);
                        if (!right.isEmpty()) end = Long.parseLong(right);
                    }
                    partial = true;
                }
            } catch (Exception ignored) {
                invalidRange = true;
            }
        }
        if (size > 0) {
            if (start >= size || end < 0 || start > end) invalidRange = true;
            start = Math.max(0L, Math.min(start, size - 1));
            end = Math.max(start, Math.min(end, size - 1));
        }
        if (invalidRange) {
            writeRangeNotSatisfiable(output, item, size);
            return false;
        }
        long length = size > 0 ? Math.max(0L, end - start + 1) : 0L;
        int status = partial ? 206 : 200;
        String statusText = partial ? "Partial Content" : "OK";
        StringBuilder header = new StringBuilder();
        header.append("HTTP/1.1 ").append(status).append((char) 32).append(statusText).append(CRLF);
        header.append("Content-Type: ").append(delegate.mimeFor(item.name)).append(CRLF);
        header.append("Accept-Ranges: bytes").append(CRLF);
        header.append("Content-Length: ").append(length).append(CRLF);
        if (partial && size > 0) {
            header.append("Content-Range: bytes ").append(start).append((char) 45).append(end)
                .append((char) 47).append(size).append(CRLF);
        }
        header.append("Connection: ").append(clientWantsClose ? "close" : "keep-alive").append(CRLF);
        if (!clientWantsClose) header.append("Keep-Alive: timeout=30").append(CRLF);
        header.append(CRLF);
        output.write(header.toString().getBytes(StandardCharsets.ISO_8859_1));
        output.flush();
        if (!"HEAD".equalsIgnoreCase(method) && length > 0) {
            delegate.copyRange(item, output, start, length);
            output.flush();
        }
        return !clientWantsClose;
    }

    private void writeStatus(OutputStream output, int code, String text, String mime, byte[] body) throws IOException {
        String header = "HTTP/1.1 " + code + " " + text + "\r\n"
            + "Content-Type: " + mime + "\r\n"
            + "Content-Length: " + body.length + "\r\n"
            + "Connection: close\r\n\r\n";
        output.write(header.getBytes(StandardCharsets.ISO_8859_1));
        output.write(body);
        output.flush();
    }

    private void writeRangeNotSatisfiable(OutputStream output, FileItem item, long size) throws IOException {
        String header = "HTTP/1.1 416 Range Not Satisfiable\r\n"
            + "Content-Type: " + delegate.mimeFor(item.name) + "\r\n"
            + "Accept-Ranges: bytes\r\n"
            + (size > 0 ? "Content-Range: bytes */" + size + "\r\n" : "")
            + "Content-Length: 0\r\n"
            + "Connection: close\r\n\r\n";
        output.write(header.getBytes(StandardCharsets.ISO_8859_1));
        output.flush();
    }

    private void writeMethodNotAllowed(OutputStream output) throws IOException {
        String header = "HTTP/1.1 405 Method Not Allowed\r\n"
            + "Allow: GET, HEAD\r\n"
            + "Content-Type: text/plain\r\n"
            + "Content-Length: 0\r\n"
            + "Connection: close\r\n\r\n";
        output.write(header.getBytes(StandardCharsets.ISO_8859_1));
        output.flush();
    }
}
