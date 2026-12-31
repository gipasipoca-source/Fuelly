package it.valori.fuelly;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Le domande della pagina ai dati (vicini, ricerca, scheda, medie), con risposte in JSON. Senza Android: si prova con i test. */
final class Engine {
    /** Le marche con meno impianti di così non entrano nella classifica delle medie. */
    private static final int MIN_BRAND = 30;

    private Engine() {
    }

    private static final class Hit {
        final Prices.Station s;
        final Prices.Price p;
        final double km;

        Hit(Prices.Station s, Prices.Price p, double km) {
            this.s = s;
            this.p = p;
            this.km = km;
        }

        JSONObject json() throws JSONException {
            JSONObject o = brief(s);
            if (p != null) o.put("price", p.euro).put("self", p.self).put("when", p.when);
            if (!Double.isNaN(km)) o.put("km", km);
            return o;
        }
    }

    private static JSONObject brief(Prices.Station s) throws JSONException {
        return new JSONObject().put("id", s.id).put("brand", s.brand).put("name", s.name).put("address", s.address)
                .put("town", s.town).put("prov", s.prov).put("highway", s.highway);
    }

    private static double distance(Prices.Station s, double lat, double lon) {
        return Double.isNaN(lat) || Double.isNaN(s.lat) ? Double.NaN : Prices.km(lat, lon, s.lat, s.lon);
    }

    private static final Comparator<Hit> BY_PRICE = (a, b) -> {
        int c = Double.compare(a.p.euro, b.p.euro);
        return c != 0 ? c : Double.compare(a.km, b.km);
    };
    private static final Comparator<Hit> BY_KM = (a, b) -> {
        int c = Double.compare(a.km, b.km);
        return c != 0 ? c : Double.compare(a.p.euro, b.p.euro);
    };

    /** Distributori entro "radius" km con quel carburante. sort: "price" o "km". */
    static JSONObject near(Prices db, String fuel, String mode, double lat, double lon, double radius, String sort, int limit) throws JSONException {
        List<Hit> hits = new ArrayList<>();
        double sum = 0;
        for (Prices.Station s : db.stations.values()) {
            // Prima un confronto veloce sulla latitudine (1° ≈ 111 km), poi la distanza vera.
            if (Double.isNaN(s.lat) || Math.abs(s.lat - lat) * 110 > radius) continue;
            double km = Prices.km(lat, lon, s.lat, s.lon);
            if (km > radius) continue;
            Prices.Price p = s.best(fuel, mode);
            if (p == null) continue;
            hits.add(new Hit(s, p, km));
            sum += p.euro;
        }
        JSONObject o = new JSONObject().put("count", hits.size());
        JSONArray list = new JSONArray();
        if (!hits.isEmpty()) {
            hits.sort(BY_PRICE);
            o.put("best", hits.get(0).json()).put("min", hits.get(0).p.euro).put("max", hits.get(hits.size() - 1).p.euro)
                    .put("avg", sum / hits.size());
            Hit nearest = hits.get(0);
            for (Hit h : hits) if (h.km < nearest.km) nearest = h;
            o.put("nearest", nearest.json());
            if ("km".equals(sort)) hits.sort(BY_KM);
            for (Hit h : hits.subList(0, Math.min(limit, hits.size()))) list.put(h.json());
        }
        return o.put("list", list);
    }

    /** I più economici dentro il riquadro della mappa, con le coordinate; i preferiti ci sono sempre. */
    static JSONArray box(Prices db, String fuel, String mode, double south, double west, double north, double east, Collection<Integer> favorites, int limit) throws JSONException {
        List<Hit> hits = new ArrayList<>();
        for (Prices.Station s : db.stations.values()) {
            if (!(s.lat >= south && s.lat <= north && s.lon >= west && s.lon <= east)) continue;
            Prices.Price p = s.best(fuel, mode);
            if (p != null) hits.add(new Hit(s, p, Double.NaN));
        }
        hits.sort((a, b) -> Double.compare(a.p.euro, b.p.euro));
        JSONArray list = new JSONArray();
        for (int i = 0; i < hits.size(); i++) {
            Hit h = hits.get(i);
            if (i >= limit && !favorites.contains(h.s.id)) continue;
            list.put(new JSONObject().put("id", h.s.id).put("lat", h.s.lat).put("lon", h.s.lon).put("price", h.p.euro));
        }
        return list;
    }

