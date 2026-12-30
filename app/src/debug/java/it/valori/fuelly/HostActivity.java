package it.valori.fuelly;
import android.app.Activity; import android.content.*; import android.graphics.*; import android.os.*; import android.util.*; import android.view.*; import android.widget.*;
import org.json.JSONObject;
public class HostActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout all = new FrameLayout(this); all.setBackgroundColor(0xFF3E8AA8); setContentView(all);
        float d = getResources().getDisplayMetrics().density; int W = getResources().getDisplayMetrics().widthPixels; int x = 0, y = (int) (30 * d);
        try {
            java.lang.reflect.Method m = Widget.class.getDeclaredMethod("fill", Context.class, int.class, JSONObject.class, Bitmap.class, float.class, float.class); m.setAccessible(true);
            Bitmap car = BitmapFactory.decodeFile(new java.io.File(getFilesDir(), "auto.png").getPath());
            for (int k = 0; k < 2; k++) for (String code : new String[]{"wait", "good", "now", "full", "soon"}) for (boolean it : new boolean[]{true, false}) for (String s : Phrase.all(code, it)) {
                int w = (int) ((k == 0 ? 157 : 110) * d), h = (int) ((k == 0 ? 149 : 60) * d);
                if (x + w > W) { x = 0; y += (int) ((k == 0 ? 153 : 63) * d); }
                JSONObject o = new JSONObject().put("title", s).put("facts", "16 / 50 litri · 221 km").put("short", "16/50 L · 221 km").put("part", .32).put("station", "Antonioli").put("price", "1,820 €");
                RemoteViews r = (RemoteViews) m.invoke(null, this, k == 0 ? R.layout.widget_small : R.layout.widget_strip, o, k == 0 ? car : null, k == 0 ? 17f : 13f, k == 0 ? 14.5f : 12f);
                View v = r.apply(this, all); FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w - 4, h - 4); p.leftMargin = x; p.topMargin = y; all.addView(v, p); x += w;
                final int kk = k; v.postDelayed(() -> { TextView t = v.findViewById(R.id.w_title); int n = t.getLineCount(); if (t.getLayout().getEllipsisCount(n - 1) > 0) Log.i("HOST", "TAGLIATA " + kk + " " + s); }, 1500);
                if (k == 0 && code.equals("soon") && !it && s.startsWith("A pit")) { x = 0; y += (int) (153 * d); }
            }
        } catch (Exception e) { Log.e("HOST", "errore", e); }
    }
}
