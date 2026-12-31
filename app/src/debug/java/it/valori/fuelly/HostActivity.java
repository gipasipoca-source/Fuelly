package it.valori.fuelly;
import android.os.*; import android.util.*; import android.webkit.*; import java.lang.reflect.*;
public class HostActivity extends MainActivity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            Field f = MainActivity.class.getDeclaredField("web"); f.setAccessible(true); WebView w = (WebView) f.get(this);
            Handler m = new Handler(Looper.getMainLooper());
            w.setWebChromeClient(new WebChromeClient() { @Override public boolean onConsoleMessage(ConsoleMessage c) { Log.i("HOST", "console " + c.message() + " riga " + c.lineNumber()); return true; } });
            for (int i = 0; i < 6; i++) {
                String t = "zz00" + i + "zz";
                m.postDelayed(() -> w.evaluateJavascript("(function(){document.getElementById('stPlate').click();var a=openId,h=el('dlg').hidden;document.getElementById('fT').value='" + t + "';document.getElementById('dGo').click();return [a,h,openId,el('dlg').hidden,tabNow(),(parse(A.car())||{}).plate,S.busy,document.getElementById('stPlate').innerText].join('|')})()", x -> Log.i("HOST", x + " salvata " + new Settings(this).plate())), 12000 + i * 1500);
            }
            m.postDelayed(() -> w.evaluateJavascript("document.getElementById('stPlate').innerText", x -> Log.i("HOST", "alla fine " + x)), 23000);
        } catch (Exception e) { Log.e("HOST", "errore", e); }
    }
}
