package local.filehub.android;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;

/**
 * 音声用 ExoPlayer の唯一の持ち主。
 *
 * なぜ static なのか: プレーヤーを {@link PlaybackService} の中で作ると、UI 側は
 * サービスの生成完了を待たないと再生を始められない。サービスの onCreate はメイン
 * スレッドのキューで走るので、UI スレッドで待つと**永久に来ない**（実際にその実装で
 * 詰まった）。そこでプレーヤーはここで同期生成し、サービスは「既にあるプレーヤーを
 * 拾って MediaSession と通知を付ける」役に徹する。
 *
 * 寿命は Activity ではなくサービス側。画面が壊れても（ダークモード自動切替・タスク
 * スワイプ・回転）再生は続く。
 */
@UnstableApi
final class PlaybackEngine {

    @Nullable private static ExoPlayer player;
    @Nullable private static PlaybackQueueStore store;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Runnable checkpoint = new Runnable() {
        @Override public void run() {
            if (player != null && player.isPlaying()) {
                save();
                main.postDelayed(this, 2_000L);
            }
        }
    };

    private PlaybackEngine() {
    }

    /** 音声プレーヤーを取得。無ければ作る。メインスレッドから呼ぶこと。 */
    static synchronized ExoPlayer get(Context context) {
        if (player == null) {
            Context app = context.getApplicationContext();
            store = new PlaybackQueueStore(app);
            PlaybackQueueStore.Snapshot saved = store.load();
            player = build(app);
            if (saved != null) {
                player.setMediaItems(saved.items, saved.index, saved.position);
                player.setRepeatMode(saved.repeatMode);
                player.setPlaybackSpeed(saved.speed);
                player.setShuffleModeEnabled(saved.shuffle);
                // Restoring a queue must neither claim audio focus nor open Drive until the user resumes.
            }
            player.addListener(new Player.Listener() {
                @Override public void onEvents(Player current, Player.Events events) {
                    save();
                    main.removeCallbacks(checkpoint);
                    if (current.isPlaying()) main.postDelayed(checkpoint, 2_000L);
                }
                @Override public void onPositionDiscontinuity(Player.PositionInfo oldPosition, Player.PositionInfo nextPosition, int reason) {
                    if (store != null && oldPosition.mediaItem != null)
                        store.remember(oldPosition.mediaItem.mediaId,
                            reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION ? 0L : oldPosition.positionMs);
                }
                @Override public void onPlayWhenReadyChanged(boolean ready, int reason) {
                    if (!ready && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS && player != null) {
                        save();
                        player.stop(); // Netflix owns focus: stop unnecessary upstream loading, retain queue/position.
                    }
                }
            });
        }
        return player;
    }

    @Nullable static synchronized ExoPlayer restoreIfAvailable(Context context) {
        if (player != null && player.getMediaItemCount() > 0) return player;
        PlaybackQueueStore.Snapshot saved = new PlaybackQueueStore(context).load();
        if (saved == null) return null;
        ExoPlayer restored = get(context);
        if (restored.getMediaItemCount() == 0) {
            restored.setMediaItems(saved.items,saved.index,saved.position);
            restored.setRepeatMode(saved.repeatMode);
            restored.setPlaybackSpeed(saved.speed);
            restored.setShuffleModeEnabled(saved.shuffle);
        }
        return restored;
    }

    static void save() { if (store != null && player != null) store.save(player); }
    static void clearSavedQueue() { if (store != null) store.clear(); }

    static void prepareForResume(Player current) {
        if (current.getMediaItemCount() > 0 && (current.getPlaybackState() == Player.STATE_IDLE || current.getPlayerError() != null)) current.prepare();
    }

    static void resume(Player current, int index) {
        if (index < 0 || index >= current.getMediaItemCount()) return;
        if (index != current.getCurrentMediaItemIndex()) {
            long position = store == null ? 0L : store.positionFor(current.getMediaItemAt(index));
            current.seekTo(index, position);
        } else if (current.getPlaybackState() == Player.STATE_ENDED) current.seekTo(index, 0L);
        prepareForResume(current);
        current.play();
    }

    /** 既にあるプレーヤーだけ返す（無ければ null）。再生中かの判定に使う。 */
    @Nullable static synchronized ExoPlayer peek() {
        return player;
    }

    static synchronized void release() {
        if (player == null) return;
        save();
        main.removeCallbacks(checkpoint);
        try {
            player.release();
        } catch (Exception ignored) {
        }
        player = null;
        store = null;
    }

    private static ExoPlayer build(Context context) {
        // 音声はサイズより時間を優先して深く貯める。20秒溜まってから再生開始、
        // 詰まった後は5秒溜め直す（3秒だと再生↔停止を往復して「ぶつぶつ」になる）。
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
            .setBufferDurationsMs(20_000, 180_000, 3_000, 5_000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build();
        ExoPlayer built = new ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            // リモート/Driveの読み出しはディスクキャッシュ経由（ローカルは素通し）
            .setMediaSourceFactory(new DefaultMediaSourceFactory(PlaybackCache.dataSourceFactory(context)))
            .build();
        // 次の曲を先に少し読んでおく。曲間で無音になる/頭が詰まるのを防ぐ。
        built.setPreloadConfiguration(new ExoPlayer.PreloadConfiguration(10_000_000L));
        // ネットワーク再生なので WAKE_MODE_NETWORK。ExoPlayer が WakeLock/WifiLock を
        // 自前で管理するので、アプリ側の手動ロックは音声には不要になる。
        built.setWakeMode(C.WAKE_MODE_NETWORK);
        built.setAudioAttributes(new AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build(), true);
        built.setHandleAudioBecomingNoisy(true);
        PlaybackStats.AUDIO.attach(built);
        return built;
    }
}
