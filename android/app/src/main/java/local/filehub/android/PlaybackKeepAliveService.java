package local.filehub.android;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

public final class PlaybackKeepAliveService extends Service {
    static final String CHANNEL_ID = "filehub_media_playback_v2";
    static final int NOTIFICATION_ID = 4107;
    static final String ACTION_STOP_PLAYBACK = "local.filehub.android.STOP_PLAYBACK";

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        if (!promoteForeground()) stopSelf();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (!promoteForeground()) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (intent != null && ACTION_STOP_PLAYBACK.equals(intent.getAction())) {
            sendBroadcast(new Intent(ACTION_STOP_PLAYBACK).setPackage(getPackageName()));
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    private void createChannel() {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager == null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "FILNIO playback", NotificationManager.IMPORTANCE_DEFAULT);
        channel.setSound(null, null);
        channel.enableVibration(false);
        channel.setShowBadge(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(channel);
    }

    private Notification placeholderNotification() {
        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID);
        Intent stop = new Intent(this, PlaybackKeepAliveService.class).setAction(ACTION_STOP_PLAYBACK);
        PendingIntent stopIntent = PendingIntent.getService(this, 4108, stop, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return builder
            .setSmallIcon(R.drawable.ic_filehub_audio)
            .setContentTitle("FILNIO")
            .setContentText("Playback active")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setPriority(Notification.PRIORITY_DEFAULT)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(new Notification.Action.Builder(R.drawable.ic_filehub_delete, "Stop", stopIntent).build())
            .build();
    }

    private boolean promoteForeground() {
        try {
            Notification notification = placeholderNotification();
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }
}
