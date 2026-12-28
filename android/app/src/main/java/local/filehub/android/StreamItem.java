package local.filehub.android;

final class StreamItem {
    final FileItem item;
    final ReadScope reads = new ReadScope();
    volatile FileItem resolvedItem;
    volatile long lastAccessAt;

    StreamItem(FileItem item) {
        this.item = item;
        this.resolvedItem = item != null && item.size > 0 ? item : null;
        this.lastAccessAt = android.os.SystemClock.elapsedRealtime();
    }
}
