package it.valori.fuelly;
import android.os.*; import android.util.*; import android.view.MotionEvent; import android.webkit.*; import java.lang.reflect.*;
public class HostActivity extends MainActivity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            Field f = MainActivity.class.getDeclaredField("web"); f.setAccessible(true); WebView w = (WebView) f.get(this);
            Handler m = new Handler(Looper.getMainLooper());
            w.setWebChromeClient(new WebChromeClient() { @Override public boolean onConsoleMessage(ConsoleMessage c) { Log.i("HOST", "console " + c.message() + " riga " + c.lineNumber()); return true; } });
            String open = "(function(){try{var T=performance.now(),n=0,t0=0;console.log('prova agente '+navigator.userAgent.replace(/.*Chrome/,'Chrome'));open3d();(function w(){if(car3){console.log('prova pronta in '+Math.round(performance.now()-T)+' ms, canvas '+el('c3Cv').clientWidth+'x'+el('c3Cv').clientHeight)}else if(performance.now()-T<15000)setTimeout(w,50);else console.log('prova MAI pronta '+el('c3Msg').textContent)})()}catch(e){console.log('ECC '+e.message)}return 1})()";
            String look = "'vista '+(car3?JSON.stringify(car3.at()):'niente')+' y='+Math.round(scrollY)+' chiusa='+el('c3').hidden+' msg='+el('c3Msg').textContent";
            m.postDelayed(() -> w.evaluateJavascript(open, null), 4000);
            new Thread(() -> { try (Mqtt q = Mqtt.tls("customer.streaming-cardata.bmwgroup.com", 9000)) { Log.i("HOST", "prova mqtt TLS ok"); q.connect("prova", "prova", "prova"); Log.i("HOST", "prova mqtt entrata"); } catch (Mqtt.Refused e) { Log.i("HOST", "prova mqtt rifiutata " + Integer.toHexString(e.code)); } catch (Exception e) { Log.i("HOST", "prova mqtt " + e); } }).start();
            m.postDelayed(() -> w.evaluateJavascript(look, x -> Log.i("HOST", "prova prima " + x)), 15000);
            m.postDelayed(() -> { long d = SystemClock.uptimeMillis(); for (int q = 0; q <= 20; q++) { int k = q; m.postDelayed(() -> { MotionEvent e = MotionEvent.obtain(d, SystemClock.uptimeMillis(), k == 0 ? 0 : k == 20 ? 1 : 2, w.getWidth() * (.8f - k * .025f), w.getHeight() * (.22f + k * .003f), 0); e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN); w.dispatchTouchEvent(e); e.recycle(); }, k * 30); } }, 24000);
            m.postDelayed(() -> w.evaluateJavascript(look, x -> Log.i("HOST", "prova girata " + x)), 27000);
            for (int q = 0; q < 4; q++) { int k = q; m.postDelayed(() -> w.evaluateJavascript(look, x -> Log.i("HOST", "prova ferma " + k + x)), 28000 + q * 3000); }
            m.postDelayed(() -> w.evaluateJavascript("(function(){var n=0,T=performance.now();(function s(){car3.draw();if(++n<20)requestAnimationFrame(s);else console.log('prova 20 quadri in '+Math.round(performance.now()-T)+' ms')})()})()", null), 42000);
            m.postDelayed(() -> w.evaluateJavascript(look, x -> Log.i("HOST", "prova dopo indietro " + x)), 50000);
        } catch (Exception e) { Log.e("HOST", "errore", e); }
    }
}
