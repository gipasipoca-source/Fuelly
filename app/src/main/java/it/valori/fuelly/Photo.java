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

    // ---- Colore della carrozzeria

    /** Quello che non è vernice (x, y sulla foto di riferimento). I bordi passano dentro le guarnizioni nere, dove il colore non si vede. */
    private static final double[][] NOT_PAINT = {
            // finestrini laterali
            {272, 266, 275, 259, 290, 245, 302, 236, 335, 228, 372, 222.5, 410, 221, 450, 222, 480, 225, 500, 231, 520, 242, 540, 257, 560, 274, 585, 303, 570, 306, 553, 308, 520, 306, 450, 301.5, 420, 298, 340, 289, 318, 286, 300, 281, 276, 271},
            // parabrezza e vetro del passeggero
            {516, 225, 560, 222.5, 600, 221.5, 640, 223.5, 655, 227.5, 678, 233.5, 700, 245, 740, 269, 781, 296, 735, 295, 610, 295, 596, 290, 588, 283, 575, 270, 545, 247},
            // faro
            {724, 352.5, 734, 346, 744, 341, 755, 339.5, 785, 340, 800, 342, 820, 348, 840, 354, 878, 363, 874, 374, 866, 382, 850, 383, 800, 382, 785, 379.5, 770, 374, 755, 367, 740, 360},
            // griglia a doppio rene, con la cornice
            {897, 361, 910, 360, 930, 361, 945, 362, 950, 368, 951.5, 380, 950, 400, 946, 408, 935, 411, 900, 411.5, 894, 406, 889.5, 396, 890, 385, 893, 370},
            {956, 365, 962, 361, 975, 357, 984, 358, 988, 366, 991, 380, 990, 395, 985, 402, 975, 406, 960, 408, 954, 405, 953, 390, 954, 372},
            // paraurti nero e profilo sotto
            {874, 441, 884, 443, 890, 446, 920, 445.5, 985, 439, 987, 434, 997, 427, 994, 455, 985, 478, 960, 487, 915, 498, 910, 504, 874, 504, 877, 499, 874, 470},
            // stemmi sul cofano e sul montante
            {932, 345, 937, 344.5, 944, 350, 945, 354, 940, 354, 934, 349}, {257, 262, 260, 259.5, 263, 260, 262, 267, 259, 270, 256.5, 268}};
    /** Il guscio dello specchio, dipinto, davanti ai finestrini. */
    private static final double[] MIRROR = {486, 287.5, 489, 277, 497, 270, 510, 267.5, 523, 267, 532, 268.5, 540, 277, 544, 293, 520, 291, 500, 289};
    /** Il montante dietro il parabrezza: dipinto solo dov'è chiaro, il resto è riflesso sul vetro. */
    private static final double[] PILLAR = {640, 222, 660, 226, 683, 236, 700, 245, 760, 294, 735, 295, 700, 262, 670, 240};
    /** Ruote: centro e raggi, fin dentro la gomma. */
    private static final double[][] TYRES = {{252, 436, 40, 58}, {672.5, 464.7, 55, 67}};

    /** Quanta vernice c'è in ogni punto, 0–1; null se la foto non è quella attesa o l'auto non è chiara. */
    static float[] mask(int[] px, int w, int h) {
        double k = w / (double) W;
        if (w < 200 || Math.abs(h - H * k) > 2) return null;
        float[] m = new float[px.length];
        java.util.Arrays.fill(m, 1);
        for (double[] p : NOT_PAINT) area(m, w, h, k, p, 0);
        area(m, w, h, k, MIRROR, 1);
        float[] pillar = new float[px.length];
        area(pillar, w, h, k, PILLAR, 1);
        for (double[] t : TYRES) for (int y = at(t[1] - t[3], k); y <= at(t[1] + t[3], k); y++) for (int x = at(t[0] - t[2], k); x <= at(t[0] + t[2], k); x++) {
            double a = (x / k - t[0]) / t[2], b = (y / k - t[1]) / t[3];
            if (a * a + b * b < 1) m[y * w + x] = 0;
        }
        long bright = 0, all = 0;
        for (int i = 0; i < px.length; i++) {
            int c = px[i], r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255, top = Math.max(r, Math.max(g, b)), low = Math.min(r, Math.min(g, b));
            if (c >>> 24 == 0) {
                m[i] = 0;
                continue;
            }
            m[i] = Math.max(m[i], pillar[i] * smooth(150, 215, top));
            // Fanalino e stemmi hanno un colore loro. Sotto la porta c'è un profilo di plastica grigio scuro.
            double x = i % w / k, y = i / w / k;
            m[i] *= (x > 325 && x < 605 && y > 455 ? smooth(60, 110, top) : smooth(5, 30, top)) * (1 - smooth(0.08f, 0.22f, (top - low) / (float) Math.max(1, top)));
            if (m[i] > 0.9f && c >>> 24 > 250) {
                all++;
                if (top > 180) bright++;
            }
        }
        return all > px.length / 20 && bright > all * 0.7 ? m : null;
    }

    /** Vernicia: ombre e pieghe vengono dalla foto bianca; sui colori scuri si allarga il contrasto e si tengono i riflessi. */
    static boolean paint(int[] px, int w, int h, int rgb) {
        float[] m = mask(px, w, h);
        if (m == null) return false;
        float cr = (rgb >> 16 & 255) / 255f, cg = (rgb >> 8 & 255) / 255f, cb = (rgb & 255) / 255f, light = 0.3f * cr + 0.59f * cg + 0.11f * cb, dark = 1 - light;
        for (int i = 0; i < px.length; i++) {
            if (m[i] <= 0) continue;
            int c = px[i], r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
            float v = (0.3f * r + 0.59f * g + 0.11f * b) / 236f, shade = (float) Math.pow(Math.min(1.08f, v), 1 + 1.6f * dark), shine = smooth(0.84f, 1.07f, v);
            shine = shine * shine * (0.06f + 0.3f * dark * dark);
            px[i] = c & 0xFF000000 | blend(r, cr, shade, shine, m[i]) << 16 | blend(g, cg, shade, shine, m[i]) << 8 | blend(b, cb, shade, shine, m[i]);
        }
        return true;
    }

    private static int blend(int old, float color, float shade, float shine, float m) {
        float v = Math.min(1, color * shade * (1 - shine) + shine);
        return Math.round(old * (1 - m) + 255 * v * m);
    }

    private static float smooth(float a, float b, float v) {
        float t = Math.max(0, Math.min(1, (v - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    /** Porta a "to" i punti dentro il poligono, con i bordi sfumati (16 prove per punto). */
    private static void area(float[] m, int w, int h, double k, double[] p, float to) {
        double x0 = 1e9, y0 = 1e9, x1 = 0, y1 = 0;
        for (int i = 0; i < p.length; i += 2) {
            x0 = Math.min(x0, p[i]);
            x1 = Math.max(x1, p[i]);
            y0 = Math.min(y0, p[i + 1]);
            y1 = Math.max(y1, p[i + 1]);
        }
        for (int y = (int) (y0 * k); y <= Math.min(h - 1, y1 * k); y++) for (int x = (int) (x0 * k); x <= Math.min(w - 1, x1 * k); x++) {
            int in = 0;
            for (int n = 0; n < 16; n++) if (inside(p, (x + (n % 4 + 0.5) / 4) / k, (y + (n / 4 + 0.5) / 4) / k)) in++;
            if (in > 0) m[y * w + x] += (to - m[y * w + x]) * in / 16f;
        }
    }

    private static boolean inside(double[] p, double x, double y) {
        boolean in = false;
        for (int i = 0, j = p.length - 2; i < p.length; j = i, i += 2)
            if (p[i + 1] > y != p[j + 1] > y && x < (p[j] - p[i]) * (y - p[i + 1]) / (p[j + 1] - p[i + 1]) + p[i]) in = !in;
        return in;
    }
}
