package it.valori.fuelly;
import android.app.*; import android.content.*; import android.os.*; import android.util.*;
public class HostActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Settings s = new Settings(this);
        try { Log.i("HOST", "navigatori " + Navigator.apps(this)); } catch (Exception e) { Log.e("HOST", "errore", e); }
        String nav = getIntent().getStringExtra("nav");
        if (nav != null) { Log.i("HOST", "set " + s.set("nav", nav)); Navigator.go(this, 44.7, 10.6, "Prova"); return; }
        Log.i("HOST", "scena " + s.set("scene", "auto") + " " + s.set("scene", "boh"));
        Weather.refresh(this, 44.7012, 10.6034, () -> Log.i("HOST", "meteo " + Weather.now(this)));
        new Handler(Looper.getMainLooper()).postDelayed(() -> Log.i("HOST", "salvato " + getSharedPreferences("weather", 0).getAll()), 6000);
    }
}
