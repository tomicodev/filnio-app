package local.filehub.android;

import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;

/**
 * 再生の詰まり具合を数値で残すための計測。
 *
 * 「ぶつぶつ止まる」「勝手に止まる」を体感でなく回数と秒数で比較できるようにする。
 * チューニング（バッファ値・転送設定）の効果はここの数値で判定する。
 */
@UnstableApi
final class PlaybackStats {
    /** 直近セッションの計測値。プロセス内で共有する（Activity再生成をまたいで残す）。 */
    static final PlaybackStats AUDIO = new PlaybackStats("Audio");
    static final PlaybackStats VIDEO = new PlaybackStats("Video");

    private final String label;
    private int rebuffers;
    private long stalledMs;
    private long stallStartedAt;
    private long lastBitrateEstimate;
    private long startedAt;
    private long firstFrameMs = -1;

    private PlaybackStats(String label) {
        this.label = label;
    }

    synchronized void reset() {
        rebuffers = 0;
        stalledMs = 0;
        stallStartedAt = 0;
        lastBitrateEstimate = 0;
        startedAt = System.currentTimeMillis();
        firstFrameMs = -1;
    }

    private synchronized void onBuffering() {
        // 再生開始前の初回バッファリングは「詰まり」に数えない
        if (firstFrameMs < 0 || stallStartedAt != 0) return;
        rebuffers++;
        stallStartedAt = System.currentTimeMillis();
    }

    private synchronized void onReady() {
        if (firstFrameMs < 0 && startedAt > 0) firstFrameMs = System.currentTimeMillis() - startedAt;
        if (stallStartedAt != 0) {
            stalledMs += System.currentTimeMillis() - stallStartedAt;
            stallStartedAt = 0;
        }
    }

    private synchronized void onBandwidth(long bitrateEstimate) {
        lastBitrateEstimate = bitrateEstimate;
    }

    /** 診断画面に出す1行サマリ。 */
    synchronized String summary() {
        long stall = stalledMs + (stallStartedAt == 0 ? 0 : System.currentTimeMillis() - stallStartedAt);
        StringBuilder text = new StringBuilder();
        text.append(rebuffers).append(" stalls");
        if (stall > 0) text.append(" / ").append(stall / 1000).append("s stalled");
        if (firstFrameMs >= 0) text.append(" / start ").append(firstFrameMs).append("ms");
        if (lastBitrateEstimate > 0) text.append(" / ").append(lastBitrateEstimate / 1_000_000L).append("Mbps est");
        return text.toString();
    }

    synchronized int rebufferCount() {
        return rebuffers;
    }

    /** プレーヤーに計測を取り付ける。取り付けたリスナは release とともに消える。 */
    void attach(ExoPlayer player) {
        if (player == null) return;
        reset();
        player.addAnalyticsListener(new AnalyticsListener() {
            @Override public void onPlaybackStateChanged(EventTime eventTime, int state) {
                if (state == Player.STATE_BUFFERING) onBuffering();
                else if (state == Player.STATE_READY) onReady();
            }

            @Override public void onBandwidthEstimate(EventTime eventTime, int totalLoadTimeMs, long totalBytesLoaded, long bitrateEstimate) {
                onBandwidth(bitrateEstimate);
            }
        });
    }

    String label() {
        return label;
    }
}
