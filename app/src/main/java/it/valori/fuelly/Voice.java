package it.valori.fuelly;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * La voce dell'auto: frasi già registrate, caricate da un file .zip scelto dall'utente. Restano sul telefono: l'app e il progetto non ne contengono.
 * Nel file ogni frase è un MP3 con uno dei nomi di CLIPS.
 */
final class Voice {
    static final List<String> CLIPS = Arrays.asList("ciao", "km400", "km300", "km200", "km100", "km0",
            "finestrino", "portiera", "cofano", "bagagliaio", "aperti", "chiuso",
            "pieno", "aspetta", "conviene", "tagliando", "vuoto", "guida");
    private static final int MAX_CLIP = 1_000_000, MAX_ENTRIES = 60;

    private static MediaPlayer player;
    private static int turn;

    private Voice() {
    }

    private static File dir(Context c) {
        return new File(c.getFilesDir(), "voce");
    }

    private static Set<String> loaded(Context c) {
        Set<String> out = new TreeSet<>();
        for (String k : CLIPS) if (new File(dir(c), k + ".mp3").isFile()) out.add(k);
        return out;
    }

    static boolean ready(Context c) {
        return !loaded(c).isEmpty();
    }

    /** Le frasi riconosciute nel file; le altre voci si ignorano. Errore se non è un .zip, se una frase è troppo grande o non è un MP3. */
    static Map<String, byte[]> unzip(InputStream in) throws IOException {
        Map<String, byte[]> out = new HashMap<>();
        try (ZipInputStream z = new ZipInputStream(in)) {
            int n = 0;
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                if (++n > MAX_ENTRIES) throw new IOException("troppe voci");
                String name = e.getName().substring(e.getName().lastIndexOf('/') + 1);
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                for (int k; (k = z.read(buf)) > 0; ) {
                    b.write(buf, 0, k);
                    if (b.size() > MAX_CLIP) throw new IOException("troppo grande");
                }
                String key = name.endsWith(".mp3") ? name.substring(0, name.length() - 4) : "";
                if (!CLIPS.contains(key)) continue;
                byte[] d = b.toByteArray();
                if (!mp3(d)) throw new IOException("non è un MP3");
                out.put(key, d);
            }
        }
        return out;
    }

    private static boolean mp3(byte[] d) {
        return d.length > 100 && (d[0] == 'I' && d[1] == 'D' && d[2] == '3' || (d[0] & 255) == 255 && (d[1] & 224) == 224);
    }

    /** Sostituisce la voce con quella del file. Se il file non va bene resta quella di prima. */
    static synchronized boolean load(Context c, InputStream in) {
        File next = new File(c.getFilesDir(), "voce.nuova");
        try {
            Map<String, byte[]> clips = unzip(in);
            if (clips.isEmpty()) return false;
            delete(next);
            if (!next.mkdirs()) return false;
            for (Map.Entry<String, byte[]> e : clips.entrySet())
                try (FileOutputStream o = new FileOutputStream(new File(next, e.getKey() + ".mp3"))) {
                    o.write(e.getValue());
                }
            stop();
            delete(dir(c));
            return next.renameTo(dir(c));
        } catch (IOException | RuntimeException e) {
            delete(next);
            return false;
        }
    }

    static synchronized void remove(Context c) {
        stop();
        delete(dir(c));
    }

    private static void delete(File d) {
        File[] all = d.listFiles();
        if (all != null) for (File f : all) f.delete();
        d.delete();
    }

    /**
     * Cosa dire adesso: prima quello che è rimasto aperto, poi un fatto diverso a ogni tocco. Solo cose che l'auto ha comunicato davvero.
     * state è lo stato per la pagina (Car.state), service se il tagliando si avvicina, has le frasi presenti.
     */
    static List<String> pick(JSONObject state, boolean service, Set<String> has, int turn) throws JSONException {
        List<String> out = new ArrayList<>(), facts = new ArrayList<>();
        JSONArray groups = state.optJSONArray("groups");
        String one = "";
        int open = 0, seen = 0;
        for (int i = 0; groups != null && i < groups.length(); i++) {
            JSONObject g = groups.getJSONObject(i);
            int n = g.getJSONArray("open").length();
            seen += g.getInt("seen");
            open += n;
            if (n > 0) one = word(g.getString("k"));
        }
        double km = state.optDouble("range", Double.NaN);
        JSONObject advice = state.optJSONObject("advice");
        String code = advice == null ? "" : advice.optString("code");
        if (km >= 0) facts.add(km > 400 ? "km400" : km > 300 ? "km300" : km > 200 ? "km200" : km > 100 ? "km100" : "km0");
        if ("now".equals(code)) facts.add("vuoto");
        else if ("full".equals(code)) facts.add("pieno");
        else if ("wait".equals(code)) facts.add("aspetta");
        else if (!code.isEmpty()) facts.add("conviene");
        if (service) facts.add("tagliando");
        boolean fine = open == 0 && seen > 0 && !"now".equals(code);
        if (open == 0 && seen > 0) facts.add("chiuso");
        if (fine) facts.add("guida");
        facts.retainAll(has);
        if (open > 0) out.add(open > 1 ? "aperti" : one);
        else if (fine && turn == 0) out.add("ciao");
        out.retainAll(has);
        if (!facts.isEmpty()) out.add(facts.get(turn % facts.size()));
        return out;
    }

    /** Il tettuccio non ha una frase sua. */
    private static String word(String group) {
        switch (group) {
            case "door": return "portiera";
            case "window": return "finestrino";
            case "hood": return "cofano";
            case "trunk": return "bagagliaio";
            default: return "";
        }
    }

    /** Parla. Falso se non può: telefono in silenzioso o in vibrazione, o niente da dire. Come il clacson segue il volume delle notifiche. */
    static synchronized boolean speak(Context context, int volume) {
        Context c = context.getApplicationContext();
        AudioManager m = c.getSystemService(AudioManager.class);
        if (m == null || m.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return false;
        try {
            List<String> say = pick(Car.state(c), Car.serviceSoon(c), loaded(c), turn);
            if (say.isEmpty()) return false;
            turn = (turn + 1) % 60;
            say(c, say, volume);
            return true;
        } catch (JSONException e) {
            return false;
        }
    }

    /** Le frasi una dopo l'altra; interrompe quello che stava dicendo. */
    static void say(Context c, List<String> say, int volume) {
        new Handler(Looper.getMainLooper()).post(() -> {
            stop();
            play(c, say, 0, volume * volume / 10000f);
        });
    }

    static synchronized boolean talking() {
        return player != null;
    }

    private static synchronized void play(Context c, List<String> say, int i, float volume) {
        if (i >= say.size()) return;
        MediaPlayer p = new MediaPlayer();
        player = p;
        try {
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            p.setDataSource(new File(dir(c), say.get(i) + ".mp3").getPath());
            p.setVolume(volume, volume);
            p.setOnCompletionListener(x -> {
                synchronized (Voice.class) {
                    if (player != p) return;
                    stop();
                    play(c, say, i + 1, volume);
                }
            });
            p.setOnErrorListener((x, what, extra) -> {
                synchronized (Voice.class) {
                    if (player == p) stop();
                }
                return true;
            });
            p.prepare();
            p.start();
        } catch (IOException | RuntimeException e) {
            stop();
        }
    }

    static synchronized void stop() {
        if (player != null) player.release();
        player = null;
    }
}
