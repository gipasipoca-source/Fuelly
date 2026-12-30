package it.valori.fuelly;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Aggiornamento in app: chiede a GitHub l'ultima Release di Fuelly, avvisa se è più recente, scarica l'APK, controlla che sia
 * di Fuelly, più nuovo e con la stessa firma, e lo passa ad Android, che chiede conferma. A GitHub non va nessun dato del telefono.
 */
final class Update {
    private static final String REPO = "gipasipoca-source/Fuelly", API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    static final String PAGE = "https://github.com/" + REPO + "/releases/latest";
    private static final String DOWNLOAD = "https://github.com/" + REPO + "/releases/download/", CHANNEL = "aggiornamenti-suono", OLD_CHANNEL = "aggiornamenti";
    /** Il controllo in secondo piano gira ogni ora, ma Android ne sposta il momento: chiedere un'ora esatta tra due controlli ne farebbe saltare metà. */
    private static final long EVERY = 20 * 60_000L;
    private static final int MAX_APK = 60 << 20;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();

    /** "" (niente in corso), "checking", "downloading" o "installing". */
    private static volatile String stage = "";
    /** Ultimo errore: "network", "github", "file", "signature", "install"; vuoto se tutto bene. */
    private static volatile String error = "";
    private static volatile int percent;
    private static volatile Runnable listener;

    private Update() {
    }

    static void listen(Runnable r) {
        listener = r;
    }

    private static void changed() {
        Runnable r = listener;
        if (r != null) r.run();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("update", Context.MODE_PRIVATE);
    }

    private static PackageInfo installed(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Vero se a è una versione più recente di b ("1.10.0" viene dopo "1.9.2"); falso se una delle due non è un numero di versione. */
    static boolean newer(String a, String b) {
        String ok = "[0-9]{1,6}(\\.[0-9]{1,6}){0,4}";
        if (a == null || b == null || !a.matches(ok) || !b.matches(ok)) return false;
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? Integer.parseInt(x[i]) : 0, q = i < y.length ? Integer.parseInt(y[i]) : 0;
            if (p != q) return p > q;
        }
        return false;
    }

    /** Dalla risposta di GitHub: versione, indirizzo dell'unico APK della Release (solo di questo repository), dimensione e novità. Null se manca qualcosa. */
    static JSONObject release(String body) throws JSONException {
        JSONObject r = new JSONObject(body);
        String version = r.optString("tag_name").replaceFirst("^v", "");
        if (!newer(version, "0") || r.optBoolean("draft") || r.optBoolean("prerelease")) return null;
        JSONArray files = r.optJSONArray("assets");
        JSONObject found = null;
        for (int i = 0; files != null && i < files.length(); i++) {
            JSONObject f = files.getJSONObject(i);
            String u = f.optString("browser_download_url");
            if (!u.startsWith(DOWNLOAD) || !u.endsWith(".apk") || u.contains("..")) continue;
            if (found != null) return null;
            found = new JSONObject().put("version", version).put("url", u).put("size", f.optLong("size"));
        }
        if (found == null) return null;
        String notes = r.isNull("body") ? "" : r.optString("body");
        return found.put("notes", notes.length() > 3000 ? notes.substring(0, 3000) : notes);
    }

    static JSONObject state(Context c) throws JSONException {
        SharedPreferences p = prefs(c);
        String now = installed(c).versionName, latest = p.getString("version", "");
        JSONObject o = new JSONObject().put("installed", now).put("stage", stage).put("percent", percent).put("error", error).put("checked", p.getLong("checked", 0))
                .put("auto", p.getLong("auto", 0)).put("alerts", alerts(c));
        if (newer(latest, now)) o.put("version", latest).put("notes", p.getString("notes", "")).put("hidden", latest.equals(p.getString("hidden", "")));
        return o;
    }

    /** Il riquadro in Vicino non torna più per questa versione; in Dettagli l'aggiornamento resta. */
    static void hide(Context c) {
        prefs(c).edit().putString("hidden", prefs(c).getString("version", "")).apply();
    }

