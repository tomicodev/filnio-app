package local.filehub.android;

import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Exact folder defaults. Paths and remote accounts are kept separate; no recursive inheritance. */
final class FolderViewPreferences {
    private final SharedPreferences prefs;
    FolderViewPreferences(SharedPreferences prefs) { this.prefs = prefs; }

    static String identity(String path, String remoteIdentity) {
        if (path == null || path.isEmpty()) return "";
        try {
            if (path.startsWith("content://")) {
                Uri uri=Uri.parse(path);
                return "document|"+uri.getAuthority()+"|"+DocumentsContract.getDocumentId(uri);
            }
            if (!path.startsWith("/")) return "";
            if (remoteIdentity != null && !remoteIdentity.isEmpty()) {
                String folder=path.replaceAll("/+$","");
                return "remote|"+remoteIdentity+"|"+(folder.isEmpty()?"/":folder);
            }
            return "local|"+new File(path).getCanonicalPath();
        } catch (Exception invalid) { return ""; }
    }

    Integer get(String identity) {
        String key=key(identity);
        if (key.isEmpty() || !prefs.contains(key)) return null;
        int mode=prefs.getInt(key,-1);
        return mode >= 0 && mode <= 3 ? mode : null;
    }

    void set(String identity, int mode) {
        String key=key(identity);
        if (!key.isEmpty() && mode >= 0 && mode <= 3) prefs.edit().putInt(key,mode).apply();
    }

    void remove(String identity) { String key=key(identity); if (!key.isEmpty()) prefs.edit().remove(key).apply(); }

    private static String key(String identity) {
        if (identity == null || identity.isEmpty()) return "";
        try {
            byte[] bytes=MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
            StringBuilder key=new StringBuilder("folder_view:");
            for (byte value:bytes) key.append(String.format(java.util.Locale.ROOT,"%02x",value & 255));
            return key.toString();
        } catch (Exception impossible) { throw new IllegalStateException(impossible); }
    }
}
