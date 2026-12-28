package local.filehub.android;

final class MoreAction {
    final String label;
    final String subtitle;
    final String tags;
    final Runnable action;

    MoreAction(String label, Runnable action) {
        this(label, "", action);
    }

    MoreAction(String label, String tags, Runnable action) {
        this(label, "", tags, action);
    }

    MoreAction(String label, String subtitle, String tags, Runnable action) {
        this.label = label;
        this.subtitle = subtitle == null ? "" : subtitle;
        this.tags = tags == null ? "" : tags;
        this.action = action;
    }

    void run() {
        action.run();
    }
}
