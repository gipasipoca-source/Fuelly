package it.valori.fuelly;
import android.os.*; import android.util.*; import android.webkit.*; import java.lang.reflect.*;
public class HostActivity extends MainActivity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            Field f = MainActivity.class.getDeclaredField("web"); f.setAccessible(true); WebView w = (WebView) f.get(this);
            Handler m = new Handler(Looper.getMainLooper());
            m.postDelayed(() -> w.evaluateJavascript("document.getElementById('stBox').scrollIntoView();document.getElementById('stOpen').innerText+' | '+document.getElementById('stAt').innerText+' | '+document.getElementById('jDue').innerText", s -> Log.i("HOST", s)), 9000);
            m.postDelayed(() -> w.evaluateJavascript("document.getElementById('myBmw').click()", null), 15000);
        } catch (Exception e) { Log.e("HOST", "errore", e); }
    }
}
