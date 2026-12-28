package local.filehub.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Durable queue and per-track positions; never stores credentials or temporary bridge URLs. */
@UnstableApi
final class PlaybackQueueStore {
    static final String PREFS = "filnio_playback";
    static final String STATE = "queue_v1";
    private final SharedPreferences prefs;
    private final Map<String, Long> positions = new HashMap<>();

    PlaybackQueueStore(Context context) { prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static final class Snapshot {
        final List<MediaItem> items;
        final int index;
        final long position;
        final int repeatMode;
        final float speed;
        final boolean shuffle;
        Snapshot(List<MediaItem> items, int index, long position, int repeatMode, float speed, boolean shuffle) {
            this.items=items; this.index=index; this.position=position; this.repeatMode=repeatMode; this.speed=speed; this.shuffle=shuffle;
        }
    }

    void remember(String id, long position) {
        if (id != null && !id.isEmpty()) positions.put(id, Math.max(0L, position));
    }

    long positionFor(MediaItem item) { return positions.containsKey(item.mediaId) ? positions.get(item.mediaId) : 0L; }

    void save(Player player) {
        if (player.getMediaItemCount() == 0) return; // A service release must not erase the resumable queue.
        try {
            int index = Math.max(0, player.getCurrentMediaItemIndex());
            MediaItem current = player.getCurrentMediaItem();
            long position = player.getPlaybackState() == Player.STATE_ENDED ? 0L : Math.max(0L, player.getCurrentPosition());
            if (current != null) remember(current.mediaId, position);
            JSONArray rows = new JSONArray();
            for (int i=0; i<player.getMediaItemCount(); i++) {
                MediaItem item = player.getMediaItemAt(i);
                Uri uri = item.localConfiguration == null ? null : item.localConfiguration.uri;
                JSONObject row = new JSONObject();
                row.put("id", item.mediaId);
                row.put("uri", durableUri(uri) ? uri.toString() : "");
                row.put("title", item.mediaMetadata.title == null ? "" : item.mediaMetadata.title.toString());
                row.put("artist", item.mediaMetadata.artist == null ? "" : item.mediaMetadata.artist.toString());
                row.put("album", item.mediaMetadata.albumTitle == null ? "FILNIO" : item.mediaMetadata.albumTitle.toString());
                Bundle extras = item.mediaMetadata.extras;
                row.put("name", extras == null ? "" : extras.getString("filnio.name", ""));
                row.put("size", extras == null ? 0L : extras.getLong("filnio.size", 0L));
                row.put("modified", extras == null ? 0L : extras.getLong("filnio.modified", 0L));
                row.put("position", positionFor(item));
                rows.put(row);
            }
            JSONObject state = new JSONObject();
            state.put("version",1); state.put("items",rows); state.put("index",index); state.put("position",position);
            state.put("repeat",player.getRepeatMode()); state.put("speed",player.getPlaybackParameters().speed);
            state.put("shuffle",player.getShuffleModeEnabled());
            prefs.edit().putString(STATE,state.toString()).apply();
        } catch (Exception ignored) { /* Keep the previous complete snapshot if serialization fails. */ }
    }

    Snapshot load() {
        try {
            String raw = prefs.getString(STATE, "");
            if (raw.isEmpty()) return null;
            JSONObject state = new JSONObject(raw);
            if (state.optInt("version") != 1) return null;
            JSONArray rows = state.getJSONArray("items");
            if (rows.length() == 0 || rows.length() > 10_000) return null;
            List<MediaItem> items = new ArrayList<>();
            for (int i=0; i<rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                Uri uri = Uri.parse(row.getString("uri"));
                if (!durableUri(uri)) return null; // Remote bridge sessions need reauthentication, never replay expired tokens.
                String id = row.getString("id");
                Bundle extras = new Bundle();
                extras.putString("filnio.name",row.optString("name"));
                extras.putLong("filnio.size",row.optLong("size")); extras.putLong("filnio.modified",row.optLong("modified"));
                MediaItem.Builder builder = new MediaItem.Builder().setMediaId(id).setUri(uri)
                    .setMediaMetadata(new MediaMetadata.Builder().setTitle(row.optString("title"))
                        .setArtist(row.optString("artist")).setAlbumTitle(row.optString("album","FILNIO"))
                        .setTrackNumber(i+1).setTotalTrackCount(rows.length()).setExtras(extras).build());
                if ("content".equals(uri.getScheme())) builder.setCustomCacheKey("content:"+uri);
                items.add(builder.build()); remember(id,row.optLong("position",0L));
            }
            int index = Math.max(0,Math.min(items.size()-1,state.optInt("index")));
            float speed = (float) state.optDouble("speed",1.0);
            if (!Float.isFinite(speed) || speed < .25f || speed > 4f) speed=1f;
            int repeat = state.optInt("repeat",Player.REPEAT_MODE_OFF);
            if (repeat < Player.REPEAT_MODE_OFF || repeat > Player.REPEAT_MODE_ALL) repeat=Player.REPEAT_MODE_OFF;
            return new Snapshot(items,index,Math.max(0L,state.optLong("position")),repeat,speed,state.optBoolean("shuffle"));
        } catch (Exception invalid) { return null; }
    }

    void clear() { positions.clear(); prefs.edit().remove(STATE).apply(); }

    private static boolean durableUri(Uri uri) {
        return uri != null && ("content".equals(uri.getScheme()) || "file".equals(uri.getScheme()));
    }
}
