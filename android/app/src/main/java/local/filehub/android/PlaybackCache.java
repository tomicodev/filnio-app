package local.filehub.android;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.TransferListener;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 再生済みバイトをディスクに残す読み出しキャッシュ。
 *
 * リモート（SFTP/SMB をローカルHTTPブリッジ経由で読む）と Google Drive などの
 * content:// は、同じ曲を聞き直すたびに毎回ネットワークから取り直していた。
 * 一度読んだところをディスクに残せば、聞き直しは即時になり、途中で回線が
 * ふらついても既に読んだ範囲は影響を受けない。
 *
 * ローカルファイル（file://）は素通しする。ディスクにあるものをディスクに
 * コピーしても二重に容量を食うだけで得がない。
 */
@UnstableApi
final class PlaybackCache {

    /** 上限。超えたら参照が古いものから捨てる。 */
    private static final long MAX_BYTES = 512L * 1024L * 1024L;

    @Nullable private static SimpleCache cache;

    private PlaybackCache() {
    }

    static synchronized SimpleCache get(Context context) {
        if (cache == null) {
            Context app = context.getApplicationContext();
            File dir = new File(app.getCacheDir(), "media");
            cache = new SimpleCache(
                dir,
                new LeastRecentlyUsedCacheEvictor(MAX_BYTES),
                new StandaloneDatabaseProvider(app));
        }
        return cache;
    }

    private static int cachedOpens;
    private static int directOpens;

    private static synchronized void countOpen(boolean viaCache) {
        if (viaCache) cachedOpens++;
        else directOpens++;
    }

    /** 診断画面用。どちらの経路で何回読んだか（キャッシュが効いているかの確認）。 */
    static synchronized String openSummary() {
        return cachedOpens + " cached / " + directOpens + " direct";
    }

    /** 実測用。キャッシュが今どれだけ使われているか。 */
    static synchronized long usedBytes() {
        return cache == null ? 0L : cache.getCacheSpace();
    }

    /**
     * URI のスキームを見て、キャッシュ経由か素通しかを選ぶ DataSource ファクトリ。
     * どちらを使うかは open() で URI を見るまで決まらないので、両方作って持たせる。
     */
    static DataSource.Factory dataSourceFactory(Context context) {
        Context app = context.getApplicationContext();
        DataSource.Factory plain = new DefaultDataSource.Factory(app);
        DataSource.Factory cached = new CacheDataSource.Factory()
            .setCache(get(app))
            .setUpstreamDataSourceFactory(new DefaultDataSource.Factory(app))
            // キャッシュ書き込みが失敗しても再生は続ける（容量不足で無音になるのは論外）
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
        return () -> new SchemeAware(plain.createDataSource(), cached.createDataSource());
    }

    private static boolean shouldCache(@Nullable Uri uri) {
        if (uri == null) return false;
        String scheme = uri.getScheme();
        if (scheme == null) return false;
        switch (scheme) {
            case "http":
            case "https":
            case "content":
                return true;
            default:
                // file / asset / rawresource / android.resource など、既に手元にあるもの
                return false;
        }
    }

    /** open() の時点で URI を見て、キャッシュ付きか素通しかに振り分ける薄い委譲。 */
    private static final class SchemeAware implements DataSource {
        private final DataSource plain;
        private final DataSource cached;
        private final List<TransferListener> listeners = new ArrayList<>();
        @Nullable private DataSource active;

        SchemeAware(DataSource plain, DataSource cached) {
            this.plain = plain;
            this.cached = cached;
        }

        @Override public void addTransferListener(TransferListener transferListener) {
            listeners.add(transferListener);
            plain.addTransferListener(transferListener);
            cached.addTransferListener(transferListener);
        }

        @Override public long open(DataSpec dataSpec) throws IOException {
            boolean useCache = shouldCache(dataSpec.uri);
            active = useCache ? cached : plain;
            countOpen(useCache);
            return active.open(dataSpec);
        }

        @Override public int read(byte[] buffer, int offset, int length) throws IOException {
            if (active == null) throw new IOException("read before open");
            return active.read(buffer, offset, length);
        }

        @Nullable @Override public Uri getUri() {
            return active == null ? null : active.getUri();
        }

        @Override public Map<String, List<String>> getResponseHeaders() {
            return active == null ? DataSource.super.getResponseHeaders() : active.getResponseHeaders();
        }

        @Override public void close() throws IOException {
            DataSource current = active;
            active = null;
            if (current != null) current.close();
        }
    }
}
