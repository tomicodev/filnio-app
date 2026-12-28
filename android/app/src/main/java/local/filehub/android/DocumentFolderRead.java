package local.filehub.android;

import android.content.ContentResolver;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.provider.DocumentsContract;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/** SAF reports loading explicitly. An empty, completed folder is not a failed network request. */
final class DocumentFolderRead {
    static List<FileItem> read(ContentResolver resolver, Uri folder) throws Exception {
        return read(resolver, folder, false);
    }

    static List<FileItem> read(ContentResolver resolver, Uri folder, boolean refreshProvider) throws Exception {
        ReadScope scope = ReadScope.current();
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getDocumentId(folder));
        Semaphore changed = new Semaphore(0);
        ContentObserver observer = new ContentObserver(null) {
            @Override public void onChange(boolean selfChange) { changed.release(); }
        };
        CancellationSignal signal = new CancellationSignal();
        try (ReadScope.Resource cancellation = scope.track(signal::cancel)) {
            resolver.registerContentObserver(children, true, observer);
            try (ReadScope.Resource observing = scope.track(() -> resolver.unregisterContentObserver(observer))) {
                if (refreshProvider) {
                    ReadScope.checkCurrent();
                    try {
                        // Child listing refresh is optional. Always re-query, even when unsupported.
                        resolver.refresh(children, null, signal);
                    } catch (UnsupportedOperationException | IllegalArgumentException ignored) {
                        // Some providers implement query but reject refresh for a tree URI.
                    }
                    ReadScope.checkCurrent();
                }
                String[] projection = {
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID
                };
                while (true) {
                    ReadScope.checkCurrent();
                    changed.drainPermits();
                    List<FileItem> entries = new ArrayList<>();
                    boolean loading;
                    try (Cursor cursor = resolver.query(children, projection, null, null, null, signal)) {
                        if (cursor == null) throw new IOException("Cannot query document provider");
                        String error = cursor.getExtras().getString(DocumentsContract.EXTRA_ERROR);
                        if (error != null && !error.isEmpty()) throw new IOException(error);
                        loading = cursor.getExtras().getBoolean(DocumentsContract.EXTRA_LOADING, false);
                        int nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
                        int mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE);
                        int sizeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE);
                        int modifiedColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED);
                        int idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID);
                        while (cursor.moveToNext()) {
                            ReadScope.checkCurrent();
                            String id = cursor.getString(idColumn);
                            String name = cursor.getString(nameColumn);
                            entries.add(new FileItem(name == null ? "" : name,
                                DocumentsContract.buildDocumentUriUsingTree(folder, id).toString(),
                                DocumentsContract.Document.MIME_TYPE_DIR.equals(cursor.getString(mimeColumn)),
                                Math.max(0L, cursor.getLong(sizeColumn)), cursor.getLong(modifiedColumn)));
                        }
                    }
                    ReadScope.checkCurrent();
                    if (!loading) return entries;
                    // Prefer the provider notification; bounded fallback covers providers that omit it.
                    changed.tryAcquire(1, TimeUnit.SECONDS);
                }
            } finally { resolver.unregisterContentObserver(observer); }
        }
    }
}
