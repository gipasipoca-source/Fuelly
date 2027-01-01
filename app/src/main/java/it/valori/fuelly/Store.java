package it.valori.fuelly;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * I prezzi sul telefono: li carica dalla memoria e li aggiorna dal sito del MIMIT. Un solo lavoro alla volta (un solo thread), condiviso tra
 * la pagina e il controllo in secondo piano. I dati vecchi restano finché quelli nuovi non sono scaricati per intero e controllati.
 */
final class Store {
    private static final String BASE = "https://www.mimit.gov.it/images/exportCSV/";
    private static final String REGISTRY = "anagrafica_impianti_attivi.csv", PRICES = "prezzo_alle_8.csv";
    private static final int MAX_BYTES = 40 << 20;
    /** All'apertura dell'app si ricontrolla se è passato almeno questo tempo. */
    static final long STALE = 3 * 3600_000L;
    /** Il ministero pubblica ogni giorno i prezzi del giorno prima, a un'ora che non dichiara: finché mancano si ricontrolla più spesso. */
    static final long LATE = 45 * 60_000L;

    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    static volatile Prices db;
    /** Vero mentre si legge la memoria o si scarica. */
    static volatile boolean busy;
    /** Motivo dell'ultimo errore ("network", "server", "data", "space"); vuoto se tutto bene. */
    static volatile String error = "";
    private static volatile Runnable listener;

    private Store() {
    }

    static void listen(Runnable r) {
        listener = r;
    }

    private static void changed() {
        Runnable r = listener;
        if (r != null) r.run();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("data", Context.MODE_PRIVATE);
    }

    /** Ultimo controllo riuscito, anche se non c'era niente di nuovo; 0 se mai. */
    static long checked(Context c) {
        return prefs(c).getLong("checked", 0);
    }

    /** Carica i dati salvati e, se è ora (o se force), controlla se ce ne sono di nuovi. done riceve l'esito; può essere null. */
    static void refresh(Context context, boolean force, java.util.function.Consumer<Boolean> done) {
        Context c = context.getApplicationContext();
        WORK.execute(() -> {
            boolean ok = true;
            busy = true;
            changed();
            try {
                if (db == null) load(c);
                if (db != null) changed();
                long age = System.currentTimeMillis() - checked(c);
                if (force || db == null || age > (late(db.date, java.time.LocalDate.now(java.time.ZoneId.of("Europe/Rome"))) ? LATE : STALE) || age < 0) {
                    download(c);
                    prefs(c).edit().putLong("checked", System.currentTimeMillis()).apply();
                }
                error = "";
            } catch (Failure e) {
                ok = false;
                error = e.getMessage();
            } catch (IOException e) {
                ok = false;
                error = "network";
            } catch (RuntimeException | OutOfMemoryError e) {
                ok = false;
                error = "data";
            } finally {
                busy = false;
            }
            changed();
            if (done != null) done.accept(ok);
        });
    }

    /** Vero se il file di oggi (con la data di ieri) non è ancora arrivato. */
    static boolean late(String date, java.time.LocalDate today) {
        return date.isEmpty() || date.compareTo(today.minusDays(1).toString()) < 0;
    }

    private static final class Failure extends IOException {
        Failure(String why) {
            super(why);
        }
    }

    private static void load(Context c) {
        File a = new File(c.getFilesDir(), REGISTRY), b = new File(c.getFilesDir(), PRICES);
        if (!a.exists() || !b.exists()) return;
        try {
            Prices p = Prices.parse(Files.readAllBytes(a.toPath()), Files.readAllBytes(b.toPath()));
            if (p.valid()) db = p;
        } catch (IOException e) {
            // file illeggibili: si riscaricano
        }
    }

    private static void download(Context c) throws IOException {
        // I due file devono andare d'accordo: se uno solo è cambiato, l'altro si riusa da quello salvato.
        String[] since = {db == null ? "" : prefs(c).getString(REGISTRY, ""), db == null ? "" : prefs(c).getString(PRICES, "")};
        byte[] a = get(REGISTRY, since, 0), b = get(PRICES, since, 1);
        if (a == null && b == null) return;
        File fa = new File(c.getFilesDir(), REGISTRY), fb = new File(c.getFilesDir(), PRICES);
        Prices p = Prices.parse(a != null ? a : Files.readAllBytes(fa.toPath()), b != null ? b : Files.readAllBytes(fb.toPath()));
        if (!p.valid()) throw new Failure("data");
        // Senza le date salvate, un'interruzione tra un file e l'altro porta solo a riscaricare tutto.
        prefs(c).edit().remove(REGISTRY).remove(PRICES).commit();
        try {
            if (a != null) write(fa, a);
            if (b != null) write(fb, b);
        } catch (IOException e) {
            throw new Failure("space");
        }
        prefs(c).edit().putString(REGISTRY, since[0]).putString(PRICES, since[1]).apply();
        db = p;
        try {
            History.save(history(c), p);
        } catch (IOException e) {
            // senza spazio per lo storico i prezzi di oggi funzionano lo stesso
        }
    }

    static File history(Context c) {
        return new File(c.getFilesDir(), "storico");
    }

    private static void write(File f, byte[] data) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(data);
            o.getFD().sync();
        }
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    /** Scarica il file, o null se il server dice che non è cambiato dall'ultima volta (così non si consumano dati). */
    private static byte[] get(String name, String[] since, int i) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(BASE + name).openConnection();
        try {
            h.setConnectTimeout(15_000);
            h.setReadTimeout(30_000);
            h.setUseCaches(false);
            h.setRequestProperty("User-Agent", "Fuelly (Android)");
            if (!since[i].isEmpty()) h.setRequestProperty("If-Modified-Since", since[i]);
            int code = h.getResponseCode();
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED && !since[i].isEmpty()) return null;
            if (code != HttpURLConnection.HTTP_OK) throw new Failure("server");
            ByteArrayOutputStream out = new ByteArrayOutputStream(4 << 20);
            byte[] buf = new byte[1 << 16];
            try (InputStream in = h.getInputStream()) {
                for (int n; (n = in.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                    if (out.size() > MAX_BYTES) throw new Failure("data");
                }
            }
            String m = h.getHeaderField("Last-Modified");
            since[i] = m == null ? "" : m;
            return out.toByteArray();
        } finally {
            h.disconnect();
        }
    }
}
