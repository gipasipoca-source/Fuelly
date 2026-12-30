package it.valori.fuelly;

/** Ritocchi alla foto dell'auto, fatti sul telefono. Le posizioni sono misurate sulla foto 5:3 di BMW (1125 x 675). Senza Android: si prova con i test. */
final class Photo {
    static final int W = 1125, H = 675;

    private Photo() {
    }

    /** Copre la targa con il paraurti che ha ai lati. Falso (e foto intatta) se la targa non è dove ci si aspetta. */
    static boolean plate(int[] px, int w, int h) {
        double k = w / (double) W;
        if (w < 200 || Math.abs(h - H * k) > 2) return false;
        // La fascia blu a sinistra della targa.
        int p = px[at(430, k) * w + at(926.5, k)], blue = (p & 255) - (p >> 16 & 255);
        if (p >>> 24 < 200 || blue < 60) return false;
        // Ogni riga della toppa sfuma tra il paraurti a sinistra e quello a destra, lungo la stessa inclinazione.
        double x0 = 917.5, x1 = 984.5;
        for (int x = at(x0, k); x <= at(x1, k); x++) {
            double u = Math.max(0, Math.min(1, (x / k - x0) / (x1 - x0))), top = 413 - 6 * u;
            for (int y = at(top, k); y <= at(top + 31.5, k); y++) {
                double v = y / k - top;
                int a = mix(px, w, k, x0 - 1.5, 413 + v), b = mix(px, w, k, x1 + 1.5, 407 + v * 0.94), out = 0xFF;
                for (int s = 16; s >= 0; s -= 8) out = out << 8 | (int) Math.round((a >> s & 255) * (1 - u) + (b >> s & 255) * u);
                px[y * w + x] = out;
            }
        }
        return true;
    }

    private static int at(double v, double k) {
        return (int) Math.round(v * k);
    }

    /** Colore tra due righe vicine, per non fare scalini. */
    private static int mix(int[] px, int w, double k, double x, double y) {
        int c = at(x, k), r = (int) Math.floor(y * k), a = px[r * w + c], b = px[(r + 1) * w + c], out = 0xFF;
        double f = y * k - r;
        for (int s = 16; s >= 0; s -= 8) out = out << 8 | (int) Math.round((a >> s & 255) * (1 - f) + (b >> s & 255) * f);
        return out;
    }
}
