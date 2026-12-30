package it.valori.fuelly;

import android.content.Context;
import android.content.res.Resources;

/** Lingua dell'app: "auto" (italiano se il telefono è in italiano, altrimenti inglese), "it" o "en". I testi sono in assets/i18n.js. */
final class Lang {
    private static final String PREFS = "settings", KEY = "lang";

    private Lang() {
    }

    static String pref(Context context) {
        String l = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "auto");
        return "it".equals(l) || "en".equals(l) ? l : "auto";
    }

    static boolean set(Context context, String choice) {
        if (!"auto".equals(choice) && !"it".equals(choice) && !"en".equals(choice)) return false;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, choice).apply();
        return true;
    }

    static String get(Context context) {
        String p = pref(context);
        if (!"auto".equals(p)) return p;
        return "it".equals(Resources.getSystem().getConfiguration().getLocales().get(0).getLanguage()) ? "it" : "en";
    }
}
