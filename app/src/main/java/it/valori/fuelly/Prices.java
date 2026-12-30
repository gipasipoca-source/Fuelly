package it.valori.fuelly;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * I due file aperti del MIMIT (anagrafica degli impianti e prezzi alle 8) letti in memoria.
 * Prima riga "Estrazione del AAAA-MM-GG", seconda riga le intestazioni, poi i dati separati da "|" (";" fino a febbraio 2026).
 * Classe senza Android: si prova con i test sul computer.
 */
final class Prices {
    /** Un prezzo più vecchio di così (rispetto alla data dei dati) non entra in classifiche e medie: si vede solo nella scheda. */
    static final int MAX_AGE_DAYS = 30;

    static final String[] FUELS = {"benzina", "gasolio", "hvo", "gpl", "metano"};

    static final class Price {
        final String name, when;
        /** Uno di FUELS, oppure null per i carburanti speciali (Blue Diesel, Hi-Q…): si vedono solo nella scheda. */
        final String fuel;
        final double euro;
        final boolean self;
        /** Vero se può entrare in classifiche e medie: recente e con un valore possibile. */
        final boolean good;

        Price(String name, double euro, boolean self, String when, boolean good) {
            this.name = name;
            this.euro = euro;
            this.self = self;
            this.when = when;
            this.fuel = fuelOf(name);
            this.good = good && fuel != null && plausible(fuel, euro);
        }
    }

    static final class Station {
        int id;
        String brand, name, address, town, prov, text;
        /** Il comune come lo confronta la ricerca, preparato una volta sola. */
        String plainTown;
        boolean highway;
        /** NaN se il gestore non le ha indicate o sono fuori dall'Italia. */
        double lat, lon;
        final List<Price> prices = new ArrayList<>(4);

        /** Prezzo migliore per il carburante; mode: "any", "self" o "served". Null se non c'è. */
        Price best(String fuel, String mode) {
            Price b = null;
            for (Price p : prices) {
                if (!p.good || !p.fuel.equals(fuel)) continue;
                if ("self".equals(mode) && !p.self || "served".equals(mode) && p.self) continue;
                if (b == null || p.euro < b.euro) b = p;
            }
            return b;
        }
    }

    final Map<Integer, Station> stations = new HashMap<>();
    /** Data dei prezzi, AAAA-MM-GG; vuota se il file non la dice. */
    String date = "";
    int count;

    static Prices parse(byte[] registry, byte[] prices) {
        Prices db = new Prices();
        db.readStations(decode(registry));
        db.readPrices(decode(prices));
        return db;
    }

    /** Un file troncato o una pagina di errore non devono prendere il posto dei dati buoni. */
    boolean valid() {
        return stations.size() >= 5000 && count >= 10000 && !date.isEmpty();
    }

    /** UTF-8, oppure Windows-1252 se i byte non sono UTF-8 valido. */
    static String decode(byte[] b) {
        try {
            String s = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString();
            return s.startsWith("\uFEFF") ? s.substring(1) : s;
        } catch (CharacterCodingException e) {
            return new String(b, Charset.forName("windows-1252"));
        }
    }

    private interface Row {
        void read(String[] f);
    }

    private void rows(String s, boolean dated, Row row) {
        char sep = 0;
        int i = 0, n = s.length();
        while (i < n) {
            int e = s.indexOf('\n', i);
            if (e < 0) e = n;
            String line = s.substring(i, e > i && s.charAt(e - 1) == '\r' ? e - 1 : e);
            i = e + 1;
            if (sep == 0) {
                if (line.toLowerCase(Locale.ROOT).startsWith("estrazione del ")) {
                    if (dated) date = isoDate(line.substring(15).trim());
                } else if (line.toLowerCase(Locale.ROOT).startsWith("idimpianto")) {
                    sep = line.indexOf('|') >= 0 ? '|' : ';';
                }
                continue;
            }
            if (!line.isEmpty()) row.read(split(line, sep));
        }
    }

