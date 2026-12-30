package it.valori.fuelly;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Diario dell'auto: rifornimenti, consumo reale, costo al km e scadenze, ricavati dalle letture di BMW CarData.
 * Stato in un JSON che il chiamante salva sul telefono. Senza Android: si prova con i test.
 *
 * points: una lettura al giorno [millisecondi, km, litri]. fills: {id, t, litres, price, station, est}; "est" = stimato, non ancora corretto da chi guida.
 */
final class Diary {
    /** Sotto questi litri un aumento è l'oscillazione del galleggiante (salite, curve), non un rifornimento. */
    static final double MIN_FILL = 4;
    /** Finché il consumo reale non si sa ancora. */
    private static final double USUAL = 7;
    private static final int POINTS = 200, FILLS = 400;
    /** Con meno strada l'errore dei litri, arrotondati, conta troppo. */
    private static final double MIN_KM = 150;

    final JSONObject s;

    Diary(JSONObject state) {
        s = state;
    }

    private JSONArray list(String key) throws JSONException {
        JSONArray a = s.optJSONArray(key);
        if (a == null) s.put(key, a = new JSONArray());
        return a;
    }

    private static LocalDate day(long t) {
        return Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate();
    }

    // ---- Letture

    /** Una lettura nuova dell'auto. Se i litri sono saliti registra un rifornimento stimato e lo restituisce, altrimenti null. */
    JSONObject reading(long t, double odo, double litres) throws JSONException {
        if (!(odo > 0) || !(litres >= 0)) return null;
        JSONArray points = list("points"), last = s.optJSONArray("last");
        if (last != null && (t <= last.getLong(0) || odo < last.getDouble(1))) return null; // stessa lettura, o dati tornati indietro
        JSONObject fill = null;
        if (last != null && litres - last.getDouble(2) >= MIN_FILL) {
            double used = consumption(t), burnt = (odo - last.getDouble(1)) * (Double.isNaN(used) ? USUAL : used) / 100;
            fill = new JSONObject().put("id", next()).put("t", t).put("litres", Math.round((litres - last.getDouble(2) + burnt) * 10) / 10.0).put("est", true);
            add(fill);
        }
        JSONArray p = new JSONArray().put(t).put(odo).put(litres);
        s.put("last", p);
        int n = points.length();
        // Il primo punto resta quello di partenza; poi basta l'ultimo di ogni giorno.
        if (n > 1 && day(points.getJSONArray(n - 1).getLong(0)).equals(day(t))) points.put(n - 1, p);
        else points.put(p);
        while (points.length() > POINTS) points.remove(0);
        return fill;
    }

    /** Auto scollegata: i rifornimenti restano, le letture no (potrebbe essere un'altra auto). */
    void forgetCar() {
        s.remove("points");
        s.remove("last");
        s.remove("cbs");
    }

    private int next() throws JSONException {
        int id = s.optInt("next", 1);
        s.put("next", id + 1);
        return id;
    }

    // ---- Rifornimenti

    /** In ordine di data, dal più recente. */
    private void add(JSONObject f) throws JSONException {
        JSONArray a = list("fills"), out = new JSONArray();
        boolean in = false;
        for (int i = 0; i < a.length(); i++) {
            if (!in && a.getJSONObject(i).getLong("t") <= f.getLong("t")) {
                out.put(f);
                in = true;
            }
            out.put(a.getJSONObject(i));
        }
        if (!in) out.put(f);
        while (out.length() > FILLS) out.remove(out.length() - 1);
        s.put("fills", out);
    }

    boolean delete(int id) throws JSONException {
        JSONArray a = list("fills");
        for (int i = 0; i < a.length(); i++) {
            if (a.getJSONObject(i).getInt("id") != id) continue;
            a.remove(i);
            return true;
        }
        return false;
    }

