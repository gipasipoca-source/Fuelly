package it.valori.fuelly;
import android.app.*; import android.content.*; import android.media.*; import android.os.*; import android.util.*; import java.lang.reflect.*;
public class HostActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Settings s = new Settings(this);
        Log.i("HOST", "di partenza " + s.horn() + " " + s.hornVolume() + ", set " + s.set("horn", "1") + s.horn() + s.set("hornVolume", "5") + s.hornVolume() + s.set("hornVolume", "60") + s.hornVolume());
        new Thread(() -> {
            AudioManager m = getSystemService(AudioManager.class);
            for (int i = 0; i < 2; i++) {
                Horn.play(this, 60);
                try {
                    Field f = Horn.class.getDeclaredField("track"); f.setAccessible(true); AudioTrack t = (AudioTrack) f.get(null);
                    if (t == null) { Log.i("HOST", "ringer " + m.getRingerMode() + ": nessun suono"); return; }
                    SystemClock.sleep(300); int a = t.getPlaybackHeadPosition(); SystemClock.sleep(900);
                    Log.i("HOST", "ringer " + m.getRingerMode() + " volta " + i + ": a 300 ms " + a + ", alla fine " + t.getPlaybackHeadPosition() + " di " + Horn.samples().length + ", canale " + t.getStreamType() + " (5 = notifiche), musica ferma? " + !m.isMusicActive());
                } catch (Exception e) { Log.e("HOST", "errore", e); }
            }
        }).start();
    }
}
