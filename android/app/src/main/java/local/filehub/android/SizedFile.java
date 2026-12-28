package local.filehub.android;

final class SizedFile {
    final String path;
    final long size;
    final long modified;

    SizedFile(String path, long size, long modified) {
        this.path = path;
        this.size = size;
        this.modified = modified;
    }
}
