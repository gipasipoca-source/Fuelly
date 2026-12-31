package it.valori.fuelly;
import android.os.*; import android.util.*; import android.webkit.*; import java.lang.reflect.*;
public class HostActivity extends MainActivity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            Field f = MainActivity.class.getDeclaredField("web"); f.setAccessible(true); WebView w = (WebView) f.get(this);
            Handler m = new Handler(Looper.getMainLooper());
            m.postDelayed(() -> w.evaluateJavascript("document.getElementById('stPlate').click();document.getElementById('fT').value='zz000zz';document.getElementById('dGo').click();document.getElementById('stBox').scrollIntoView();document.getElementById('stCar').innerText", x -> Log.i("HOST", x + " salvata " + new Settings(this).plate())), 15000);
        } catch (Exception e) { Log.e("HOST", "errore", e); }
    }
}
