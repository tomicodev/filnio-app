package local.filehub.android;

import android.app.PendingIntent;
import android.content.Intent;

import androidx.annotation.Nullable;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

/**
 * 音声再生を保持するフォアグラウンドサービス。
 *
 * これまで ExoPlayer は MainActivity のフィールドで、`onDestroy()` が明示的に停止していた。
 * そのため Activity が壊されると音楽も止まり（夜間のダークモード自動切替やタスクスワイプ等）、
 * アプリを開くと保存位置から再開されるように見えていた。音楽アプリの標準構成にならい、
 * プレーヤーの寿命を **Activityから切り離してサービス側に置く**。
 *
 * 同一プロセスの UI は同じ ExoPlayer を操作し、MediaController の接続を保持する。
 * サービスの起動・フォアグラウンド昇格・終了は Media3 に任せる。
 * 通知・ロック画面・メディアボタン・再起動後のメディア再開は Media3 の MediaSession が扱う。
 */
@UnstableApi
public final class PlaybackService extends MediaSessionService {

    @Nullable private static PlaybackService instance;
    @Nullable private MediaSession session;
    @Nullable private ExoPlayer player;

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        // UI と通知が同じプレーヤーと永続キューを共有する。
        player = PlaybackEngine.get(this);
        setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_ALWAYS);
        PendingIntent openApp = PendingIntent.getActivity(
            this, 71,
            new Intent(this, MainActivity.class),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        session = new MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(new MediaSession.Callback() {
                @Override public com.google.common.util.concurrent.ListenableFuture<MediaSession.MediaItemsWithStartPosition> onPlaybackResumption(
                        MediaSession mediaSession, MediaSession.ControllerInfo controller, boolean forPlayback) {
                    return onPlaybackResumption(mediaSession, controller);
                }
                @Override public com.google.common.util.concurrent.ListenableFuture<MediaSession.MediaItemsWithStartPosition> onPlaybackResumption(
                        MediaSession mediaSession, MediaSession.ControllerInfo controller) {
                    PlaybackQueueStore.Snapshot saved = new PlaybackQueueStore(PlaybackService.this).load();
                    if (saved == null) return com.google.common.util.concurrent.Futures.immediateFailedFuture(new IllegalStateException("No saved queue"));
                    return com.google.common.util.concurrent.Futures.immediateFuture(
                        new MediaSession.MediaItemsWithStartPosition(saved.items, saved.index, saved.position));
                }
                @Override public int onPlayerCommandRequest(MediaSession mediaSession, MediaSession.ControllerInfo controller, int command) {
                    if (command == Player.COMMAND_PLAY_PAUSE) PlaybackEngine.prepareForResume(mediaSession.getPlayer());
                    return androidx.media3.session.SessionResult.RESULT_SUCCESS;
                }
            })
            .build();
        // UI 接続に先行するメディアボタン起動でも通知にセッションを公開する。
        addSession(session);
    }

    @Nullable @Override public MediaSession onGetSession(MediaSession.ControllerInfo controllerInfo) {
        return session;
    }

    /**
     * タスクを消しても再生中なら生き残る（音楽アプリの標準挙動）。
     * 停止中に消された場合だけサービスを終了する。
     */
    @Override public void onTaskRemoved(@Nullable Intent rootIntent) {
        PlaybackEngine.save();
        super.onTaskRemoved(rootIntent);
    }

    @Override public void onDestroy() {
        if (session != null) {
            session.release();
            session = null;
        }
        player = null;
        PlaybackEngine.release();
        if (instance == this) instance = null;
        super.onDestroy();
    }

    /** 起動済みサービスの音声プレーヤー。未起動なら null。 */
    @Nullable static ExoPlayer player() {
        return PlaybackEngine.peek();
    }

    static boolean isRunning() {
        return instance != null;
    }

    @Nullable static MediaSession session() {
        PlaybackService current = instance;
        return current == null ? null : current.session;
    }
}
