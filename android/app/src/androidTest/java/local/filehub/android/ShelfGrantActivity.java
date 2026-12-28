package local.filehub.android;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Test-APK owner grants access only to generated fixture documents. */
public final class ShelfGrantActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        grantUriPermission("app.filnio.android", ShelfDocumentsProvider.tree(),
            Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        finish();
    }
}
