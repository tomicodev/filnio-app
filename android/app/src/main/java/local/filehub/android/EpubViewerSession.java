package local.filehub.android;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

final class EpubViewerSession {
    final List<EpubChapter> chapters = new ArrayList<>();
    File file;
    boolean bookMode;
    int textSize = 1;
    int theme;
}
