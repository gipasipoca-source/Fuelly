package it.valori.fuelly;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Storico dei prezzi, costruito sul telefono: il MIMIT pubblica solo l'ultimo giorno, quindi a ogni aggiornamento se ne salva uno.
 * Un file compresso per giorno (AAAA-MM-GG.gz) con le medie d'Italia e i prezzi di tutti i distributori, così lo storico c'è anche per
 * quelli aggiunti ai preferiti più tardi. Classe senza Android: si prova con i test.
 */
final class History {
    static final int DAYS = 180;
    private static final int VERSION = 1, SLOTS = Prices.FUELS.length * 2;

    private History() {
    }

    /** Posto del prezzo nella riga: carburante, poi self (0) o servito (1). */
    private static int slot(int fuel, boolean self) {
        return fuel * 2 + (self ? 0 : 1);
    }

    private static File[] files(File dir) {
        File[] f = dir.listFiles((d, n) -> n.matches("\\d{4}-\\d\\d-\\d\\d\\.gz"));
        if (f == null) return new File[0];
        Arrays.sort(f);
        return f;
    }

    /** Salva il giorno dei dati (se c'era già lo sostituisce) e toglie i più vecchi. */
    static void save(File dir, Prices db) throws IOException {
        if (db.date.isEmpty()) return;
        Files.createDirectories(dir.toPath());
        List<Integer> ids = new ArrayList<>(db.stations.keySet());
        ids.sort(null);
        int[][] rows = new int[ids.size()][];
        double[] sum = new double[SLOTS];
        int[] n = new int[SLOTS];
        for (int i = 0; i < rows.length; i++) {
            Prices.Station s = db.stations.get(ids.get(i));
            for (int f = 0; f < Prices.FUELS.length; f++) {
                for (int k = 0; k < 2; k++) {
                    Prices.Price p = s.best(Prices.FUELS[f], k == 0 ? "self" : "served");
                    if (p == null) continue;
                    int slot = slot(f, k == 0);
                    if (rows[i] == null) rows[i] = new int[SLOTS];
                    rows[i][slot] = (int) Math.round(p.euro * 1000);
                    sum[slot] += p.euro;
                    n[slot]++;
                }
            }
        }
        File tmp = new File(dir, "nuovo.tmp"), file = new File(dir, db.date + ".gz");
        try (FileOutputStream raw = new FileOutputStream(tmp);
             DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(raw)))) {
            o.writeByte(VERSION);
            for (int s = 0; s < SLOTS; s++) o.writeInt(n[s] == 0 ? 0 : (int) Math.round(sum[s] / n[s] * 10000));
            for (int i = 0; i < rows.length; i++) {
                if (rows[i] == null) continue;
                int mask = 0;
                for (int s = 0; s < SLOTS; s++) if (rows[i][s] > 0) mask |= 1 << s;
                o.writeInt(ids.get(i));
                o.writeShort(mask);
                for (int s = 0; s < SLOTS; s++) if (rows[i][s] > 0) o.writeShort(rows[i][s]);
            }
        }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        File[] all = files(dir);
        for (int i = 0; i < all.length - DAYS; i++) Files.deleteIfExists(all[i].toPath());
    }

    /** Un valore per giorno: [{"d":"AAAA-MM-GG","v":1.899},…]. id 0 = media d'Italia; mode "any" prende il più basso tra self e servito. */
    static JSONArray read(File dir, int id, String fuel, String mode) throws JSONException {
        return read(dir, id, fuel, mode, DAYS);
    }

    /** Come sopra, ma solo gli ultimi "last" giorni salvati. */
    static JSONArray read(File dir, int id, String fuel, String mode, int last) throws JSONException {
        JSONArray out = new JSONArray();
        int f = Arrays.asList(Prices.FUELS).indexOf(fuel);
        if (f < 0) return out;
        File[] all = files(dir);
        for (File file : Arrays.copyOfRange(all, Math.max(0, all.length - last), all.length)) {
            try (GZIPInputStream zip = new GZIPInputStream(new FileInputStream(file), 1 << 16)) {
                // Tutto in memoria (circa mezzo MB): molto più veloce che leggere un numero alla volta.
                ByteBuffer in = ByteBuffer.wrap(all(zip));
                double[] v = id == 0 ? means(in) : station(in, id);
                if (v == null) continue;
                double self = v[slot(f, true)], served = v[slot(f, false)], x;
                if ("self".equals(mode)) x = self;
                else if ("served".equals(mode)) x = served;
                else x = self > 0 && served > 0 ? Math.min(self, served) : Math.max(self, served);
                if (x > 0) out.put(new JSONObject().put("d", file.getName().substring(0, 10)).put("v", x));
            } catch (IOException | BufferUnderflowException | IllegalArgumentException e) {
                // un giorno illeggibile non deve nascondere gli altri
            }
        }
        return out;
    }

    /** Come InputStream.readAllBytes(), che c'è solo da Android 13. */
    private static byte[] all(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 19);
        byte[] b = new byte[1 << 16];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        return out.toByteArray();
    }

    private static double[] means(ByteBuffer in) {
        if (in.get() != VERSION) return null;
        double[] v = new double[SLOTS];
        for (int s = 0; s < SLOTS; s++) v[s] = in.getInt() / 10000.0;
        return v;
    }

    private static double[] station(ByteBuffer in, int id) {
        if (means(in) == null) return null;
        while (in.hasRemaining()) {
            int at = in.getInt(), mask = in.getShort() & 0xFFFF;
            if (at > id) return null; // sono in ordine: non c'è
            if (at < id) {
                in.position(in.position() + 2 * Integer.bitCount(mask));
                continue;
            }
            double[] v = new double[SLOTS];
            for (int s = 0; s < SLOTS; s++) if ((mask & 1 << s) != 0) v[s] = (in.getShort() & 0xFFFF) / 1000.0;
            return v;
        }
        return null;
    }
}
