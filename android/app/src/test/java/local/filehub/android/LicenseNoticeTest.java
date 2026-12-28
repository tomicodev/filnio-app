package local.filehub.android;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class LicenseNoticeTest {
    @Test public void preservesLargeUtf8NoticesAndSurrogatePairs() throws Exception {
        String line = String.join("", Collections.nCopies(2047, "a")) + "📕日本語\r\n";
        String document = String.join("", Collections.nCopies(250, line)) + "last line";
        List<String> blocks = LicenseNotice.read(new ByteArrayInputStream(document.getBytes(StandardCharsets.UTF_8)));
        assertEquals(document, String.join("", blocks));
        for (String block : blocks) {
            assertTrue(block.length() <= 2049);
            assertFalse(Character.isHighSurrogate(block.charAt(block.length() - 1)));
        }
    }

    @Test(expected = IOException.class) public void rejectsEmptyDocument() throws Exception {
        LicenseNotice.read(new ByteArrayInputStream(new byte[0]));
    }
}
