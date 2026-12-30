package it.valori.fuelly;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Il tempo che fa, solo per lo sfondo "Automatico" e solo con l'app aperta: da Open-Meteo, senza chiave, al massimo una volta all'ora.
 * Parte soltanto la posizione arrotondata a un decimo di grado (circa 10 km). Senza rete lo sfondo segue solo l'ora.
 */
final class Weather {
    private static final long HOUR = 3600_000L, VALID = 3 * HOUR, RETRY = 5 * 60_000L;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();

    private Weather() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("weather", Context.MODE_PRIVATE);
    }

    /** "clear", "cloudy", "fog", "rain", "storm", "snow"; vuoto se non si sa. */
    static String now(Context c) {
        SharedPreferences p = prefs(c);
        long age = System.currentTimeMillis() - p.getLong("at", 0);
        return age >= 0 && age < VALID ? p.getString("kind", "") : "";
    }

    /** lat e lon: l'auto parcheggiata se si conosce, altrimenti il telefono. */
    static void refresh(Context context, double lat, double lon, Runnable changed) {
        if (Double.isNaN(lat) || Double.isNaN(lon) || !"auto".equals(new Settings(context).scene())) return;
        Context c = context.getApplicationContext();
        String place = String.format(Locale.ROOT, "latitude=%.1f&longitude=%.1f", lat, lon);
        WORK.execute(() -> {
            SharedPreferences p = prefs(c);
            long now = System.currentTimeMillis(), age = now - p.getLong("at", 0), tried = now - p.getLong("tried", 0);
            boolean same = place.equals(p.getString("place", ""));
            if (same && age >= 0 && age < HOUR || tried >= 0 && tried < RETRY && same) return;
            p.edit().putLong("tried", now).putString("place", place).apply();
            if (!same) p.edit().remove("at").apply();
            try {
                HttpURLConnection h = (HttpURLConnection) new URL("https://api.open-meteo.com/v1/forecast?" + place + "&current=weather_code").openConnection();
                h.setConnectTimeout(10_000);
                h.setReadTimeout(15_000);
                h.setUseCaches(false);
                h.setRequestProperty("User-Agent", "Fuelly");
                try {
                    if (h.getResponseCode() != 200) return;
                    String kind = kind(new JSONObject(read(h.getInputStream())).getJSONObject("current").getInt("weather_code"));
                    p.edit().putString("kind", kind).putLong("at", now).apply();
                    changed.run();
                } finally {
                    h.disconnect();
                }
            } catch (IOException | JSONException | RuntimeException e) {
                // senza meteo lo sfondo segue l'ora
            }
        });
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        for (int n; (n = in.read(b)) > 0; ) {
            out.write(b, 0, n);
            if (out.size() > 65_536) throw new IOException("troppo lungo");
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    /** Codici WMO della documentazione di Open-Meteo. */
    static String kind(int code) {
        if (code < 0) return "";
        if (code <= 2) return "clear";
        if (code == 3) return "cloudy";
        if (code == 45 || code == 48) return "fog";
        if (code >= 71 && code <= 77 || code == 85 || code == 86) return "snow";
        if (code >= 95) return "storm";
        return code >= 51 ? "rain" : "cloudy";
    }
}
