package it.valori.fuelly;
import android.app.Activity; import android.appwidget.*; import android.content.*; import android.graphics.Color; import android.os.*; import android.util.*; import android.view.*; import android.widget.*;
public class HostActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (getIntent().hasExtra("j")) { try { Log.i("HOST", "agg " + Car.editFill(this, 0, "2026-12-20", 30, 1.8, "Prova") + Car.editFill(this, 0, "boh", 30, 1.8, "")); Car.setInspection(this, "2027-01");
            Log.i("HOST", "diario " + Car.journal(this)); Car.remindServices(this); Car.remindServices(this); Car.refresh(this, 0, () -> Log.i("HOST", "letto " + Car.busy)); } catch (Exception e) { Log.e("HOST", "errore", e); } return; }
        AppWidgetManager m = AppWidgetManager.getInstance(this); AppWidgetHost h = new AppWidgetHost(this, 77); h.deleteHost(); h.startListening();
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setBackgroundColor(0xFF3E8AA8); col.setPadding(20, 120, 20, 20);
        LinearLayout row = null; float d = getResources().getDisplayMetrics().density;
        int[][] sizes = {{110, 60}, {230, 60}, {157, 149}, {190, 130}, {370, 130}, {370, 290}};
        for (int i = 0; i < sizes.length; i++) {
            if (i % 2 == 0 && i < 4 || i >= 4) { row = new LinearLayout(this); col.addView(row); }
            int id = h.allocateAppWidgetId(); boolean ok = m.bindAppWidgetIdIfAllowed(id, new ComponentName(this, Widget.class)); Log.i("HOST", "bind " + ok);
            if (!ok) continue;
            AppWidgetHostView v = h.createView(this, id, m.getAppWidgetInfo(id)); v.setPadding(0, 0, 0, 0);
            Bundle o = new Bundle(); int w = sizes[i][0], y = sizes[i][1];
            if (Build.VERSION.SDK_INT >= 31) v.updateAppWidgetSize(o, java.util.List.of(new SizeF(w, y))); else v.updateAppWidgetSize(o, w, y, w, y);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams((int) (w * d), (int) (y * d)); p.setMargins(14, 14, 14, 14); row.addView(v, p);
        }
        setContentView(col);
        ImageView icon = new ImageView(this); icon.setImageResource(R.mipmap.ic_launcher); col.addView(icon, new LinearLayout.LayoutParams((int) (64 * d), (int) (64 * d)));
        new Handler(Looper.getMainLooper()).postDelayed(() -> Widget.draw(this, null), 2500);
    }
}
