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
            for (int i = 0; i < 80; i++) m.postDelayed(() -> w.evaluateJavascript(js, x -> { int[] p = new int[2]; w.getLocationOnScreen(p); Log.i("HOST", p[0] + "," + p[1] + " " + x); }), 4000 + i * 500);
        } catch (Exception e) { Log.e("HOST", "errore", e); }
    }
}
