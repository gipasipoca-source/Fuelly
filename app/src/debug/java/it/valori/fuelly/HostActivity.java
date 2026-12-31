package it.valori.fuelly;
import android.os.*; import android.util.*; import android.webkit.*; import java.lang.reflect.*;
public class HostActivity extends MainActivity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            Field f = MainActivity.class.getDeclaredField("web"); f.setAccessible(true); WebView w = (WebView) f.get(this);
            Handler m = new Handler(Looper.getMainLooper());
            w.setWebChromeClient(new WebChromeClient() { @Override public boolean onConsoleMessage(ConsoleMessage c) { Log.i("HOST", "console " + c.message() + " riga " + c.lineNumber()); return true; } });
            String js = "(function(){try{if(!window.J0){J0=A;var L=[1,2,3,4].map(function(i){return {id:i,name:'Prova '+i,brand:'',address:'Via '+i,town:'Milano',km:i,self:true,price:1.6+i/100,cost:50+i}});A=new Proxy(J0,{get:function(t,k){return k==='car'?function(){var s=JSON.parse(J0.state()),l=L.slice();if(s.byHand)l.sort(function(a,b){return s.favorites.indexOf(a.id)-s.favorites.indexOf(b.id)});return JSON.stringify({linked:true,fuel:'benzina',show:'favorites',litres:16,range:221,advice:{code:'wait',why:'nohistory',part:.32,fill:34,level:'ok',list:l}})}:function(){return t[k].apply(t,arguments)}}});var o=0;['touchstart','touchmove','touchend','touchcancel','contextmenu'].forEach(function(n){document.addEventListener(n,function(e){var p=e.touches&&e.touches[0];console.log('EV '+n+' '+Math.round(e.timeStamp)+' ora '+Math.round(performance.now())+(p?' '+Math.round(p.clientX)+','+Math.round(p.clientY):'')+' staccata='+!!dragging)},true)});carKey='';draw()}var r=[].slice.call(document.querySelectorAll('#carBox [data-id]')).map(function(e){var b=e.getBoundingClientRect();return e.dataset.id+':'+Math.round((b.left+b.width/3)*devicePixelRatio)+':'+Math.round((b.top+b.height/2)*devicePixelRatio)});return 'RIGHE '+r.join(' ')+' staccata='+!!dragging+' scheda='+!el('dlg').hidden+' tira='+!!pulling+' y='+Math.round(scrollY)+' byHand='+S.byHand+' vero='+JSON.parse(J0.state()).favorites}catch(e){return 'ECC '+e.message}})()";
            m.postDelayed(() -> w.evaluateJavascript(js, null), 3500);
            // da, a, millisecondi di attesa prima di muovere, durata del movimento
            int[][] g = {{1, 2, 420, 300}, {2, 1, 450, 300}, {1, 2, 500, 300}, {2, 1, 420, 300}, {1, 2, 1000, 300}};
            for (int k = 0; k < g.length; k++) { int[] a = g[k]; int n = k; m.postDelayed(() -> w.evaluateJavascript(js, x -> {
                Log.i("HOST", "prova " + n + " prima " + x);
                java.util.regex.Matcher r = java.util.regex.Pattern.compile("(\\d+):(\\d+):(\\d+)").matcher(x); float[][] p = new float[4][]; for (int q = 0; q < 4 && r.find(); q++) p[q] = new float[]{Float.parseFloat(r.group(2)), Float.parseFloat(r.group(3))};
                float X = p[a[0] - 1][0], Y = p[a[0] - 1][1], Z = p[a[1] - 1][1]; long down = SystemClock.uptimeMillis();
                java.util.function.BiConsumer<Integer, Float> send = (act, y) -> { android.view.MotionEvent e = android.view.MotionEvent.obtain(down, SystemClock.uptimeMillis(), act, X, y, 0); e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN); w.dispatchTouchEvent(e); e.recycle(); };
                send.accept(0, Y);
                int steps = a[3] / 16; for (int q = 1; q <= steps; q++) { float y = Y + (Z - Y) * q / steps; m.postDelayed(() -> send.accept(2, y), a[2] + q * 16); }
                m.postDelayed(() -> send.accept(1, Z), a[2] + a[3] + (steps > 0 ? 500 : 60));
                m.postDelayed(() -> w.evaluateJavascript(js, z -> Log.i("HOST", "prova " + n + " dopo " + z)), a[2] + a[3] + 1400);
            }), 6000 + k * 4500); }
        } catch (Exception e) { Log.e("HOST", "errore", e); }
    }
}