    /** Controlla se è ora (o se force); done si chiama sempre alla fine e può essere null. */
    static void check(Context context, boolean force, Runnable done) {
        Context c = context.getApplicationContext();
        WORK.execute(() -> {
            long age = System.currentTimeMillis() - prefs(c).getLong("checked", 0);
            if (force || age > EVERY || age < 0) {
                stage = "checking";
                if (force) error = "";
                changed();
                try {
                    HttpURLConnection h = open(API);
                    try {
                        int code = h.getResponseCode();
                        // 404: nessuna versione ancora pubblicata.
                        if (code != 200 && code != 404) throw new Failure("github");
                        JSONObject r = code == 404 ? null : release(new String(read(h.getInputStream()), StandardCharsets.UTF_8));
                        SharedPreferences.Editor e = prefs(c).edit().putLong("checked", System.currentTimeMillis());
                        if (r != null) e.putString("version", r.getString("version")).putString("url", r.getString("url")).putLong("size", r.getLong("size")).putString("notes", r.getString("notes"));
                        e.apply();
                    } finally {
                        h.disconnect();
                    }
                } catch (Failure e) {
                    if (force) error = e.why;
                } catch (JSONException e) {
                    if (force) error = "github";
                } catch (IOException e) {
                    if (force) error = "network";
                }
                stage = "";
                changed();
            }
            if (done != null) done.run();
        });
    }

    /** Il controllo di ogni ora è partito: in Dettagli si vede quando. */
    static void ran(Context c) {
        prefs(c).edit().putLong("auto", System.currentTimeMillis()).apply();
    }

