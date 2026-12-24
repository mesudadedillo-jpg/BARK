package mx.digipyme.bark.falso;

import android.media.browse.MediaBrowser;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.service.media.MediaBrowserService;
import android.util.Log;
import java.util.ArrayList;
import java.util.List;

public class TocadiscosServicio extends MediaBrowserService {
    private MediaSession sesion;

    @Override public void onCreate() {
        super.onCreate();
        sesion = new MediaSession(this, "Tocadiscos");
        sesion.setCallback(new MediaSession.Callback() {
            @Override public void onPlayFromSearch(String q, Bundle x) { Log.i("Tocadiscos", "servicio|" + q); }
        });
        sesion.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY_FROM_SEARCH).setState(PlaybackState.STATE_PAUSED, 0, 1f).build());
        setSessionToken(sesion.getSessionToken());
    }
    @Override public void onDestroy() { sesion.release(); super.onDestroy(); }
    @Override public BrowserRoot onGetRoot(String quien, int uid, Bundle x) { return new BrowserRoot("raiz", null); }
    @Override public void onLoadChildren(String id, Result<List<MediaBrowser.MediaItem>> r) { r.sendResult(new ArrayList<>()); }
}
