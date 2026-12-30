package it.valori.fuelly;

import android.content.Context;
import android.content.res.Configuration;

import java.util.Arrays;
import java.util.List;

/** Tema scelto: "auto" (segue Android), "light", "dark", "amoled" (nero puro) o "dynamic" (colori dello sfondo, da Android 12). */
final class Theme {
    static final int BG_LIGHT = 0xFFF2F2F4, BG_DARK = 0xFF000000;
    private static final List<String> ALL = Arrays.asList("auto", "light", "dark", "amoled", "dynamic");
    private static final String PREFS = "settings", KEY = "theme";

    private Theme() {
    }

    static boolean valid(String theme) {
        return ALL.contains(theme);
    }

    static String get(Context context) {
        String t = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "auto");
        return valid(t) ? t : "auto";
    }

    static void set(Context context, String theme) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, theme).apply();
    }

    /** Vero se Android è in modalità scura. */
    static boolean systemNight(Context context) {
        return (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Vero se ora va usato il tema scuro. */
    static boolean night(Context context) {
        String t = get(context);
        return "dark".equals(t) || "amoled".equals(t) || !"light".equals(t) && systemNight(context);
    }
}