    private static final class Town {
        String name, prov;
        int n;
        final List<Double> lat = new ArrayList<>(), lon = new ArrayList<>();
    }

    private static double median(List<Double> v) {
        double[] a = new double[v.size()];
        for (int i = 0; i < a.length; i++) a[i] = v.get(i);
        Arrays.sort(a);
        return a[a.length / 2];
    }

    /** Comuni e distributori che corrispondono al testo; tutte le parole devono comparire. */
    static JSONObject search(Prices db, String query, String fuel, String mode, double lat, double lon) throws JSONException {
        JSONArray towns = new JSONArray(), stations = new JSONArray();
        JSONObject o = new JSONObject().put("towns", towns).put("stations", stations);
        String q = Prices.plain(query);
        if (q.length() < 2) return o;
        String[] words = q.split(" ");
        Map<String, Town> found = new TreeMap<>();
        List<Hit> hits = new ArrayList<>();
        for (Prices.Station s : db.stations.values()) {
            boolean all = true;
            for (String w : words) all &= s.text.contains(w);
            if (all) hits.add(new Hit(s, s.best(fuel, mode), distance(s, lat, lon)));
            if (Double.isNaN(s.lat)) continue;
            String town = s.plainTown;
            if (!town.startsWith(q) && !town.contains(" " + q)) continue;
            Town t = found.computeIfAbsent((town.equals(q) ? "0" : town.startsWith(q) ? "1" : "2") + town + "|" + s.prov, k -> new Town());
            t.name = s.town;
            t.prov = s.prov;
            t.n++;
            t.lat.add(s.lat);
            t.lon.add(s.lon);
        }
        for (Town t : found.values()) {
            if (towns.length() == 8) break;
            // La mediana regge anche se qualche gestore ha indicato coordinate sbagliate.
            towns.put(new JSONObject().put("name", t.name).put("prov", t.prov).put("n", t.n).put("lat", median(t.lat)).put("lon", median(t.lon)));
        }
        hits.sort((a, b) -> {
            if ((a.p == null) != (b.p == null)) return a.p == null ? 1 : -1;
            return a.p == null ? Double.compare(a.km, b.km) : BY_PRICE.compare(a, b);
        });
        for (Hit h : hits.subList(0, Math.min(40, hits.size()))) stations.put(h.json());
        return o.put("found", hits.size());
    }

    /**
     * Dove fare il pieno, con il costo di "fill" litri: i preferiti con un prezzo, dal più economico (al massimo 20),
     * oppure, se non ce ne sono o "favorites" è null, il più economico della zona.
     */
    static JSONArray fillAt(Prices db, Collection<Integer> favorites, String fuel, String mode, double lat, double lon, double radius, double fill) throws JSONException {
        JSONArray out = new JSONArray();
        if (favorites != null) {
            JSONArray all = pick(db, favorites, fuel, mode, lat, lon);
            for (int i = 0; i < all.length() && out.length() < 20; i++) if (all.getJSONObject(i).has("price")) out.put(all.getJSONObject(i));
        }
        if (out.length() == 0 && !Double.isNaN(lat)) {
            JSONObject best = near(db, fuel, mode, lat, lon, radius, "price", 1).optJSONObject("best");
            if (best != null) out.put(best);
        }
        for (int i = 0; i < out.length(); i++) out.getJSONObject(i).put("cost", out.getJSONObject(i).getDouble("price") * fill);
        return out;
    }