    /** Corregge (o aggiunge, con id 0) un rifornimento. Falso se i dati non sono validi. price 0: prezzo non indicato. */
    boolean edit(int id, String date, double litres, double price, String station) throws JSONException {
        LocalDate d;
        try {
            d = LocalDate.parse(date);
        } catch (RuntimeException e) {
            return false;
        }
        if (!(litres > 0 && litres <= 150) || !(price == 0 || price > 0.2 && price < 10) || d.isAfter(LocalDate.now().plusDays(1)) || d.getYear() < 2000) return false;
        JSONObject f = null;
        JSONArray a = list("fills");
        for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).getInt("id") == id) f = a.getJSONObject(i);
        if (id != 0 && f == null) return false;
        if (f == null) f = new JSONObject().put("id", next());
        // Se il giorno non cambia resta l'ora della lettura: serve a sapere quali litri sono già nel conto.
        if (!f.has("t") || !day(f.getLong("t")).equals(d)) f.put("t", d.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
        f.put("litres", litres).put("station", station == null ? "" : station.trim().substring(0, Math.min(60, station.trim().length())));
        if (price > 0) f.put("price", price);
        else f.remove("price");
        f.remove("est");
        delete(id);
        add(f);
        return true;
    }

    /** Il rifornimento stimato ancora senza prezzo più recente, o null. */
    JSONObject unpriced() throws JSONException {
        JSONArray a = list("fills");
        for (int i = 0; i < a.length() && i < 5; i++) if (a.getJSONObject(i).optBoolean("est") && !a.getJSONObject(i).has("price")) return a.getJSONObject(i);
        return null;
    }

    // ---- Conti

    /** Litri per 100 km negli ultimi 60 giorni circa: rifornimenti meno quello che è rimasto in più nel serbatoio. NaN con meno di 150 km. */
    double consumption(long now) throws JSONException {
        double[] w = window(now);
        return w == null ? Double.NaN : w[0] / w[1] * 100;
    }

    /** {litri consumati, km, da quando}; null se non basta. */
    private double[] window(long now) throws JSONException {
        JSONArray p = list("points"), last = s.optJSONArray("last");
        if (last == null || p.length() == 0) return null;
        JSONArray from = null;
        // Il punto più vecchio entro 60 giorni; se da lì la strada è poca si va più indietro.
        for (int i = p.length() - 1; i >= 0; i--) {
            from = p.getJSONArray(i);
            if (now - from.getLong(0) >= 60 * 86_400_000L && last.getDouble(1) - from.getDouble(1) >= MIN_KM) break;
        }
        double km = last.getDouble(1) - from.getDouble(1), litres = from.getDouble(2) - last.getDouble(2);
        if (km < MIN_KM) return null;
        JSONArray f = list("fills");
        for (int i = 0; i < f.length(); i++) {
            long t = f.getJSONObject(i).getLong("t");
            if (t > from.getLong(0) && t <= last.getLong(0)) litres += f.getJSONObject(i).getDouble("litres");
        }
        double used = litres / km * 100;
        return used < 2 || used > 30 ? null : new double[]{litres, km, from.getLong(0)}; // fuori da qui manca o c'è di troppo un rifornimento
    }

    /** Tutto quello che serve alla pagina; price è il prezzo da usare se nessun rifornimento ne ha uno (può essere NaN). */
    JSONObject state(long now, double price) throws JSONException {
        JSONArray f = list("fills");
        JSONObject o = new JSONObject().put("fills", f);
        YearMonth month = YearMonth.from(day(now));
        double[] sum = new double[2], litres = new double[2];
        double euro = 0, priced = 0;
        for (int i = 0; i < f.length(); i++) {
            JSONObject x = f.getJSONObject(i);
            double p = x.optDouble("price", Double.NaN), l = x.getDouble("litres");
            YearMonth m = YearMonth.from(day(x.getLong("t")));
            for (int k = 0; k < 2; k++) {
                if (!m.equals(month.minusMonths(k))) continue;
                litres[k] += l;
                if (!Double.isNaN(p)) sum[k] += l * p;
            }
            if (!Double.isNaN(p) && now - x.getLong("t") < 90 * 86_400_000L) {
                euro += l * p;
                priced += l;
            }
        }
        o.put("month", sum[0]).put("monthLitres", litres[0]).put("before", sum[1]).put("beforeLitres", litres[1]);
        double[] w = window(now);
        if (w != null) {
            double used = w[0] / w[1] * 100, p = priced > 0 ? euro / priced : price;
            o.put("used", used).put("km", w[1]).put("since", day((long) w[2]).toString());
            if (!Double.isNaN(p)) o.put("perKm", used / 100 * p);
        } else {
            JSONArray pts = list("points"), last = s.optJSONArray("last");
            o.put("kmSoFar", last == null || pts.length() == 0 ? 0 : last.getDouble(1) - pts.getJSONArray(0).getDouble(1));
        }
        return o.put("need", MIN_KM);
    }

    // ---- Scadenze

    private static final Pattern MONTH = Pattern.compile("(\\d{4})-(\\d\\d)(?:-(\\d\\d))?.*"), DOTS = Pattern.compile("(\\d\\d)\\.(\\d\\d)\\.(\\d{4}).*"), SLASH = Pattern.compile("(\\d\\d)/(\\d\\d)/(\\d{4}).*");

    /** Date come le scrive BMW: "2027-10", "2027-10-05T…", "30.09.2018 23:00 UTC" o "09/30/2018 23:00 UTC". Se c'è solo il mese vale l'ultimo giorno. Null se non è una data. */
    static LocalDate date(String v) {
        if (v == null) return null;
        try {
            Matcher m = MONTH.matcher(v.trim());
            if (m.matches()) {
                YearMonth ym = YearMonth.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
                return m.group(3) == null ? ym.atEndOfMonth() : ym.atDay(Integer.parseInt(m.group(3)));
            }
            m = DOTS.matcher(v.trim());
            if (m.matches()) return LocalDate.of(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
            m = SLASH.matcher(v.trim());
            if (m.matches()) return LocalDate.of(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
        } catch (RuntimeException e) {
            // non è una data
        }
        return null;
    }

    /** "oil", "brakes_front", "brakes_rear", "brake_fluid", "check", "inspection" o vuoto se non si riconosce. */
    static String kind(String type) {
        String u = type.toUpperCase(Locale.ROOT).replace(' ', '_');
        if (u.contains("OIL")) return "oil";
        if (u.contains("FLUID")) return "brake_fluid";
        if (u.contains("BRAKE")) return u.contains("REAR") ? "brakes_rear" : u.contains("FRONT") ? "brakes_front" : "";
        if (u.contains("LEGAL") || u.contains("STATUTORY") || u.contains("TUV") || u.contains("EMISSION") || u.contains("INSPECTION")) return "inspection";
        return u.contains("VEHICLE_CHECK") ? "check" : "";
    }

    /**
     * Le scadenze dai dati extra di BMW ({chiave: {v, u, t}}) e dalla revisione scritta a mano ("AAAA-MM", può essere vuota).
     * Ogni voce: kind o title, date e/o km, level 0 (lontana), 1 (vicina), 2 (scaduta).
     */
    static JSONArray services(JSONObject extra, String manual, LocalDate today) throws JSONException {
        JSONArray out = new JSONArray();
        List<JSONObject> all = new ArrayList<>();
        JSONObject cbs = extra.optJSONObject(CarData.CBS);
        if (cbs != null) {
            JSONArray a = null;
            try {
                a = new JSONArray(cbs.optString("v"));
            } catch (JSONException e) {
                // formato diverso dal previsto: restano le altre due voci
            }
            for (int i = 0; a != null && i < a.length() && i < 20; i++) {
                JSONObject x = a.optJSONObject(i);
                if (x == null) continue;
                String type = x.optString("type", x.optString("messageType")), title = x.optString("title", x.optString("text")), k = kind(type.isEmpty() ? title : type + " " + title);
                if (k.isEmpty() && title.isEmpty()) continue;
                all.add(item(k, title, date(x.optString("date")), number(x.optString("unitOfLengthRemaining")), x.optString("status"), today));
            }
        }
        double km = Double.NaN;
        JSONObject next = extra.optJSONObject(CarData.SERVICE);
        if (next != null) km = number(next.optString("v")) * (next.optString("u").toLowerCase(Locale.ROOT).startsWith("mi") ? 1.609344 : 1);
        if (!Double.isNaN(km)) all.add(0, item("service", "", null, km, "", today));
        boolean known = false;
        for (JSONObject x : all) known |= "inspection".equals(x.optString("kind")) && x.has("date");
        if (!known) {
            JSONObject legal = extra.optJSONObject(CarData.LEGAL);
            LocalDate d = legal == null ? null : date(legal.optString("v"));
            boolean own = d == null;
            if (own) d = date(manual);
            if (d != null) all.add(item("inspection", "", d, Double.NaN, "", today).put("manual", own));
        }
        for (JSONObject x : all) out.put(x);
        return out;
    }

    private static double number(String v) {
        try {
            return Double.parseDouble(v.trim());
        } catch (NumberFormatException e) {
            return Double.NaN; // BMW scrive "-" se non c'è
        }
    }

    private static JSONObject item(String kind, String title, LocalDate d, double km, String status, LocalDate today) throws JSONException {
        JSONObject o = new JSONObject().put("kind", kind).put("title", title);
        int level = 0;
        if (d != null) {
            long days = d.toEpochDay() - today.toEpochDay();
            o.put("date", d.toString()).put("days", days);
            level = days < 0 ? 2 : days <= 30 ? 1 : 0;
        }
        if (!Double.isNaN(km)) {
            o.put("km", km);
            level = Math.max(level, km <= 0 ? 2 : km <= 1500 ? 1 : 0);
        }
        String st = status.toUpperCase(Locale.ROOT);
        if (st.contains("OVERDUE")) level = 2;
        else if (st.contains("PENDING") || st.contains("DUE") || st.contains("SOON")) level = Math.max(level, 1);
        return o.put("level", level);
    }

    /** L'ora di una lettura in millisecondi, o def se BMW non la manda. */
    static long time(String iso, long def) {
        try {
            return Instant.parse(iso).toEpochMilli();
        } catch (RuntimeException e) {
            try {
                return java.time.LocalDateTime.parse(iso.replace(' ', 'T').replaceAll("(Z|[+]00:?00)$", "")).toInstant(ZoneOffset.UTC).toEpochMilli();
            } catch (RuntimeException x) {
                return def;
            }
        }
    }
}
