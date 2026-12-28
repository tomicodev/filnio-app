package local.filehub.android;

final class EpubChapter {
    final String title;
    final String path;
    final String html;

    EpubChapter(String title, String path, String html) {
        this.title = title;
        this.path = path;
        this.html = html;
    }
}
