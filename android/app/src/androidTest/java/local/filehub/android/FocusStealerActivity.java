package local.filehub.android;

import android.app.Activity;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Bundle;
import android.widget.TextView;

/** Runs in the separate test APK's UID; models a movie app claiming permanent audio focus. */
public final class FocusStealerActivity extends Activity {
    private AudioManager manager;
    private AudioFocusRequest request;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        manager=(AudioManager)getSystemService(AUDIO_SERVICE);
        request=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
            .setOnAudioFocusChangeListener(change -> {}).build();
        TextView status=new TextView(this);
        status.setText("Movie audio focus fixture: "+manager.requestAudioFocus(request));
        status.setTextSize(22); setContentView(status);
    }
    @Override public void onDestroy() {
        if(manager!=null&&request!=null)manager.abandonAudioFocusRequest(request);
        super.onDestroy();
    }
}
