package it.valori.fuelly;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Widget per la schermata Home: foto dell'auto, litri e autonomia, consiglio e distributore (il più economico o il preferito, come in Dettagli).
 * Senza un'auto collegata mostra solo il distributore. Si ridisegna dopo ogni aggiornamento in secondo piano e quando si lascia l'app.
 */
public class Widget extends AppWidgetProvider {
    static final String PREFS = "widget";
    static final int DEFAULT_OPACITY = 30;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        PendingResult r = goAsync();
        draw(c, r::finish);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle options) {
        // Da Android 12 le misure sono già tutte nel widget e sceglie il launcher.
        if (Build.VERSION.SDK_INT >= 31) return;
        PendingResult r = goAsync();
        draw(c, r::finish);
    }

    /** Ridisegna tutti i widget; done (può essere null) viene chiamato alla fine. */
    static void draw(Context context, Runnable done) {
        Context c = context.getApplicationContext();
        WORK.execute(() -> {
            try {
                AppWidgetManager m = AppWidgetManager.getInstance(c);
                int[] ids = m == null ? new int[0] : m.getAppWidgetIds(new ComponentName(c, Widget.class));
                if (ids.length > 0) {
                    JSONObject data = data(c);
                    Bitmap car = data.optBoolean("car") ? photo(c) : null;
                    for (int id : ids) m.updateAppWidget(id, views(c, data, car, m.getAppWidgetOptions(id)));
                }
            } catch (JSONException | RuntimeException e) {
                // resta il widget di prima
            } finally {
                if (done != null) done.run();
            }
        });
    }

    /** I testi già pronti. Se i prezzi non sono in memoria (processo appena partito) il distributore è quello dell'ultima volta. */
    private static JSONObject data(Context c) throws JSONException {
        boolean it = "it".equals(Lang.get(c));
        Locale l = it ? Locale.ITALY : Locale.US;
        Settings s = new Settings(c);
        JSONObject car = Car.state(c), a = car.optJSONObject("advice"), o = new JSONObject().put("car", a != null);
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Prices db = Store.db;
        String key = (a != null) + "|" + (a == null ? s.fuel() : Car.fuel(c)) + "|" + s.mode() + "|" + s.carShow();
        JSONObject best = null;
        if (db != null) {
            JSONArray list = a != null ? null
                    : Engine.fillAt(db, "favorites".equals(s.carShow()) ? s.favorites() : null, s.fuel(), s.mode(), s.lat(), s.lon(), s.radius(), 0);
            best = a != null ? a.optJSONObject("best") : list.optJSONObject(0);
            p.edit().putString("best", best == null ? "" : best.toString()).putString("key", key).apply();
        } else if (key.equals(p.getString("key", "")) && !p.getString("best", "").isEmpty()) {
            best = new JSONObject(p.getString("best", ""));
        }
        String station = "", price = "";
        if (best != null) {
            String brand = best.optString("brand");
            station = brand.isEmpty() || "pompe bianche".equalsIgnoreCase(brand) ? best.optString("name") : brand;
            price = String.format(l, "%.3f €", best.getDouble("price"));
        }
        if (a != null) {
            double litres = car.getDouble("litres"), full = litres + a.getDouble("fill");
            String range = car.has("range") ? String.format(l, " · %.0f km", car.getDouble("range")) : "";
            o.put("title", a.getString("phrase")).put("facts", String.format(l, it ? "%.0f / %.0f litri" : "%.0f / %.0f litres", litres, full) + range)
                    .put("short", String.format(l, "%.0f/%.0f L", litres, full) + range).put("part", a.getDouble("part")).put("level", a.getString("level")).put("station", station).put("price", price);
        } else if (best != null) {
            o.put("title", price).put("facts", station).put("station", best.optString("address")).put("price", "");
        } else {
            o.put("title", "Fuel for my BMW").put("facts", it ? "Apri l'app per vedere i prezzi" : "Open the app to see prices");
        }
        return o;
    }

    private static RemoteViews views(Context c, JSONObject data, Bitmap car, Bundle options) throws JSONException {
        // Dalla misura più piccola alla più grande, in dp.
        Map<SizeF, RemoteViews> all = new LinkedHashMap<>();
        put(all, c, R.layout.widget_strip, data, null, 100, 40, 13, 12);
        put(all, c, R.layout.widget_strip, data, null, 100, 56, 14, 12.5f);
        put(all, c, R.layout.widget_strip, data, car, 180, 40, 15, 13);
        put(all, c, R.layout.widget_strip, data, car, 180, 56, 14, 12.5f);
        put(all, c, R.layout.widget_small, data, car, 100, 105, 14.5f, 12.5f);
        put(all, c, R.layout.widget_small, data, car, 135, 125, 17.5f, 15);
        put(all, c, R.layout.widget_small, data, car, 150, 140, 18.5f, 15.5f);
        put(all, c, R.layout.widget_small, data, car, 165, 150, 19, 16);
        put(all, c, R.layout.widget_wide, data, car, 230, 105, 15.5f, 13.5f);
        put(all, c, R.layout.widget_wide, data, car, 230, 128, 17.5f, 15);
        put(all, c, R.layout.widget_wide, data, car, 300, 105, 16.5f, 14.5f);
        put(all, c, R.layout.widget_wide, data, car, 300, 128, 19, 16);
        put(all, c, R.layout.widget_wide, data, car, 330, 145, 20.5f, 17);
        put(all, c, R.layout.widget_tall, data, car, 200, 210, 22, 17);
        if (Build.VERSION.SDK_INT >= 31) return new RemoteViews(all);
        int w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        if (w == 0 || h == 0) return all.get(new SizeF(230, 105));
        RemoteViews best = all.get(new SizeF(100, 40));
        for (Map.Entry<SizeF, RemoteViews> e : all.entrySet()) if (e.getKey().getWidth() <= w && e.getKey().getHeight() <= h) best = e.getValue();
        return best;
    }

    private static void put(Map<SizeF, RemoteViews> all, Context c, int layout, JSONObject d, Bitmap car, int w, int h, float title, float facts) throws JSONException {
        all.put(new SizeF(w, h), fill(c, layout, d, car, w, h, title, facts));
    }

    /** I caratteri più grandi, fino a "max", con cui il testo sta nelle righe date senza tagli. */
    private static float fit(Context c, String text, float max, boolean bold, float width, int lines) {
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        TextPaint p = new TextPaint();
        p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        int room = (int) (width * m.density * 0.96f);
        float size = max;
        for (; size > max * 0.7f; size -= 0.5f) {
            p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size, m));
            float word = 0;
            for (String s : text.split(" ")) word = Math.max(word, p.measureText(s));
            if (word <= room && StaticLayout.Builder.obtain(text, 0, text.length(), p, room).build().getLineCount() <= lines) break;
        }
        return size;
    }

    private static RemoteViews fill(Context c, int layout, JSONObject d, Bitmap car, int w, int h, float title, float facts) throws JSONException {
        RemoteViews v = new RemoteViews(c.getPackageName(), layout);
        v.setTextViewText(R.id.w_title, d.getString("title"));
        // Dove c'è poco posto "16/50 L · 221 km", così i caratteri possono essere più grandi.
        boolean narrow = layout == R.layout.widget_small || layout == R.layout.widget_strip;
        String text = narrow ? d.optString("short", d.getString("facts")) : d.getString("facts");
        if (layout == R.layout.widget_strip && car == null && d.has("short")) text = text.replaceFirst(" · .*", "");
        v.setTextViewText(R.id.w_facts, text);
        // Lo spazio per i testi, come nei layout.
        boolean strip = layout == R.layout.widget_strip, wide = layout == R.layout.widget_wide;
        float room = strip ? car == null ? w - 22 : (w - 34) * 11 / 18f : wide ? car == null ? w - 32 : (w - 44) * 11 / 20f : layout == R.layout.widget_small ? w - 26 : w - 36;
        int lines = strip && h < 56 ? 1 : 2;
        v.setInt(R.id.w_title, "setMaxLines", lines);
        v.setTextViewTextSize(R.id.w_title, TypedValue.COMPLEX_UNIT_SP, fit(c, d.getString("title"), title, true, room, lines));
        v.setTextViewTextSize(R.id.w_facts, TypedValue.COMPLEX_UNIT_SP, fit(c, text, facts, false, room, 1));
        if (!strip && layout != R.layout.widget_small) {
            v.setTextViewTextSize(R.id.w_station, TypedValue.COMPLEX_UNIT_SP, facts - 1);
            v.setTextViewTextSize(R.id.w_price, TypedValue.COMPLEX_UNIT_SP, facts);
        }
        // Largo: la barra e il prezzo si fermano prima dell'auto.
        if (wide && w >= 300 && car != null) {
            int end = Math.round(room * 0.18f * c.getResources().getDisplayMetrics().density);
            v.setViewPadding(R.id.w_gauge, 0, 0, end, 0);
            v.setViewPadding(R.id.w_where, 0, 0, end, 0);
        }
        v.setTextViewText(R.id.w_station, d.optString("station"));
        v.setTextViewText(R.id.w_price, d.optString("price"));
        v.setViewVisibility(R.id.w_where, d.optString("station").isEmpty() ? View.GONE : View.VISIBLE);
        v.setViewVisibility(R.id.w_gauge, d.has("part") ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.w_car, car == null ? View.GONE : View.VISIBLE);
        if (car != null) v.setImageViewBitmap(R.id.w_car, car);
        double part = d.optDouble("part", 0);
        v.setInt(R.id.w_fill, "setImageLevel", (int) Math.max(300, Math.min(10000, part * 10000)));
        int opacity = opacity(c);
        int[] day = colors(c, false, opacity), night = colors(c, true, opacity);
        String level = d.optString("level");
        int gauge = "low".equals(level) ? LOW : "mid".equals(level) ? MID : OK;
        // Come in Voltly: opacità 0–100 → alfa 1–254 (One UI sfoca lo sfondo solo in questo intervallo); a 0% lo sfondo sparisce del tutto.
        int alpha = opacity <= 0 ? 0 : 1 + Math.round(opacity * 253 / 100f);
        if (Build.VERSION.SDK_INT >= 31) {
            v.setViewVisibility(R.id.w_card, View.GONE);
            v.setColorInt(android.R.id.background, "setBackgroundColor", day[CARD] & 0xFFFFFF | alpha << 24, night[CARD] & 0xFFFFFF | alpha << 24);
        } else {
            // Lo sfondo scritto nel layout serve solo a One UI (da Android 12): qui lo disegna w_card, con gli angoli tondi.
            v.setInt(android.R.id.background, "setBackgroundColor", 0);
            paint(c, v, R.id.w_card, "setColorFilter", day, night, CARD);
            v.setInt(R.id.w_card, "setImageAlpha", alpha);
        }
        paint(c, v, R.id.w_track, "setColorFilter", day, night, TRACK);
        v.setInt(R.id.w_track, "setImageAlpha", opacity <= 0 ? 90 : 56);
        paint(c, v, R.id.w_fill, "setColorFilter", day, night, gauge);
        paint(c, v, R.id.w_title, "setTextColor", day, night, TEXT);
        paint(c, v, R.id.w_facts, "setTextColor", day, night, MUTED);
        paint(c, v, R.id.w_station, "setTextColor", day, night, LABEL);
        paint(c, v, R.id.w_price, "setTextColor", day, night, TEXT);
        v.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(c, 1, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        return v;
    }

    /** Opacità dello sfondo, 0–100: la stessa per tutti i widget. */
    static int opacity(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("opacity", DEFAULT_OPACITY);
    }

    static void setOpacity(Context c, int percent) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("opacity", Math.max(0, Math.min(100, percent))).apply();
        draw(c, null);
    }

    // ---- Colori: come il widget di Voltly, un velo bianco o nero in ogni tema: con altre tinte, alla stessa opacità, stonerebbe
    // accanto agli altri widget. Con il tema dinamico cambiano solo i testi

    private static final int CARD = 0, TEXT = 1, MUTED = 2, LABEL = 3, TRACK = 4, OK = 5, LOW = 6, MID = 7;
    private static final int[] LIGHT = {0xFFFFFFFF, 0xFF0B0B0D, 0xFF4E4E57, 0xFF33333A, 0xFF0B0B0D, 0xFF179A58, 0xFFD93F2B, 0xFFEC8A00},
            DARK = {0xFF000000, 0xFFFAFAFF, 0xFFC2C2CB, 0xFFD2D2D9, 0xFFFFFFFF, 0xFF3DDC84, 0xFFFF6B57, 0xFFFFA733},
            // Senza sfondo i testi sono sempre bianchi, in ogni tema.
            CLEAR = {0xFF000000, 0xFFFFFFFF, 0xD9FFFFFF, 0xD9FFFFFF, 0xFFFFFFFF, 0xFF3DDC84, 0xFFFF6B57, 0xFFFFA733};

    /** Colori da usare quando Android è chiaro (night falso) o scuro: con un tema fisso sono gli stessi. */
    private static int[] colors(Context c, boolean night, int opacity) {
        if (opacity <= 0) return CLEAR;
        String t = Theme.get(c);
        if ("light".equals(t)) return LIGHT;
        if ("dark".equals(t)) return DARK;
        int[] base = (night || "amoled".equals(t) ? DARK : LIGHT).clone();
        if ("dynamic".equals(t)) {
            DynamicColors.Result r = Theme.dynamic(c, night);
            if (r != null) {
                base[TEXT] = r.text;
                base[MUTED] = base[LABEL] = r.label;
            }
        }
        return base;
    }

    /** Da Android 12 il widget cambia da solo tra chiaro e scuro; prima, al ridisegno successivo. */
    private static void paint(Context c, RemoteViews v, int id, String method, int[] day, int[] night, int which) {
        if (Build.VERSION.SDK_INT >= 31) v.setColorInt(id, method, day[which], night[which]);
        else v.setInt(id, method, (Theme.systemNight(c) ? night : day)[which]);
    }

    /** La foto rimpicciolita e senza i bordi trasparenti, così l'auto riempie lo spazio. */
    private static Bitmap photo(Context c) {
        String path = Car.shown(c).getPath();
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        if (o.outWidth <= 0) return null;
        o.inJustDecodeBounds = false;
        o.inSampleSize = 1;
        while (o.outWidth / (o.inSampleSize * 2) >= 600) o.inSampleSize *= 2;
        Bitmap b = BitmapFactory.decodeFile(path, o);
        if (b == null) return null;
        int w = b.getWidth(), h = b.getHeight(), x0 = w, y0 = h, x1 = -1, y1 = -1;
        int[] line = new int[w];
        for (int y = 0; y < h; y++) {
            b.getPixels(line, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) {
                if (line[x] >>> 24 < 24) continue;
                x0 = Math.min(x0, x);
                x1 = Math.max(x1, x);
                y0 = Math.min(y0, y);
                y1 = y;
            }
        }
        if (x1 < x0) return null;
        b = Bitmap.createBitmap(b, x0, y0, x1 - x0 + 1, y1 - y0 + 1);
        return b.getWidth() <= 640 ? b : Bitmap.createScaledBitmap(b, 640, Math.max(1, b.getHeight() * 640 / b.getWidth()), true);
    }

    static boolean canPin(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        return m != null && m.isRequestPinAppWidgetSupported();
    }

    /** Chiede ad Android di aggiungere il widget alla schermata Home. */
    static void pin(Context c) {
        if (canPin(c)) AppWidgetManager.getInstance(c).requestPinAppWidget(new ComponentName(c, Widget.class), null, null);
    }
}
