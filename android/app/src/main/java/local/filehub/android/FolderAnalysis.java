package local.filehub.android;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class FolderAnalysis {
    long files;
    long folders;
    long bytes;
    long imageBytes;
    long videoBytes;
    long audioBytes;
    long documentBytes;
    long archiveBytes;
    long otherBytes;
    boolean limitReached;
    final Map<String, Integer> extCounts = new HashMap<>();
    final Map<String, Long> extBytes = new HashMap<>();
    final List<SizedFile> recent = new ArrayList<>();
    final List<String> emptyFolders = new ArrayList<>();
}
