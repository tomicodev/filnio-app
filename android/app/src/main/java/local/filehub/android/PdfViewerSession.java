package local.filehub.android;

import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import java.io.File;

final class PdfViewerSession {
    ReadScope reads = new ReadScope();
    ReaderPagePipeline pipeline;
    final Object renderLock = new Object();
    File file;
    FileItem item;
    ParcelFileDescriptor fd;
    PdfRenderer renderer;
    String cacheKeyBase = "";
    String positionKey = "";
    int pageCount;
    boolean rtl;
    boolean bookMode;
    boolean closed;
}
