package local.filehub.android;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class CacheManager {
    private static final long MANAGED_CACHE_LIMIT_BYTES = 500L * 1024L * 1024L;

    private CacheManager() {
    }

    static void trimManagedCache(File cacheDir) {
        if (cacheDir == null) return;
        try {
            List<File> files = new ArrayList<>();
            for (File dir : managedCacheDirs(cacheDir)) collectCacheFiles(dir, files);
            long total = 0;
            for (File file : files) total += Math.max(0, file.length());
            if (total <= MANAGED_CACHE_LIMIT_BYTES) return;
            Collections.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            for (File file : files) {
                if (total <= MANAGED_CACHE_LIMIT_BYTES) break;
                long size = Math.max(0, file.length());
                if (file.delete()) total -= size;
            }
            for (File dir : managedCacheDirs(cacheDir)) pruneEmptyDirs(dir);
        } catch (Exception ignored) {
        }
    }

    private static List<File> managedCacheDirs(File cacheDir) {
        List<File> dirs = new ArrayList<>();
        dirs.add(new File(cacheDir, "viewer-pages"));
        dirs.add(new File(cacheDir, "remote-preview"));
        dirs.add(new File(cacheDir, "remote-thumbnails"));
        dirs.add(new File(cacheDir, "remote-thumb-bitmaps"));
        dirs.add(new File(cacheDir, "local-thumb-bitmaps"));
        dirs.add(new File(cacheDir, "document-preview"));
        dirs.add(new File(cacheDir, "inbound-view"));
        return dirs;
    }

    private static void collectCacheFiles(File dir, List<File> out) {
        if (dir == null || out == null || !dir.exists()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (file.isDirectory()) collectCacheFiles(file, out);
            else out.add(file);
        }
    }

    private static boolean pruneEmptyDirs(File dir) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return false;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isDirectory()) pruneEmptyDirs(file);
            }
        }
        files = dir.listFiles();
        return files != null && files.length == 0 && dir.delete();
    }
}