    /** Cosa può fermare o zittire l'avviso: "off", "restricted" (batteria: niente lavori ad app chiusa), "silent", "dnd"; "on" se niente. */
    private static String alerts(Context c) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        NotificationChannel n = m.getNotificationChannel(CHANNEL); // null: non c'è ancora stato nessun avviso
        if (!m.areNotificationsEnabled() || n != null && n.getImportance() == NotificationManager.IMPORTANCE_NONE) return "off";
        if (c.getSystemService(ActivityManager.class).isBackgroundRestricted()) return "restricted";
        if (n != null && (n.getImportance() < NotificationManager.IMPORTANCE_DEFAULT || n.getSound() == null)) return "silent";
        int filter = m.getCurrentInterruptionFilter();
        return filter > NotificationManager.INTERRUPTION_FILTER_ALL ? "dnd" : "on";
    }

    /** Dal controllo in secondo piano: una sola notifica per ogni versione nuova. */
    static void remind(Context c) {
        SharedPreferences p = prefs(c);
        String v = p.getString("version", "");
        NotificationManager m = c.getSystemService(NotificationManager.class);
        if (!newer(v, installed(c).versionName) || v.equals(p.getString("told", "")) || !m.areNotificationsEnabled()) return;
        boolean it = "it".equals(Lang.get(c));
        // Fino alla 1.8.4 il canale era silenzioso, e l'importanza di un canale che esiste già non si può alzare.
        m.deleteNotificationChannel(OLD_CHANNEL);
        m.createNotificationChannel(new NotificationChannel(CHANNEL, it ? "Aggiornamenti di Fuel for my BMW" : "Fuel for my BMW updates", NotificationManager.IMPORTANCE_DEFAULT));
        m.notify(2, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_stat_fuel).setAutoCancel(true)
                .setContentTitle(it ? "Fuel for my BMW " + v + " è disponibile" : "Fuel for my BMW " + v + " is available")
                .setContentText(it ? "Tocca per aggiornare" : "Tap to update")
                .setContentIntent(PendingIntent.getActivity(c, 2, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build());
        p.edit().putString("told", v).apply();
    }

    /** Scarica, controlla e avvia l'installazione. */
    static void install(Context context) {
        Context c = context.getApplicationContext();
        if (!stage.isEmpty()) return;
        stage = "downloading";
        percent = 0;
        error = "";
        changed();
        WORK.execute(() -> {
            File f = new File(c.getCacheDir(), "fuelly.apk");
            try {
                download(prefs(c).getString("url", ""), prefs(c).getLong("size", 0), f);
                verify(c, f);
                stage = "installing";
                changed();
                hand(c, f);
            } catch (Failure e) {
                fail(e.why);
            } catch (IOException e) {
                fail("network");
            } catch (RuntimeException e) {
                fail("install");
            } finally {
                f.delete();
            }
        });
    }

    private static void fail(String why) {
        stage = "";
        error = why;
        changed();
    }

    private static final class Failure extends IOException {
        final String why;

        Failure(String why) {
            super(why);
            this.why = why;
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15_000);
        h.setReadTimeout(30_000);
        h.setUseCaches(false);
        h.setRequestProperty("User-Agent", "Fuelly");
        return h;
    }

    private static byte[] read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0; ) {
            out.write(b, 0, n);
            if (out.size() > 1 << 20) throw new Failure("github");
        }
        return out.toByteArray();
    }

    private static void download(String url, long size, File f) throws IOException {
        if (!url.startsWith(DOWNLOAD)) throw new Failure("file");
        HttpURLConnection h = open(url);
        try (OutputStream out = Files.newOutputStream(f.toPath())) {
            if (h.getResponseCode() != 200) throw new Failure("github");
            InputStream in = h.getInputStream();
            byte[] b = new byte[32768];
            long done = 0;
            for (int n; (n = in.read(b)) > 0; ) {
                out.write(b, 0, n);
                done += n;
                if (done > MAX_APK) throw new Failure("file");
                int p = size > 0 ? (int) Math.min(100, done * 100 / size) : 0;
                if (p >= percent + 5) {
                    percent = p;
                    changed();
                }
            }
            if (size > 0 && done != size) throw new Failure("network");
        } finally {
            h.disconnect();
        }
    }

    /** Android rifiuterebbe comunque un'altra firma: controllarla qui permette di spiegarlo. */
    private static void verify(Context c, File f) throws Failure {
        PackageInfo n = c.getPackageManager().getPackageArchiveInfo(f.getPath(), PackageManager.GET_SIGNING_CERTIFICATES), old = installed(c);
        if (n == null || !c.getPackageName().equals(n.packageName) || n.getLongVersionCode() <= old.getLongVersionCode()) throw new Failure("file");
        Set<String> a = signers(n), b = signers(old);
        if (!a.isEmpty() && !a.equals(b)) throw new Failure("signature");
    }

    private static Set<String> signers(PackageInfo p) {
        Set<String> out = new HashSet<>();
        SigningInfo s = p.signingInfo;
        if (s != null && s.getApkContentsSigners() != null) for (Signature x : s.getApkContentsSigners()) out.add(x.toCharsString());
        return out;
    }

    private static void hand(Context c, File f) throws IOException {
        PackageInstaller i = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());
        p.setSize(f.length());
        int id = i.createSession(p);
        try (PackageInstaller.Session s = i.openSession(id)) {
            try (OutputStream out = s.openWrite("fuelly", 0, f.length())) {
                Files.copy(f.toPath(), out);
                s.fsync(out);
            }
            // Android aggiunge l'esito all'Intent: deve poterlo modificare.
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, Result.class), flags).getIntentSender());
        }
    }

    /** Fuelly è appena stata aggiornata: toglie l'avviso della versione nuova e programma i controlli, anche se nessuno apre l'app. */
    public static class Replaced extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) return;
            c.getSystemService(NotificationManager.class).cancel(2);
            UpdateJob.schedule(c);
        }
    }

    /** L'esito dell'installazione. Se va bene Android chiude Fuelly e lo sostituisce. */
    public static class Result extends BroadcastReceiver {
        @Override
        @SuppressWarnings("deprecation")
        public void onReceive(Context c, Intent i) {
            int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
                stage = "";
                changed();
                try {
                    if (ask != null) c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (RuntimeException e) {
                    fail("install");
                }
            } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
                fail(""); // annullata dall'utente
            } else if (status != PackageInstaller.STATUS_SUCCESS) {
                fail(status == PackageInstaller.STATUS_FAILURE_CONFLICT ? "signature" : "install");
            }
        }
    }
}
