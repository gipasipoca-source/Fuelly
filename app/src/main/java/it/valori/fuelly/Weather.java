package it.valori.fuelly;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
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
 * Il tempo che fa, solo per lo sfondo "Automatico" e solo con l'app aperta: da Open-Meteo, senza chiave, al massimo ogni 20 minuti.
 * È una stima: prima di far piovere si guarda cosa ha osservato la stazione aeroportuale più vicina (METAR, da aviationweather.gov).
 * Parte soltanto la posizione arrotondata a un decimo di grado (circa 10 km). Senza rete lo sfondo segue solo l'ora.
 */
final class Weather {
    private static final long FRESH = 20 * 60_000L, VALID = 3600_000L, RETRY = 5 * 60_000L;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();

    private Weather() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("meteo2", Context.MODE_PRIVATE);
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
            if (same && age >= 0 && age < FRESH || tried >= 0 && tried < RETRY && same) return;
            p.edit().putLong("tried", now).putString("place", place).apply();
            if (!same) p.edit().remove("at").apply();
            try {
                JSONObject model = new JSONObject(get("https://api.open-meteo.com/v1/forecast?" + place + "&current=weather_code,precipitation,visibility")).getJSONObject("current");
                JSONObject seen = null;
                String state = "none";
                try {
                    double la = Math.round(lat * 10) / 10.0, lo = Math.round(lon * 10) / 10.0;
                    String list = get(String.format(Locale.ROOT, "https://aviationweather.gov/api/data/metar?bbox=%.1f,%.1f,%.1f,%.1f&format=json", la - 0.6, lo - 0.8, la + 0.6, lo + 0.8));
                    seen = list.trim().isEmpty() ? null : nearest(new JSONArray(list), lat, lon, now);
                    if (seen != null) state = "ok";
                } catch (IOException | JSONException e) {
                    state = "error"; // resta la stima
                }
                String kind = decide(model, seen);
                JSONObject info = new JSONObject().put("kind", kind).put("code", model.getInt("weather_code")).put("mm", mmPerHour(model)).put("at", now).put("station", state);
                if (seen != null) info.put("name", seen.getString("name")).put("km", seen.getDouble("km")).put("seen", seen.getLong("at")).put("wet", !seen.getString("kind").isEmpty());
                p.edit().putString("kind", kind).putLong("at", now).putString("info", info.toString()).apply();
                changed.run();
            } catch (IOException | JSONException | RuntimeException e) {
                // senza meteo lo sfondo segue l'ora
            }
        });
    }

    /** Da dove viene il meteo mostrato, per la riga in Dettagli; null se non c'è. */
    static JSONObject info(Context c) throws JSONException {
        String i = prefs(c).getString("info", "");
        return now(c).isEmpty() || i.isEmpty() ? null : new JSONObject(i);
    }

    /** Il testo della risposta; vuoto con 204, cioè nessuna stazione. */
    private static String get(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(10_000);
        h.setReadTimeout(15_000);
        h.setUseCaches(false);
        h.setRequestProperty("User-Agent", "Fuelly");
        try {
            int code = h.getResponseCode();
            if (code == 204) return "";
            if (code != 200) throw new IOException("HTTP " + code);
            return read(h.getInputStream());
        } finally {
            h.disconnect();
        }
    }

    /** La stazione più vicina, entro 60 km e 90 minuti, che sa dire se piove: {name, km, at, kind}; kind vuoto se non cade niente. */
    static JSONObject nearest(JSONArray list, double lat, double lon, long now) throws JSONException {
        JSONObject best = null;
        for (int i = 0; i < list.length(); i++) {
            JSONObject m = list.optJSONObject(i);
            if (m == null || !m.has("lat") || !m.has("lon")) continue;
            long at = m.optLong("obsTime") * 1000, age = now - at;
            double km = Prices.km(lat, lon, m.getDouble("lat"), m.getDouble("lon"));
            // Le stazioni automatiche senza sensore scrivono "//" al posto del tempo: non vuol dire che è asciutto.
            boolean blind = (m.optInt("qcField") & 0x80) != 0 || (" " + m.optString("rawOb") + " ").contains(" // ");
            if (age < -10 * 60_000L || age > 90 * 60_000L || km > 60 || blind || best != null && best.getDouble("km") <= km) continue;
            String name = m.optString("name").split(",")[0].trim();
            best = new JSONObject().put("name", name.isEmpty() ? m.optString("icaoId") : name).put("km", km).put("at", at).put("kind", falling(m.isNull("wxString") ? "" : m.optString("wxString")));
        }
        return best;
    }

    /** Cosa cade secondo un METAR ("-RA BR", "TSRA", "SHSN"): "rain", "storm", "snow" o vuoto. "VC" è nei dintorni, non qui. */
    static String falling(String wx) {
        String kind = "";
        for (String w : wx.trim().toUpperCase(Locale.ROOT).split("\\s+")) {
            if (w.startsWith("VC") || w.startsWith("RE") || !w.matches(".*(DZ|RA|SN|SG|PL|GR|GS|UP).*")) continue;
            if (w.contains("TS")) return "storm";
            if (w.contains("SN") || w.contains("SG")) kind = "snow";
            else if (kind.isEmpty()) kind = "rain";
        }
        return kind;
    }

    /** La stima decide nuvole e nebbia. Per pioggia, temporali e neve serve la conferma della stazione, se c'è; se è vicinissima basta lei. */
    static String decide(JSONObject model, JSONObject seen) throws JSONException {
        String k = kind(model);
        boolean wet = "rain".equals(k) || "storm".equals(k) || "snow".equals(k);
        if (seen == null) return k;
        String s = seen.getString("kind");
        if (wet && s.isEmpty()) return dry(model);
        if (!s.isEmpty() && (wet || seen.getDouble("km") <= 15)) return s;
        return k;
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        for (int n; (n = in.read(b)) > 0; ) {
            out.write(b, 0, n);
            if (out.size() > 262_144) throw new IOException("troppo lungo");
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    /**
     * Il codice da solo può dire "pioggia" con 0 mm caduti (succede con la nebbia fitta): conta quanta acqua cade.
     * Senza acqua resta la nebbia, se si vede a meno di un chilometro, o il cielo coperto. Stesse soglie di Skyly.
     */
    static String kind(JSONObject now) throws JSONException {
        String k = kind(now.getInt("weather_code"));
        if (!"rain".equals(k) && !"storm".equals(k) && !"snow".equals(k)) return k;
        return mmPerHour(now) >= ("snow".equals(k) ? 0.05 : 0.15) ? k : dry(now);
    }

    private static double mmPerHour(JSONObject now) {
        return now.optDouble("precipitation", 0) * 3600 / Math.max(60, now.optDouble("interval", 3600));
    }

    private static String dry(JSONObject now) {
        return now.optDouble("visibility", 1e5) < 1000 ? "fog" : "cloudy";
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
