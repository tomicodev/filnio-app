package local.filehub.android;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

enum LicenseNotice {
    ANDROID("Android libraries", "Android-notices.txt"),
    FILAMENT("Filament", "Filament.txt"),
    FILAMENT_LIBRARIES("Filament dependencies", "Filament-third-party.txt");

    final String title;
    final String file;

    LicenseNotice(String title, String file) {
        this.title = title;
        this.file = file;
    }

    static List<String> read(InputStream in) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        ArrayList<String> blocks = new ArrayList<>();
        StringBuilder block = new StringBuilder();
        int c;
        while ((c = reader.read()) != -1) {
            block.append((char)c);
            if ((c == '\n' && block.length() >= 1024) ||
                    (block.length() >= 2048 && !Character.isHighSurrogate((char)c))) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                blocks.add(block.toString());
                block.setLength(0);
            }
        }
        if (block.length() > 0) blocks.add(block.toString());
        if (blocks.isEmpty()) throw new IOException("Empty license document");
        return blocks;
    }
}
