package it.valori.fuelly;
import android.app.*; import android.content.*; import android.os.*; import android.util.*; import android.view.*; import android.widget.*; import org.json.*; import java.lang.reflect.*;
public class HostActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout all = new LinearLayout(this); all.setOrientation(LinearLayout.VERTICAL); all.setBackgroundColor(0xFF7788AA); all.setPadding(20, 90, 20, 20);
        ScrollView sv = new ScrollView(this); sv.addView(all); setContentView(sv);
        Widget.setOpacity(this, 90);
        try {
            Method data = Widget.class.getDeclaredMethod("data", Context.class); data.setAccessible(true);
            Method fill = null; for (Method m : Widget.class.getDeclaredMethods()) if (m.getName().equals("fill")) fill = m; fill.setAccessible(true);
            float dp = getResources().getDisplayMetrics().density;
            for (int[] x : new int[][]{{10, 200}, {14, 200}, {14, 100}, {16, 221}}) {
                getSharedPreferences("car", 0).edit().putString("state", new JSONObject().put("refresh", "finto").put("litres", x[0]).put("range", x[1]).put("read", System.currentTimeMillis()).put("heard", "2026-12-30T07:10:00Z").toString()).commit();
                JSONObject d = (JSONObject) data.invoke(null, this);
                Log.i("HOST", x[0] + " L " + x[1] + " km: " + d.optString("level") + " | " + d.optString("title"));
                LinearLayout row = new LinearLayout(this); all.addView(row);
                int[] ids = {R.layout.widget_wide, R.layout.widget_small, R.layout.widget_strip, R.layout.widget_tall};
                for (int id : ids) { View v = ((RemoteViews) fill.invoke(null, this, id, d, null, 110, 110, 11f, 9f)).apply(this, row); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams((int) (93 * dp), (int) (130 * dp)); p.setMargins(4, 4, 4, 4); row.addView(v, p); }
            }
        } catch (Exception e) { Log.e("HOST", "errore", e); }
    }
}
