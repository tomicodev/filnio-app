package local.filehub.android;

import java.net.SocketTimeoutException;
import java.nio.file.AccessDeniedException;
import jcifs.smb.NtStatus;
import jcifs.smb.SmbException;

/** The transfer tray never stores or displays server-provided exception text. */
enum TransferFailure {
    DESTINATION_DENIED, ACCESS_DENIED, FULL, TIMEOUT, UNKNOWN;

    static TransferFailure classify(Throwable failure, boolean uploading) {
        for (int i = 0; failure != null && i < 12; i++, failure = failure.getCause()) {
            if (failure instanceof SmbException) {
                int status = ((SmbException) failure).getNtStatus();
                if (status == NtStatus.NT_STATUS_DISK_FULL) return FULL;
                if (status == NtStatus.NT_STATUS_ACCESS_DENIED || status == NtStatus.NT_STATUS_NETWORK_ACCESS_DENIED)
                    return uploading ? DESTINATION_DENIED : ACCESS_DENIED;
            }
            if (failure instanceof AccessDeniedException || failure instanceof SecurityException) return ACCESS_DENIED;
            if (failure instanceof SocketTimeoutException) return TIMEOUT;
        }
        return UNKNOWN;
    }

    String message(boolean ja) {
        switch (this) {
            case DESTINATION_DENIED:
                return ja ? "書き込みが拒否されました。別の保存先を選んでください。" :
                    "Write access denied. Choose another destination.";
            case ACCESS_DENIED:
                return ja ? "アクセスが拒否されました。読み取りと書き込みの権限をご確認ください。" :
                    "Access denied. Check read and write permissions.";
            case FULL:
                return ja ? "空き容量が不足しています。別の保存先を選んでください。" :
                    "Out of space. Choose another destination.";
            case TIMEOUT:
                return ja ? "接続がタイムアウトしました。通信状況をご確認ください。" :
                    "Connection timed out. Check the network.";
            default:
                return ja ? "転送に失敗しました。保存先と接続をご確認ください。" :
                    "Transfer failed. Check the destination and connection.";
        }
    }
}
