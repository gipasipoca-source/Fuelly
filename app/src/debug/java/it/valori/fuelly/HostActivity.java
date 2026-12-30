package it.valori.fuelly;
import android.app.Activity; import android.content.*; import android.graphics.*; import android.os.*; import android.util.*; import android.view.*; import android.widget.*;
import org.json.JSONObject;
public class HostActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout all = new FrameLayout(this); all.setBackgroundColor(0xFF3E8AA8); setContentView(all);
        float d = getResources().getDisplayMetrics().density; int W = getResources().getDisplayMetrics().widthPixels; int x = 0, y = (int) (30 * d);
        try {
            java.lang.reflect.Method m = Widget.class.getDeclaredMethod("fill", Context.class, int.class, JSONObject.class, Bitmap.class, int.class, int.class, float.class, float.class); m.setAccessible(true);
            Log.i("HOST", "foto " + Car.shown(this).getName());
            java.lang.reflect.Method ph = Widget.class.getDeclaredMethod("photo", Context.class); ph.setAccessible(true); Bitmap car = (Bitmap) ph.invoke(null, this);
            // larghezza, altezza vere, poi layout e misure di Widget.views
            Object[][] K = {{168, 159, R.layout.widget_small, 165, 150, 19f, 16f}, {352, 159, R.layout.widget_wide, 330, 145, 20.5f, 17f}, {112, 60, R.layout.widget_strip, 100, 56, 14f, 12.5f}, {232, 60, R.layout.widget_strip, 180, 56, 16f, 13.5f}};
            int only = getIntent().getIntExtra("k", 0); boolean lang = getIntent().getIntExtra("it", 1) == 1;
            Object[] q = K[only]; int w = (int) ((int) q[0] * d), h = (int) ((int) q[1] * d);
            for (String code : new String[]{"wait", "good", "now", "full", "soon", "brim"}) for (String s : Phrase.all(code, lang)) {
                if (x + w > W) { x = 0; y += h + 6; }
                JSONObject o = new JSONObject().put("title", s).put("facts", "16 / 50 litri · 221 km").put("short", "16/50 L · 221 km").put("part", .32).put("station", "Eredi Antonioli").put("price", "1,820 €");
                RemoteViews r = (RemoteViews) m.invoke(null, this, q[2], o, only == 2 ? null : car, q[3], q[4], q[5], q[6]);
                View v = r.apply(this, all); FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w - 4, h); p.leftMargin = x; p.topMargin = y; all.addView(v, p); x += w;
                v.postDelayed(() -> { TextView t = v.findViewById(R.id.w_title); if (t.getLayout().getEllipsisCount(t.getLineCount() - 1) > 0) Log.i("HOST", "TAGLIATA " + only + " " + s); TextView f = v.findViewById(R.id.w_facts); if (f.getLayout().getEllipsisCount(0) > 0) Log.i("HOST", "TAGLIATI I LITRI " + only); }, 1500);
            }
        } catch (Exception e) { Log.e("HOST", "errore", e); }
    }
}
