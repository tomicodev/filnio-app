package local.filehub.android;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class CbzReader {
    private static final long MAX_ARCHIVE = 512L * 1024L * 1024L;
    private static final long MAX_PAGE = 25L * 1024L * 1024L;
    private static final int MAX_PAGES = 500;

    static final class Page {
        final String name;
        final File file;

        Page(String name, File file) {
            this.name = name;
            this.file = file;
        }
    }

    private CbzReader() {}

    static List<ZipEntry> pageEntries(ZipFile zip) throws IOException {
        List<ZipEntry> pages = new ArrayList<>();
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            if (!entry.isDirectory() && isPage(entry.getName())) pages.add(entry);
            if (pages.size() > MAX_PAGES) throw new IOException("CBZ exceeds 500 pages");
        }
        pages.sort((a, b) -> NaturalNameOrder.compare(a.getName(), b.getName()));
        return pages;
    }

    static byte[] coverBytes(File source) throws IOException {
        try (ZipFile zip = new ZipFile(source)) {
            List<ZipEntry> pages = pageEntries(zip);
            if (pages.isEmpty()) return null;
            ZipEntry cover = pages.get(0);
            if (cover.getSize() > 4L * 1024L * 1024L) return null;
            try (InputStream in = zip.getInputStream(cover);
                 java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    if (out.size() + read > 4 * 1024 * 1024) return null;
                    out.write(buffer, 0, read);
                }
                return out.toByteArray();
            }
        }
    }

    static List<Page> extract(File source, File targetDir) throws IOException {
        if (source == null || !source.isFile() || source.length() > MAX_ARCHIVE) throw new IOException("CBZ exceeds 512 MB");
        if (!targetDir.isDirectory() && !targetDir.mkdirs()) throw new IOException("Cannot create CBZ cache");
        List<Page> result = new ArrayList<>();
        long total = 0;
        try (ZipFile zip = new ZipFile(source)) {
            List<ZipEntry> pages = pageEntries(zip);
            for (int i = 0; i < pages.size(); i++) {
                ReadScope.checkCurrent();
                ZipEntry entry = pages.get(i);
                if (entry.getSize() > MAX_PAGE) throw new IOException("CBZ page exceeds 25 MB");
                String name = entry.getName();
                String ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.US);
                File target = new File(targetDir, String.format(Locale.US, "%04d.%s", i + 1, ext));
                if (!target.isFile() || entry.getSize() < 0 || target.length() != entry.getSize()) {
                    File part = new File(targetDir, target.getName() + ".part");
                    try (InputStream in = zip.getInputStream(entry); OutputStream out = new FileOutputStream(part, false)) {
                        byte[] buffer = new byte[64 * 1024];
                        long pageBytes = 0;
                        int read;
                        while ((read = in.read(buffer)) != -1) {
                            ReadScope.checkCurrent();
                            pageBytes += read;
                            if (pageBytes > MAX_PAGE || total + pageBytes > MAX_ARCHIVE) throw new IOException("CBZ extraction limit");
                            out.write(buffer, 0, read);
                        }
                    } catch (IOException ex) {
                        part.delete();
                        throw ex;
                    }
                    if (target.exists() && !target.delete()) throw new IOException("Cannot replace CBZ cache page");
                    if (!part.renameTo(target)) throw new IOException("Cannot cache CBZ page");
                }
                total += target.length();
                if (total > MAX_ARCHIVE) throw new IOException("CBZ extraction limit");
                result.add(new Page(name, target));
            }
        }
        return result;
    }

    private static boolean isPage(String name) {
        String lower = name.toLowerCase(Locale.US);
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png")
            || lower.endsWith(".webp") || lower.endsWith(".gif");
    }
}
