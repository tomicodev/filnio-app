package local.filehub.android;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.nio.file.AccessDeniedException;
import jcifs.smb.NtStatus;
import jcifs.smb.SmbException;
import org.junit.Test;
import static org.junit.Assert.*;

public class TransferFailureTest {
    @Test public void deniedUploadSuggestsChangingDestinations() {
        Throwable cause = new IOException("wrapper", new SmbException(NtStatus.NT_STATUS_ACCESS_DENIED, false));
        assertEquals(TransferFailure.DESTINATION_DENIED, TransferFailure.classify(cause, true));
        assertEquals(TransferFailure.ACCESS_DENIED, TransferFailure.classify(cause, false));
        assertTrue(TransferFailure.DESTINATION_DENIED.message(true).contains("別の保存先"));
    }

    @Test public void noReadOnlyClaimForOtherFailures() {
        assertEquals(TransferFailure.ACCESS_DENIED, TransferFailure.classify(new AccessDeniedException("provider"), true));
        assertEquals(TransferFailure.FULL, TransferFailure.classify(new SmbException(NtStatus.NT_STATUS_DISK_FULL, false), true));
        assertEquals(TransferFailure.TIMEOUT, TransferFailure.classify(new SocketTimeoutException(), true));
        TransferFailure fault = TransferFailure.classify(new IOException("internal detail"), true);
        assertEquals(TransferFailure.UNKNOWN, fault);
        assertFalse(fault.message(false).contains("internal detail"));
    }
}
