package it.valori.fuelly;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;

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

    /**
     * Colori Material You di Android 12+ (android.R.color.system_accent1/accent2/neutral1/neutral2_*), riletti a ogni richiesta:
     * se l'utente cambia sfondo o tema di sistema, alla riapertura dell'app sono quelli nuovi. Null prima di Android 12
     * o se i colori non ci sono.
     */
    static DynamicColors.Result dynamic(Context c, boolean night) {
        return DynamicColors.forDevice(Build.VERSION.SDK_INT, (group, tone) -> c.getResources().getColor(SYSTEM_COLORS[group][tone], c.getTheme()), night);
    }

    // Toni 0, 10, 50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000 di ogni gruppo (stesso ordine di DynamicColors).
    private static final int[][] SYSTEM_COLORS = {
            {android.R.color.system_accent1_0, android.R.color.system_accent1_10, android.R.color.system_accent1_50,
                    android.R.color.system_accent1_100, android.R.color.system_accent1_200, android.R.color.system_accent1_300,
                    android.R.color.system_accent1_400, android.R.color.system_accent1_500, android.R.color.system_accent1_600,
                    android.R.color.system_accent1_700, android.R.color.system_accent1_800, android.R.color.system_accent1_900,
                    android.R.color.system_accent1_1000},
            {android.R.color.system_accent2_0, android.R.color.system_accent2_10, android.R.color.system_accent2_50,
                    android.R.color.system_accent2_100, android.R.color.system_accent2_200, android.R.color.system_accent2_300,
                    android.R.color.system_accent2_400, android.R.color.system_accent2_500, android.R.color.system_accent2_600,
                    android.R.color.system_accent2_700, android.R.color.system_accent2_800, android.R.color.system_accent2_900,
                    android.R.color.system_accent2_1000},
            {android.R.color.system_neutral1_0, android.R.color.system_neutral1_10, android.R.color.system_neutral1_50,
                    android.R.color.system_neutral1_100, android.R.color.system_neutral1_200, android.R.color.system_neutral1_300,
                    android.R.color.system_neutral1_400, android.R.color.system_neutral1_500, android.R.color.system_neutral1_600,
                    android.R.color.system_neutral1_700, android.R.color.system_neutral1_800, android.R.color.system_neutral1_900,
                    android.R.color.system_neutral1_1000},
            {android.R.color.system_neutral2_0, android.R.color.system_neutral2_10, android.R.color.system_neutral2_50,
                    android.R.color.system_neutral2_100, android.R.color.system_neutral2_200, android.R.color.system_neutral2_300,
                    android.R.color.system_neutral2_400, android.R.color.system_neutral2_500, android.R.color.system_neutral2_600,
                    android.R.color.system_neutral2_700, android.R.color.system_neutral2_800, android.R.color.system_neutral2_900,
                    android.R.color.system_neutral2_1000},
    };
}
