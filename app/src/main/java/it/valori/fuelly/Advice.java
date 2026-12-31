package it.valori.fuelly;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;

/**
 * Quando fare il pieno, da carburante rimasto, km al giorno e prezzi. Regole semplici e spiegabili, non una previsione:
 * prima viene non restare a secco, poi il prezzo. Senza Android: si prova con i test.
 */
final class Advice {
    /** Con questi km o meno il pieno non può aspettare; se l'auto non manda l'autonomia vale questa parte di serbatoio. */
    private static final double URGENT_KM = 100, URGENT_PART = 0.12;
    /** Colore della barra: rosso e arancione fino a queste parti di serbatoio (10 e 15 litri su 50), sopra verde. */
    private static final double RED = 0.2, ORANGE = 0.3;
    /** Variazione della media d'Italia in 7 giorni che conta come "sale" o "scende", in euro. */
    private static final double TREND = 0.008;

    private Advice() {
    }

    /**
     * code: "now" (adesso), "soon" (nei prossimi giorni), "good" (buon momento per il prezzo), "wait" (puoi aspettare), "full" (serbatoio quasi pieno).
     * level, il colore della barra: "low" (rosso, sempre quando il consiglio è "now"), "mid" (arancione), "ok" (verde).
     * why: "low", "days", "rising", "falling", "cheap", "steady", "nohistory", "full".
     */
    static JSONObject of(double litres, double range, double tank, double kmPerDay, JSONArray italy) throws JSONException {
        double part = Math.min(1, litres / tank), days = range > 0 && kmPerDay > 1 ? range / kmPerDay : Double.NaN;
        double trend = trend(italy), low = lowest(italy);
        double last = italy.length() == 0 ? Double.NaN : italy.getJSONObject(italy.length() - 1).getDouble("v");
        String code, why;
        if (range > 0 ? range <= URGENT_KM : part <= URGENT_PART) {
            code = "now";
            why = "low";
        } else if (part >= 0.75) {
            code = "full";
            why = "full";
        } else if (days < 4) {
            code = "soon";
            why = "days";
        } else if (Double.isNaN(trend)) {
            code = part <= 0.3 ? "soon" : "wait";
            why = part <= 0.3 ? "low" : "nohistory";
        } else if (trend > TREND) {
            code = part <= 0.6 ? "good" : "wait";
            why = "rising";
        } else if (trend < -TREND) {
            // Aspettare ha senso solo se c'è ancora un po' di strada.
            code = part <= 0.2 ? "soon" : "wait";
            why = part <= 0.2 ? "low" : "falling";
        } else if (part <= 0.5 && italy.length() >= 14 && last - low < 0.005) {
            code = "good";
            why = "cheap";
        } else {
            code = part <= 0.3 ? "soon" : "wait";
            why = part <= 0.3 ? "low" : "steady";
        }
        JSONObject o = new JSONObject().put("code", code).put("why", why).put("part", part)
                .put("level", "now".equals(code) || part <= RED ? "low" : part <= ORANGE ? "mid" : "ok").put("fill", Math.max(0, tank - litres));
        if (!Double.isNaN(days)) o.put("days", days);
        if (!Double.isNaN(trend)) o.put("trend", trend);
        return o;
    }

    /** Differenza tra l'ultimo giorno e circa 7 giorni prima; NaN se lo storico è troppo corto o vecchio. */
    static double trend(JSONArray h) throws JSONException {
        if (h.length() < 2) return Double.NaN;
        JSONObject last = h.getJSONObject(h.length() - 1);
        long end = LocalDate.parse(last.getString("d")).toEpochDay();
        for (int i = h.length() - 2; i >= 0; i--) {
            long gap = end - LocalDate.parse(h.getJSONObject(i).getString("d")).toEpochDay();
            // Il primo giorno ad almeno una settimana, oppure il più lontano se copre almeno 5 giorni.
            if (gap >= 7 || i == 0) return gap < 5 || gap > 14 ? Double.NaN : last.getDouble("v") - h.getJSONObject(i).getDouble("v");
        }
        return Double.NaN;
    }

    /** Il minimo degli ultimi 30 punti. */
    private static double lowest(JSONArray h) throws JSONException {
        double min = Double.POSITIVE_INFINITY;
        for (int i = Math.max(0, h.length() - 30); i < h.length(); i++) min = Math.min(min, h.getJSONObject(i).getDouble("v"));
        return min;
    }
}
