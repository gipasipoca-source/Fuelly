package it.valori.fuelly;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Riquadri della mappa di OpenStreetMap, secondo le sue regole d'uso: nome dell'app nella richiesta, solo quello che si guarda e ogni
 * riquadro tenuto sul telefono almeno 7 giorni (poi si richiede solo se è cambiato).
 */
final class Tiles {
    static final String BASE = "https://tile.openstreetmap.org/";
    /** In coda all'indirizzo quando la pagina vuole il riquadro scuro. */
    static final String DARK = "?scura";
    /** Come invert(1) hue-rotate(180deg) brightness(.95) contrast(.88), in un passaggio solo. */
    static final float[] NIGHT = {
            .480f, -1.195f, -.121f, 0, 228.5f,
            -.356f, -.359f, -.121f, 0, 228.5f,
            -.356f, -1.195f, .715f, 0, 228.5f,
            0, 0, 0, 1, 0};
    private static final Pattern PATH = Pattern.compile("(\\d{1,2})/(\\d{1,7})/(\\d{1,7})\\.png");
    private static final long FRESH = 7 * 24 * 3600_000L, MAX = 60L << 20;

    private final File dir;
    private final String base;

    Tiles(File dir, String base) {
        this.dir = dir;
        this.base = base;
    }

    /** Il riquadro "z/x/y.png", dalla memoria o dalla rete; quello vecchio se la rete manca, null se non c'è proprio. */
    byte[] get(String path, long now) {
        Matcher m = PATH.matcher(path);
        if (!m.matches() || Integer.parseInt(m.group(1)) > 19) return null;
        String name = m.group(1) + "_" + m.group(2) + "_" + m.group(3);
        File file = new File(dir, name + ".png"), tag = new File(dir, name + ".tag");
        byte[] old = read(file);
        if (old != null && Math.abs(now - file.lastModified()) < FRESH) return old;
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(base + path).openConnection();
            h.setConnectTimeout(10_000);
            h.setReadTimeout(15_000);
            h.setRequestProperty("User-Agent", "Fuelly/1 (Android; it.valori.fuelly)");
            byte[] etag = old == null ? null : read(tag);
            if (etag != null && etag.length > 0) h.setRequestProperty("If-None-Match", new String(etag, StandardCharsets.UTF_8));
            int code = h.getResponseCode();
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED && old != null) {
                file.setLastModified(now);
                return old;
            }
            if (code != HttpURLConnection.HTTP_OK) return old;
            ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 15);
            byte[] buf = new byte[1 << 14];
            try (InputStream in = h.getInputStream()) {
                for (int n; (n = in.read(buf)) > 0 && out.size() < 1 << 20; ) out.write(buf, 0, n);
            }
            byte[] data = out.toByteArray();
            try {
                Files.createDirectories(dir.toPath());
                String e = h.getHeaderField("ETag");
                write(tag, e == null ? new byte[0] : e.getBytes(StandardCharsets.UTF_8));
                write(file, data);
                file.setLastModified(now);
            } catch (IOException e) {
                // memoria piena: la mappa si vede lo stesso
            }
            return data;
        } catch (IOException e) {
            return old;
        } finally {
            if (h != null) h.disconnect();
        }
    }

    private static byte[] read(File f) {
        try {
            return f.exists() ? Files.readAllBytes(f.toPath()) : null;
        } catch (IOException e) {
            return null;
        }
    }

    private static void write(File f, byte[] data) throws IOException {
        // Un nome temporaneo per thread: la mappa chiede più riquadri insieme.
        File tmp = new File(f.getPath() + "." + Thread.currentThread().getId());
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(data);
        }
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    /** Se la memoria supera il limite, toglie i riquadri più vecchi. */
    void trim() {
        File[] all = dir.listFiles();
        if (all == null) return;
        long sum = 0;
        long[] age = new long[all.length];
        for (int i = 0; i < all.length; i++) {
            sum += all[i].length();
            age[i] = all[i].lastModified();
        }
        if (sum <= MAX) return;
        Arrays.sort(age);
        long half = age[age.length / 2];
        for (File f : all) if (f.lastModified() <= half) f.delete();
    }
}
