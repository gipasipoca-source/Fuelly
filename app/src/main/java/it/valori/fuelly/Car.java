package it.valori.fuelly;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** L'auto collegata: salva lo stato di CarData sul telefono (mai altrove), lo aggiorna e avvisa quando conviene fare il pieno. */
final class Car {
    private static final String CHANNEL = "pieno";
    /** Aprendo l'app o trascinando la pagina si rilegge l'auto al massimo ogni mezz'ora: BMW concede 50 richieste al giorno e ogni lettura ne usa una. */
    static final long STALE = 30 * 60_000L;
    private static final int FROM_APP = 30;
    private static final long REMIND = 3 * 24 * 3600_000L;
    private static final ScheduledExecutorService WORK = Executors.newSingleThreadScheduledExecutor();

    static volatile boolean busy;
    private static volatile Runnable listener;
    private static boolean polling; // solo sul thread di WORK

    private Car() {
    }

    static void listen(Runnable r) {
        listener = r;
    }

    private static void changed() {
        Runnable r = listener;
        if (r != null) r.run();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("car", Context.MODE_PRIVATE);
    }

    private static JSONObject load(Context c) {
        try {
            return new JSONObject(prefs(c).getString("state", "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private static CarData open(Context c) {
        return new CarData(CarData.AUTH, CarData.API, load(c));
    }

    private static void save(Context c, CarData d) {
        prefs(c).edit().putString("state", d.s.toString()).commit();
    }

    private interface Step {
        void run(CarData d) throws CarData.Failure, JSONException;
    }

    /** Esegue un passo e salva sempre lo stato: anche dopo un errore, perché BMW può aver già cambiato le chiavi. */
    private static void step(Context c, Step s) {
        CarData d = open(c);
        busy = true;
        changed();
        try {
            s.run(d);
            d.s.remove("error");
        } catch (CarData.Failure f) {
            error(d, f.why, f.http);
        } catch (JSONException | RuntimeException e) {
            error(d, "bmw", 0);
        }
        save(c, d);
        busy = false;
        changed();
    }

    /** Legge l'auto e, se la foto manca ancora, la chiede (al massimo una volta a settimana). */
    private static void read(Context c) {
        step(c, d -> {
            long now = System.currentTimeMillis();
            d.read(now, new Settings(c).tank());
            File f = image(c);
            if (f.exists() || now - d.s.optLong("imageAsked") < 7 * 24 * 3600_000L) return;
            d.s.put("imageAsked", now);
            try {
                byte[] b = d.image(now);
                if (b != null) Files.write(f.toPath(), b);
            } catch (CarData.Failure | IOException e) {
                // senza foto funziona tutto lo stesso
            }
        });
    }

    static File image(Context c) {
        return new File(c.getFilesDir(), "auto.png");
    }

    private static void error(CarData d, String why, int http) {
        try {
            d.s.put("error", why).put("http", http);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static void connect(Context context, String client) {
        Context c = context.getApplicationContext();
        WORK.execute(() -> {
            step(c, d -> d.start(client.trim(), System.currentTimeMillis()));
            if (!polling) wait(c);
        });
    }

    /** Continua ad aspettare la conferma dopo che Android ha chiuso e riaperto l'app. */
    static void resume(Context context) {
        Context c = context.getApplicationContext();
        WORK.execute(() -> {
            if (!polling) wait(c);
        });
    }

    private static void wait(Context c) {
        CarData d = open(c);
        polling = d.s.has("device");
        if (!polling) return;
        WORK.schedule(() -> {
            CarData p = open(c);
            boolean done = false;
            try {
                if (p.s.has("device")) done = p.poll(System.currentTimeMillis());
                if (done) p.s.remove("error");
            } catch (CarData.Failure f) {
                if (!"network".equals(f.why)) error(p, f.why, f.http); // senza rete si riprova
            } catch (JSONException | RuntimeException e) {
                p.cancel();
                error(p, "bmw", 0);
            }
            save(c, p);
            if (done) read(c);
            else if (!p.s.has("device")) changed();
            wait(c);
        }, d.s.optInt("interval", 5), TimeUnit.SECONDS);
    }

    static void cancel(Context context) {
        Context c = context.getApplicationContext();
        WORK.execute(() -> {
            CarData d = open(c);
            d.cancel();
            d.s.remove("error");
            save(c, d);
            changed();
        });
    }

    /** Dimentica l'auto e tutte le chiavi; resta solo il Client ID, per ricollegarla senza riscriverlo. */
    static void disconnect(Context context) {
        Context c = context.getApplicationContext();
        WORK.execute(() -> {
            String client = load(c).optString("client");
            prefs(c).edit().clear().putString("state", client.isEmpty() ? "{}" : "{\"client\":" + JSONObject.quote(client) + "}").commit();
            image(c).delete();
            c.getSystemService(NotificationManager.class).cancel(1);
            changed();
        });
    }

    /** Rilegge l'auto se l'ultima lettura ha più di maxAge millisecondi (0: sempre). done può essere null. */
    static void refresh(Context context, long maxAge, Runnable done) {
        Context c = context.getApplicationContext();
        WORK.execute(() -> {
            CarData d = open(c);
            long age = System.currentTimeMillis() - d.s.optLong("read");
            if (d.linked() && (maxAge == 0 || age > maxAge || age < 0)) read(c);
            if (done != null) done.run();
        });
    }

    /** Aprendo l'app o trascinando la pagina: una parte delle richieste del giorno resta per i controlli in secondo piano. */
    static void refreshFromApp(Context context) {
        if (open(context).used(System.currentTimeMillis()) < FROM_APP) refresh(context, STALE, null);
    }

    // ---- Per la pagina

    /** Stato senza chiavi né numero di telaio: alla pagina non servono. */
    static JSONObject state(Context c) throws JSONException {
        CarData d = open(c);
        JSONObject o = new JSONObject().put("linked", d.linked()).put("busy", busy).put("client", d.s.optString("client"))
                .put("fuel", fuel(c)).put("show", new Settings(c).carShow()).put("notify", notify(c)).put("allowed", c.getSystemService(NotificationManager.class).areNotificationsEnabled());
        for (String k : new String[]{"litres", "level", "range", "when", "read", "error", "http", "lat", "lon", "parked"}) if (d.s.has(k)) o.put(k, d.s.get(k));
        if (d.pending(System.currentTimeMillis())) o.put("code", d.s.optString("code"));
        if (d.linked() && image(c).exists()) o.put("image", image(c).lastModified());
        if (d.linked() && d.s.has("litres")) {
            JSONObject a = advice(c, d);
            if (a != null) o.put("advice", a);
        }
        return o;
    }

    /** Pagina di BMW dove confermare il codice, o null. */
    static String url(Context c) {
        String u = load(c).optString("url");
        return CarData.trusted(u) ? u : null;
    }

    static String fuel(Context c) {
        return prefs(c).getString("fuel", "benzina");
    }

    static void setFuel(Context c, String f) {
        if ("benzina".equals(f) || "gasolio".equals(f)) prefs(c).edit().putString("fuel", f).apply();
    }

    static boolean notify(Context c) {
        return prefs(c).getBoolean("notify", true);
    }

    static void setNotify(Context c, boolean on) {
        prefs(c).edit().putBoolean("notify", on).apply();
    }

    private static JSONObject advice(Context c, CarData d) throws JSONException {
        Settings s = new Settings(c);
        String fuel = fuel(c), mode = s.mode();
        JSONArray italy = History.read(Store.history(c), 0, fuel, "self", 31);
        double litres = d.s.getDouble("litres"), range = d.s.optDouble("range", Double.NaN);
        JSONObject a = Advice.of(litres, range, Math.max(s.tank(), litres), CarData.kmPerDay(d.s), italy);
        Prices db = Store.db;
        if (db != null) {
            JSONArray list = Engine.fillAt(db, "favorites".equals(s.carShow()) ? s.favorites() : null, fuel, mode, s.lat(), s.lon(), s.radius(), a.getDouble("fill"));
            a.put("list", list);
            if (list.length() > 0) a.put("best", list.getJSONObject(0));
        }
        return a;
    }

    // ---- Notifica (in secondo piano, dopo l'aggiornamento di prezzi e auto)

    /** Avvisa se conviene fare il pieno; lo stesso consiglio non si ripete per tre giorni. */
    static void remind(Context c) {
        try {
            CarData d = open(c);
            if (!d.linked() || !d.s.has("litres") || !notify(c)) return;
            JSONObject a = advice(c, d);
            String code = a.getString("code");
            SharedPreferences p = prefs(c);
            if ("wait".equals(code) || "full".equals(code)) {
                p.edit().remove("told").apply();
                return;
            }
            long now = System.currentTimeMillis();
            if (code.equals(p.getString("told", "")) && now - p.getLong("toldAt", 0) < REMIND) return;
            if (!c.getSystemService(NotificationManager.class).areNotificationsEnabled()) return;
            // Di notte si aspetta: ci pensa il primo controllo del mattino.
            int hour = java.time.LocalTime.now().getHour();
            if (hour < 7 || hour >= 22) return;
            boolean it = "it".equals(Lang.get(c));
            Locale l = it ? Locale.ITALY : Locale.US;
            String title = advice(code, it);
            StringBuilder t = new StringBuilder(String.format(l, it ? "Restano %.0f litri" : "%.0f litres left", d.s.getDouble("litres")));
            if (d.s.has("range")) t.append(String.format(l, " (%.0f km)", d.s.getDouble("range")));
            JSONObject b = a.optJSONObject("best");
            if (b != null) {
                String name = b.optString("brand");
                Settings s = new Settings(c);
                boolean mine = "favorites".equals(s.carShow()) && s.favorites().contains(b.getInt("id"));
                t.append(String.format(l, mine ? it ? ". Il più economico tra i preferiti: %s, %.3f €/L, %s" : ". Cheapest of your favourites: %s, %.3f €/L, %s"
                                : it ? ". Il più economico in zona: %s, %.3f €/L, %s" : ". Cheapest in your area: %s, %.3f €/L, %s",
                        name.isEmpty() ? b.optString("name") : name, b.getDouble("price"), b.optString("address")));
            }
            show(c, title, t.toString());
            p.edit().putString("told", code).putLong("toldAt", now).apply();
        } catch (JSONException e) {
            // dati incompleti: nessun avviso
        }
    }

    /** Il consiglio in parole, per notifica e widget (gli stessi testi di assets/i18n.js). */
    static String advice(String code, boolean it) {
        switch (code) {
            case "now":
                return it ? "Fai il pieno adesso" : "Fill up now";
            case "good":
                return it ? "Buon momento per il pieno" : "Good time to fill up";
            case "soon":
                return it ? "Fai il pieno nei prossimi giorni" : "Fill up in the next few days";
            case "full":
                return it ? "Serbatoio quasi pieno" : "Tank almost full";
            default:
                return it ? "Fai il pieno nei prossimi giorni" : "Fill up in the next few days";
        }
    }

    /** Notifica di Android, visibile anche con l'app chiusa. */
    private static void show(Context c, String title, String text) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(CHANNEL, "it".equals(Lang.get(c)) ? "Quando fare il pieno" : "When to fill up", NotificationManager.IMPORTANCE_DEFAULT));
        m.notify(1, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_stat_fuel).setContentTitle(title).setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build());
    }

    /** Notifica di prova, chiesta da Dettagli. */
    static void test(Context c) {
        boolean it = "it".equals(Lang.get(c));
        show(c, it ? "Le notifiche funzionano" : "Notifications work", it ? "Quando sarà ora di fare il pieno, Fuelly ti avviserà così." : "Fuelly will alert you like this when it's time to fill up.");
    }
}
