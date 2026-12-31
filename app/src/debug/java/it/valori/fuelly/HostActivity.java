package it.valori.fuelly;
import android.os.*; import android.util.*; import android.webkit.*; import java.lang.reflect.*;
public class HostActivity extends MainActivity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            Field f = MainActivity.class.getDeclaredField("web"); f.setAccessible(true); WebView w = (WebView) f.get(this);
            Handler m = new Handler(Looper.getMainLooper());
            w.setWebChromeClient(new WebChromeClient() { @Override public boolean onConsoleMessage(ConsoleMessage c) { Log.i("HOST", "console " + c.message() + " riga " + c.lineNumber()); return true; } });
            int first = getIntent().getIntExtra("primo", 3000);
            w.evaluateJavascript("1", null);
            for (int i = 0; i < 40; i++) {
                String t = "zz" + (100 + i) + "zz";
                m.postDelayed(() -> w.evaluateJavascript("(function(){try{if(!document.getElementById('stPlate'))return 'presto';window.onerror=function(m,u,l,c){console.log('ERRORE '+m+' '+l+':'+c)};document.getElementById('stPlate').click();document.getElementById('fT').value='" + t + "';document.getElementById('dGo').click();var ok=document.getElementById('stPlate').innerText.replace(/ /g,'').indexOf('" + t.toUpperCase() + "')>0;return ok?'ok':['NO',S.ready,S.busy,S.locating,el('dlg').hidden,document.getElementById('stPlate').innerText,(parse(A.car())||{}).plate].join('|')}catch(e){return 'ECC '+e.message+' '+e.stack}})()", x -> Log.i("HOST", first + " " + t + " " + x)), first + i * 500);
            }
        } catch (Exception e) { Log.e("HOST", "errore", e); }
    }
}
