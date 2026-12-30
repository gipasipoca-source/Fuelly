package it.valori.fuelly;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Le indicazioni stradali con l'app scelta in Dettagli; se non c'è più, o non si è scelto, chiede Android. */
final class Navigator {
    private static final String MAPS = "com.google.android.apps.maps", WAZE = "com.waze";

    private Navigator() {
    }

    /** Le app che sanno aprire un punto sulla mappa: [{"p": pacchetto, "n": nome}], prima Google Maps e Waze, poi in ordine alfabetico. */
    static JSONArray apps(Context c) throws JSONException {
        PackageManager m = c.getPackageManager();
        Map<String, JSONObject> found = new TreeMap<>();
        for (ResolveInfo r : m.queryIntentActivities(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=0,0")), 0)) {
            String p = r.activityInfo.packageName, n = r.activityInfo.applicationInfo.loadLabel(m).toString();
            found.put((MAPS.equals(p) ? "0" : WAZE.equals(p) ? "1" : "2") + n.toLowerCase(Locale.ROOT) + p, new JSONObject().put("p", p).put("n", n));
        }
        return new JSONArray(found.values());
    }

    /** lat e lon possono mancare (NaN): allora si cerca "text", l'indirizzo; altrimenti "text" è il nome del punto. */
    static void go(Context c, double lat, double lon, String text) {
        boolean point = !Double.isNaN(lat) && !Double.isNaN(lon);
        String at = point ? String.format(Locale.ROOT, "%.6f,%.6f", lat, lon) : "", app = new Settings(c).nav();
        Intent geo = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(point ? at + "(" + text + ")" : text)));
        if (!app.isEmpty()) {
            Uri direct = MAPS.equals(app) ? Uri.parse("google.navigation:q=" + (point ? at : Uri.encode(text)))
                    : WAZE.equals(app) ? Uri.parse("https://waze.com/ul?" + (point ? "ll=" + Uri.encode(at) : "q=" + Uri.encode(text)) + "&navigate=yes") : null;
            if (direct != null && start(c, new Intent(Intent.ACTION_VIEW, direct).setPackage(app))) return;
            if (start(c, new Intent(geo).setPackage(app))) return;
        }
        start(c, Intent.createChooser(geo, null));
    }

    private static boolean start(Context c, Intent i) {
        try {
            c.startActivity(i);
            return true;
        } catch (RuntimeException e) {
            return false; // app tolta o disattivata
        }
    }
}