    /** I distributori indicati (preferiti), dal più economico; quelli senza prezzo in fondo. */
    static JSONArray pick(Prices db, Collection<Integer> ids, String fuel, String mode, double lat, double lon) throws JSONException {
        List<Hit> hits = new ArrayList<>();
        for (int id : ids) {
            Prices.Station s = db.stations.get(id);
            if (s != null) hits.add(new Hit(s, s.best(fuel, mode), distance(s, lat, lon)));
        }
        hits.sort((a, b) -> {
            if (a.p == null || b.p == null) return a.p == b.p ? a.s.name.compareTo(b.s.name) : a.p == null ? 1 : -1;
            return BY_PRICE.compare(a, b);
        });
        JSONArray list = new JSONArray();
        for (Hit h : hits) list.put(h.json());
        return list;
    }

    /** Gli stessi distributori nell'ordine scelto a mano; con "order" null restano come sono. */
    static JSONArray ordered(JSONArray list, Collection<Integer> order) throws JSONException {
        if (order == null) return list;
        List<Integer> at = new ArrayList<>(order);
        List<JSONObject> all = new ArrayList<>();
        for (int i = 0; i < list.length(); i++) all.add(list.getJSONObject(i));
        all.sort(java.util.Comparator.comparingInt(o -> at.contains(o.optInt("id")) ? at.indexOf(o.optInt("id")) : at.size()));
        return new JSONArray(all);
    }

    /** Scheda di un distributore con tutti i suoi prezzi, anche vecchi o speciali. Null se non c'è più. */
    static JSONObject station(Prices db, int id, double lat, double lon) throws JSONException {
        Prices.Station s = db.stations.get(id);
        if (s == null) return null;
        JSONObject o = brief(s);
        double km = distance(s, lat, lon);
        if (!Double.isNaN(km)) o.put("km", km);
        JSONArray list = new JSONArray();
        for (Prices.Price p : s.prices) {
            list.put(new JSONObject().put("fuel", p.name).put("price", p.euro).put("self", p.self).put("when", p.when)
                    .put("metano", "metano".equals(p.fuel)).put("doubt", p.fuel != null && !p.good));
        }
        return o.put("prices", list);
    }

    private static final class Mean {
        double sum;
        int n;

        void add(double v) {
            sum += v;
            n++;
        }
    }

    private static JSONObject mean(Mean m) throws JSONException {
        JSONObject o = new JSONObject().put("n", m.n);
        return m.n == 0 ? o : o.put("avg", m.sum / m.n);
    }

    private static JSONArray ranking(Map<String, Mean> means, int min) throws JSONException {
        List<Map.Entry<String, Mean>> list = new ArrayList<>();
        for (Map.Entry<String, Mean> e : means.entrySet()) if (e.getValue().n >= min) list.add(e);
        list.sort((a, b) -> Double.compare(a.getValue().sum / a.getValue().n, b.getValue().sum / b.getValue().n));
        JSONArray out = new JSONArray();
        for (Map.Entry<String, Mean> e : list) out.put(mean(e.getValue()).put("name", e.getKey()));
        return out;
    }

    /** Medie semplici (ogni distributore conta uno): self, servito, autostrade; per regione e per marca secondo "mode". */
    static JSONObject averages(Prices db, String fuel, String mode) throws JSONException {
        Mean self = new Mean(), served = new Mean(), road = new Mean(), highway = new Mean();
        Map<String, Mean> regions = new TreeMap<>(), brands = new TreeMap<>();
        for (Prices.Station s : db.stations.values()) {
            Prices.Price a = s.best(fuel, "self"), b = s.best(fuel, "served"), p = s.best(fuel, mode);
            if (a != null) self.add(a.euro);
            if (b != null) served.add(b.euro);
            if (p == null) continue;
            (s.highway ? highway : road).add(p.euro);
            String r = Regions.of(s.prov);
            if (r != null) regions.computeIfAbsent(r, k -> new Mean()).add(p.euro);
            if (!s.brand.isEmpty()) brands.computeIfAbsent(s.brand, k -> new Mean()).add(p.euro);
        }
        return new JSONObject().put("self", mean(self)).put("served", mean(served)).put("road", mean(road)).put("highway", mean(highway))
                .put("regions", ranking(regions, 1)).put("brands", ranking(brands, MIN_BRAND));
    }
}