    private static String isoDate(String s) {
        try {
            return LocalDate.parse(s).toString();
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static String[] split(String line, char sep) {
        List<String> f = new ArrayList<>(10);
        int a = 0;
        for (int b; (b = line.indexOf(sep, a)) >= 0; a = b + 1) f.add(clean(line.substring(a, b)));
        f.add(clean(line.substring(a)));
        return f.toArray(new String[0]);
    }

    private static String clean(String s) {
        s = s.trim();
        if (s.length() > 1 && s.charAt(0) == '"' && s.charAt(s.length() - 1) == '"') s = s.substring(1, s.length() - 1).trim();
        return s;
    }

    // idImpianto|Gestore|Bandiera|Tipo Impianto|Nome Impianto|Indirizzo|Comune|Provincia|Latitudine|Longitudine
    private void readStations(String s) {
        Map<String, String> towns = new HashMap<>();
        rows(s, false, f -> {
            int n = f.length;
            if (n < 10) return;
            Station t = new Station();
            try {
                t.id = Integer.parseInt(f[0]);
            } catch (NumberFormatException e) {
                return;
            }
            t.brand = f[2];
            t.highway = f[3].toLowerCase(Locale.ROOT).startsWith("autostrad");
            t.name = f[4];
            // Un separatore di troppo sta quasi sempre nel nome o nell'indirizzo: gli ultimi quattro campi si contano dalla fine.
            t.address = f[n - 5];
            t.town = f[n - 4];
            t.prov = f[n - 3].toUpperCase(Locale.ROOT);
            t.lat = number(f[n - 2]);
            t.lon = number(f[n - 1]);
            if (!(t.lat > 35 && t.lat < 47.5 && t.lon > 6 && t.lon < 19)) t.lat = t.lon = Double.NaN;
            t.text = plain(t.brand + " " + t.name + " " + t.address + " " + t.town + " " + t.prov);
            t.plainTown = towns.computeIfAbsent(t.town, Prices::plain);
            stations.put(t.id, t);
        });
    }

    // idImpianto|descCarburante|prezzo|isSelf|dtComu
    private void readPrices(String s) {
        final long[] today = {Long.MIN_VALUE};
        rows(s, true, f -> {
            if (f.length < 5) return;
            Station t;
            try {
                t = stations.get(Integer.parseInt(f[0]));
            } catch (NumberFormatException e) {
                return;
            }
            double euro = number(f[2]);
            if (t == null || !(euro > 0)) return;
            if (today[0] == Long.MIN_VALUE) today[0] = date.isEmpty() ? Long.MAX_VALUE : LocalDate.parse(date).toEpochDay();
            long day = day(f[4]);
            boolean fresh = day != Long.MIN_VALUE && (today[0] == Long.MAX_VALUE || today[0] - day <= MAX_AGE_DAYS);
            t.prices.add(new Price(f[1], euro, "1".equals(f[3]), f[4], fresh));
            count++;
        });
    }

    /** "24/12/2026 19:30:14" in giorni dal 1970. */
    private static long day(String s) {
        try {
            return LocalDate.of(Integer.parseInt(s.substring(6, 10)), Integer.parseInt(s.substring(3, 5)), Integer.parseInt(s.substring(0, 2))).toEpochDay();
        } catch (RuntimeException e) {
            return Long.MIN_VALUE;
        }
    }

    private static double number(String s) {
        try {
            return Double.parseDouble(s.replace(',', '.'));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    static String fuelOf(String name) {
        String n = name.toLowerCase(Locale.ROOT).trim();
        if (n.contains("hvo")) return "hvo";
        switch (n) {
            case "benzina":
            case "gasolio":
            case "gpl":
            case "metano":
                return n;
            case "l-gnc":
                return "metano"; // metano per auto ricavato da quello liquido
            default:
                return null;
        }
    }

    /** I gestori a volte sbagliano a scrivere (1,000 o 9,999): fuori da questi limiti il prezzo non è credibile. */
    static boolean plausible(String fuel, double e) {
        switch (fuel) {
            case "gpl":
                return e > 0.4 && e < 1.8;
            case "metano":
                return e > 0.6 && e < 4;
            default:
                return e > 1.2 && e < 3.5;
        }
    }

    /** Minuscolo e senza accenti, per le ricerche. */
    static String plain(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Distanza in linea d'aria in km. */
    static double km(double lat1, double lon1, double lat2, double lon2) {
        double a = Math.toRadians(lat2 - lat1) / 2, b = Math.toRadians(lon2 - lon1) / 2;
        double h = Math.sin(a) * Math.sin(a) + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(b) * Math.sin(b);
        return 2 * 6371 * Math.asin(Math.min(1, Math.sqrt(h)));
    }
}
