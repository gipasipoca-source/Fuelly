package it.valori.fuelly;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;

/** Le scelte dell'utente, salvate solo sul telefono. */
final class Settings {
    private final SharedPreferences p;

    Settings(Context context) {
        p = context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    String fuel() {
        return p.getString("fuel", "benzina");
    }

    /** "any" (il più basso tra self e servito), "self" o "served". */
    String mode() {
        return p.getString("mode", "any");
    }

    /** Cosa mostra la scheda dell'auto: "favorites" (senza preferiti, il più economico vicino) o "near". */
    String carShow() {
        return p.getString("carShow", "favorites");
    }

    /** I due sfondi automatici seguono anche il meteo. */
    boolean sceneNeedsWeather() {
        return scene().startsWith("auto");
    }

    /** Sfondo dietro l'auto (assets/scenes.js); "none" di partenza. */
    String scene() {
        return p.getString("scene", "none");
    }

    /** Colore della carrozzeria, sei cifre esadecimali; vuoto è quello della foto. */
    String paint() {
        return p.getString("paint", "");
    }

    /** Pacchetto dell'app di navigazione; vuoto: si chiede ogni volta. */
    String nav() {
        return p.getString("nav", "");
    }

    /** Avviso se resta aperto qualcosa. */
    boolean openNotify() {
        return p.getBoolean("openNotify", true);
    }

    /** Due colpetti di clacson quando l'auto arriva: spento finché non lo si accende. */
    /** Lo sfondo scelto per la Home anche dietro l'auto in 3D. */
    boolean scene3d() {
        return p.getBoolean("scene3d", true);
    }

    boolean horn() {
        return p.getBoolean("horn", false);
    }

    /** Volume del clacson, 10–100: solo suo, oltre a quello delle notifiche. */
    int hornVolume() {
        return p.getInt("hornVolume", 80);
    }

    /** L'auto parla quando la si tocca, se è stata caricata una voce. */
    boolean talk() {
        return p.getBoolean("talk", true);
    }

    /** Voce e clacson anche in "Non disturbare": spento finché non lo si accende. */
    boolean dnd() {
        return p.getBoolean("dnd", false);
    }

    /** Volume della voce, 10–100. */
    int talkVolume() {
        return p.getInt("talkVolume", 100);
    }

    /** Targa scritta a mano, solo da mostrare: resta sul telefono. */
    String plate() {
        return p.getString("plate", "");
    }

    /** Maiuscola e con spazi singoli; null se non può essere una targa. Quelle italiane si separano: due lettere, tre cifre, due lettere. */
    static String plate(String v) {
        String s = v.trim().toUpperCase(java.util.Locale.ROOT).replaceAll("\\s+", " ");
        if (!s.matches("[A-Z0-9 -]{0,12}")) return null;
        String x = s.replaceAll("[ -]", "");
        return x.matches("[A-Z]{2}[0-9]{3}[A-Z]{2}") ? x.substring(0, 2) + " " + x.substring(2, 5) + " " + x.substring(5) : s;
    }

    int radius() {
        return p.getInt("radius", 20);
    }

    /** Litri di un pieno. CarData non li comunica: 50 è quello che mostra My BMW per questa auto, si cambia in Dettagli. */
    int tank() {
        return p.getInt("tank", 50);
    }

    /** "gps", "town" o vuoto se la zona non è ancora stata scelta. */
    String placeKind() {
        return p.getString("place", "");
    }

    String placeName() {
        return p.getString("placeName", "");
    }

    double lat() {
        return Double.longBitsToDouble(p.getLong("lat", Double.doubleToLongBits(Double.NaN)));
    }

    double lon() {
        return Double.longBitsToDouble(p.getLong("lon", Double.doubleToLongBits(Double.NaN)));
    }

    void place(String kind, String name, double lat, double lon) {
        p.edit().putString("place", kind).putString("placeName", name).putLong("lat", Double.doubleToLongBits(lat))
                .putLong("lon", Double.doubleToLongBits(lon)).apply();
    }

    /** Falso se la chiave o il valore non sono validi: la pagina non può scrivere altro. */
    boolean set(String key, String value) {
        if (key == null || value == null) return false;
        SharedPreferences.Editor e = p.edit();
        try {
            switch (key) {
                case "fuel":
                    if (!Arrays.asList(Prices.FUELS).contains(value)) return false;
                    e.putString(key, value);
                    break;
                case "mode":
                    if (!Arrays.asList("any", "self", "served").contains(value)) return false;
                    e.putString(key, value);
                    break;
                case "carShow":
                    if (!Arrays.asList("near", "favorites").contains(value)) return false;
                    e.putString(key, value);
                    break;
                case "scene":
                    if (!Arrays.asList("none", "auto", "autocity", "blue", "msport", "sunset", "city", "mountain", "garage").contains(value)) return false;
                    e.putString(key, value);
                    break;
                case "paint":
                    if (!value.isEmpty() && !value.matches("[0-9a-f]{6}")) return false;
                    e.putString(key, value);
                    break;
                case "plate":
                    if (plate(value) == null) return false;
                    e.putString(key, plate(value));
                    break;
                case "nav":
                    if (!value.matches("[A-Za-z0-9_.]{0,150}")) return false;
                    e.putString(key, value);
                    break;
                case "openNotify":
                case "horn":
                case "talk":
                case "dnd":
                case "scene3d":
                    e.putBoolean(key, "1".equals(value));
                    break;
                case "radius":
                    e.putInt(key, Math.max(1, Math.min(50, Integer.parseInt(value))));
                    break;
                case "hornVolume":
                case "talkVolume":
                    e.putInt(key, Math.max(10, Math.min(100, Integer.parseInt(value))));
                    break;
                case "tank":
                    e.putInt(key, Math.max(5, Math.min(120, Integer.parseInt(value))));
                    break;
                default:
                    return false;
            }
        } catch (NumberFormatException x) {
            return false;
        }
        e.apply();
        return true;
    }

    Set<Integer> favorites() {
        Set<Integer> out = new LinkedHashSet<>();
        for (String s : p.getString("favorites", "").split(",")) if (!s.isEmpty()) out.add(Integer.parseInt(s));
        return out;
    }

    /** Aggiunge o toglie un preferito; vero se ora c'è. */
    synchronized boolean toggleFavorite(int id) {
        Set<Integer> f = favorites();
        boolean on = f.add(id);
        if (!on) f.remove(id);
        StringBuilder b = new StringBuilder();
        for (int i : f) b.append(b.length() > 0 ? "," : "").append(i);
        p.edit().putString("favorites", b.toString()).apply();
        return on;
    }

    /** L'ordine dei preferiti scelto a mano; null se si vedono dal più economico. */
    Set<Integer> favoriteOrder() {
        return p.getBoolean("favoritesByHand", false) ? favorites() : null;
    }

    /** ids: i preferiti trascinati, nel nuovo ordine ("3,1,2"); vuoto per tornare all'ordine di prezzo. */
    synchronized boolean orderFavorites(String ids) {
        if (ids == null || !ids.matches("[0-9,]{0,2000}")) return false;
        if (ids.isEmpty()) {
            p.edit().remove("favoritesByHand").apply();
            return true;
        }
        try {
            p.edit().putString("favorites", reorder(favorites(), ids)).putBoolean("favoritesByHand", true).apply();
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** Mette "ids" nel nuovo ordine nei posti che già occupavano; gli altri preferiti (magari senza prezzo) non si spostano né si perdono. */
    static String reorder(Set<Integer> now, String ids) {
        Set<Integer> moved = new LinkedHashSet<>();
        for (String s : ids.split(",")) if (!s.isEmpty() && now.contains(Integer.parseInt(s))) moved.add(Integer.parseInt(s));
        Iterator<Integer> next = moved.iterator();
        StringBuilder b = new StringBuilder();
        for (int i : now) b.append(b.length() > 0 ? "," : "").append(moved.contains(i) ? next.next() : i);
        return b.toString();
    }
}
