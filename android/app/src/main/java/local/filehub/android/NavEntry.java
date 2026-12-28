package local.filehub.android;

final class NavEntry {
    final String path;
    final String label;
    final boolean remote;
    final String remoteLabel;

    NavEntry(String path, String label, boolean remote, String remoteLabel) {
        this.path = path == null ? "" : path;
        this.label = label == null ? "" : label;
        this.remote = remote;
        this.remoteLabel = remoteLabel == null ? "" : remoteLabel;
    }
}
