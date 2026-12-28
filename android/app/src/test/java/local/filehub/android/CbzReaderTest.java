package local.filehub.android;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CbzReaderTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void extractsPagesInNaturalOrderWithoutUsingArchivePaths() throws Exception {
        File archive = temp.newFile("book.cbz");
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(archive))) {
            for (String name : new String[] {"pages/10.jpg", "../outside.jpg", "pages/2.jpg", "pages/1.jpg", "notes.txt"}) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(name.getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        File output = temp.newFolder("pages");
        List<CbzReader.Page> pages = CbzReader.extract(archive, output);
        assertEquals(4, pages.size());
        assertEquals("../outside.jpg", pages.get(0).name);
        assertEquals("pages/1.jpg", pages.get(1).name);
        assertEquals("pages/2.jpg", pages.get(2).name);
        assertEquals("pages/10.jpg", pages.get(3).name);
        for (CbzReader.Page page : pages) {
            assertEquals(output.getCanonicalPath(), page.file.getParentFile().getCanonicalPath());
            assertTrue(page.file.isFile());
        }
        assertFalse(new File(temp.getRoot(), "outside.jpg").exists());
        assertEquals("../outside.jpg", new String(CbzReader.coverBytes(archive), StandardCharsets.UTF_8));
        assertEquals(4, output.listFiles().length);
    }
}
