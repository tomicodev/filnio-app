package local.filehub.android;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

final class ImagePagerSession {
    String source = "local";
    static String mediaKey(String source, FileItem item) {
        return source + "|" + item.size + "|" + item.modified + "|" + item.path;
    }
    String pageKey(FileItem page) { return mediaKey(source, page); }

    ReadScope reads = new ReadScope();
    ReaderPagePipeline pipeline;
    FileItem shelfBook;
    String shelfIdentity = "";
    String shelfParentTitle = "";
    List<String> shelfAncestors = new ArrayList<>();
    final java.util.Map<String, Object> pageLocks = new ConcurrentHashMap<>();
    final java.util.Map<String, ReadScope> pageReads = new ConcurrentHashMap<>();
    final List<FileItem> pages = new ArrayList<>();
    final java.util.Map<String, File> resolvedFiles = new ConcurrentHashMap<>();
    final List<Runnable> searchWaiters = new ArrayList<>();
    String folderPath = "";
    String folderLabel = "";
    String bookPositionKey = "";
    boolean remoteSession;
    boolean bookMode;
    boolean canBrowseFolders;
    boolean rtl;
    boolean autoNextFolder;
    boolean slideshowOn;
    int slideshowSecs = 3;
    String[] nextFolder;
    boolean nextFolderSearched;
    boolean nextFolderSearching;
    boolean advancing;
}
