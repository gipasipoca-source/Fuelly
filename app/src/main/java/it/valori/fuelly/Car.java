package it.valori.fuelly;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** L'auto collegata: salva lo stato di CarData sul telefono (mai altrove), lo aggiorna e avvisa quando conviene fare il pieno. */
final class Car {
    /** Trascinando la pagina si rilegge l'auto al massimo ogni mezz'ora: BMW concede 50 richieste al giorno e ogni lettura ne usa una. */
    static final long STALE = 30 * 60_000L;
    private static final long QUIET = 10 * 60_000L;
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

    static void changed() {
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
            Diary y = diary(c);
            if (y.reading(Diary.time(d.s.optString("when"), now), d.s.optDouble("odo", Double.NaN), d.s.getDouble("litres")) != null) price(c, y, d);
            save(c, y);
            if (now - d.s.optLong("extraAt") > 20 * 3600_000L || now < d.s.optLong("extraAt")) {
                try {
                    d.readExtra(now);
                } catch (CarData.Failure e) {
                    // sono dati in più: litri e autonomia sono già aggiornati
                }
            }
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

    // ---- Diario: rifornimenti, consumo e scadenze

    private static Diary diary(Context c) {
        try {
            return new Diary(new JSONObject(c.getSharedPreferences("diary", Context.MODE_PRIVATE).getString("state", "{}")));
        } catch (JSONException e) {
            return new Diary(new JSONObject());
        }
    }

    private static void save(Context c, Diary y) {
        c.getSharedPreferences("diary", Context.MODE_PRIVATE).edit().putString("state", y.s.toString()).commit();
    }

    /** Dove e a che prezzo: il distributore più vicino all'auto entro 300 metri, altrimenti il preferito più vicino entro 15 km, altrimenti solo la media d'Italia. */
    private static void price(Context c, Diary y, CarData d) throws JSONException {
        JSONObject f = y.unpriced();
        Prices db = Store.db;
        if (f == null || db == null) return;
        String fuel = fuel(c), mode = new Settings(c).mode();
        double lat = d.s.optDouble("lat", Double.NaN), lon = d.s.optDouble("lon", Double.NaN);
        Prices.Station best = null;
        if (!Double.isNaN(lat)) {
            double near = 0.3;
            for (Prices.Station s : db.stations.values()) {
                double km = Double.isNaN(s.lat) || s.best(fuel, mode) == null ? 99 : Prices.km(lat, lon, s.lat, s.lon);
                if (km < near) {
                    near = km;
                    best = s;
                }
            }
            near = 15;
            if (best == null) for (int id : new Settings(c).favorites()) {
                Prices.Station s = db.stations.get(id);
                double km = s == null || Double.isNaN(s.lat) || s.best(fuel, mode) == null ? 99 : Prices.km(lat, lon, s.lat, s.lon);
                if (km < near) {
                    near = km;
                    best = s;
                }
            }
        }
        if (best != null) {
            f.put("station", best.brand.isEmpty() || "pompe bianche".equalsIgnoreCase(best.brand) ? best.name : best.brand).put("price", best.best(fuel, mode).euro);
        } else {
            double p = average(c);
            if (!Double.isNaN(p)) f.put("station", "").put("price", p);
        }
    }

    private static double average(Context c) throws JSONException {
        JSONArray h = History.read(Store.history(c), 0, fuel(c), "self", 1);
        return h.length() == 0 ? Double.NaN : Math.round(h.getJSONObject(0).getDouble("v") * 1000) / 1000.0;
    }

    /** I prezzi possono arrivare dopo la lettura dell'auto. */
    private static void complete(Context c) {
        try {
            Diary y = diary(c);
            if (y.unpriced() == null) return;
            price(c, y, open(c));
            save(c, y);
            changed();
        } catch (JSONException e) {
            // resta senza prezzo
        }
    }

    /** Diario per la pagina: conti, rifornimenti, scadenze e quali dati manda l'auto. */
    static JSONObject journal(Context c) throws JSONException {
        CarData d = open(c);
        JSONObject x = d.s.optJSONObject("extra"), o = diary(c).state(System.currentTimeMillis(), average(c));
        if (x == null) x = new JSONObject();
        o.put("linked", d.linked()).put("services", Diary.services(x, inspection(c), java.time.LocalDate.now())).put("inspection", inspection(c)).put("dueNotify", dueNotify(c));
        if (d.s.has("odo")) o.put("odo", d.s.getDouble("odo"));
        double fuel = extra(x, CarData.LIFE + "fuel"), km = extra(x, CarData.LIFE + "referenceDistance");
        if (fuel > 0 && km > 100) o.put("life", fuel / km * 100);
        if (d.linked() && d.s.has("read")) {
            JSONArray keys = new JSONArray(), sent = d.s.optJSONArray("sent");
            for (String k : CarData.MAIN) keys.put(new JSONObject().put("k", k).put("on", sent != null && sent.toString().contains("\"" + k + "\"")));
            JSONArray seen = d.s.optJSONArray("openSeen");
            if (seen != null) for (String[] g : new String[][]{{"door"}, {"window"}, {"hood"}, {"trunk"}, {"sunroof"}}) keys.put(new JSONObject().put("k", "open." + g[0]).put("on", seen.toString().contains("\"" + g[0])));
            if (d.s.has("extra")) for (String k : CarData.EXTRA) keys.put(new JSONObject().put("k", k).put("on", x.has(k)));
            o.put("keys", keys);
        }
        return o;
    }

    private static double extra(JSONObject x, String key) {
        JSONObject o = x.optJSONObject(key);
        return o == null ? Double.NaN : o.optDouble("v", Double.NaN);
    }

    /** Corregge, aggiunge (id 0) o cancella (litres 0) un rifornimento. Aspetta l'eventuale lettura in corso. */
    static boolean editFill(Context context, int id, String date, double litres, double price, String station) {
        Context c = context.getApplicationContext();
        try {
            return WORK.submit(() -> {
                Diary y = diary(c);
                boolean ok = litres == 0 ? y.delete(id) : y.edit(id, date, litres, price, station);
                if (ok) save(c, y);
                return ok;
            }).get(20, TimeUnit.SECONDS);
        } catch (Exception e) {
            return false;
        }
    }

    /** Mese della revisione scritto a mano, AAAA-MM; vuoto se non c'è. */
    static String inspection(Context c) {
        return c.getSharedPreferences("diary", Context.MODE_PRIVATE).getString("inspection", "");
    }

    static void setInspection(Context c, String month) {
        if (month != null && (month.isEmpty() || month.matches("20\\d\\d-(0[1-9]|1[0-2])"))) c.getSharedPreferences("diary", Context.MODE_PRIVATE).edit().putString("inspection", month).apply();
    }

    static boolean dueNotify(Context c) {
        return c.getSharedPreferences("diary", Context.MODE_PRIVATE).getBoolean("notify", true);
    }

    static void setDueNotify(Context c, boolean on) {
        c.getSharedPreferences("diary", Context.MODE_PRIVATE).edit().putBoolean("notify", on).apply();
    }

    /** Nome di una scadenza. */
    private static String name(JSONObject x, boolean it) {
        switch (x.optString("kind")) {
            case "service": return it ? "Tagliando" : "Service";
            case "inspection": return it ? "Revisione" : "Vehicle inspection";
            case "oil": return it ? "Olio motore" : "Engine oil";
            case "brake_fluid": return it ? "Liquido dei freni" : "Brake fluid";
            case "brakes_front": return it ? "Freni anteriori" : "Front brakes";
            case "brakes_rear": return it ? "Freni posteriori" : "Rear brakes";
            case "check": return it ? "Controllo del veicolo" : "Vehicle check";
            default: return x.optString("title");
        }
    }

    /** Il tagliando si avvicina ma non è ancora passato. */
    static boolean serviceSoon(Context c) throws JSONException {
        CarData d = open(c);
        JSONObject x = d.s.optJSONObject("extra");
        if (!d.linked() || x == null) return false;
        JSONArray all = Diary.services(x, inspection(c), java.time.LocalDate.now());
        for (int i = 0; i < all.length(); i++) if ("service".equals(all.getJSONObject(i).optString("kind")) && all.getJSONObject(i).getInt("level") == 1) return true;
        return false;
    }

    /** Una notifica quando una scadenza si avvicina (30 giorni o 1.500 km) e una quando è passata, di giorno. */
    static void remindServices(Context c) {
        try {
            CarData d = open(c);
            SharedPreferences p = c.getSharedPreferences("diary", Context.MODE_PRIVATE);
            int hour = java.time.LocalTime.now().getHour();
            if (!dueNotify(c) || hour < 8 || hour >= 21 || !c.getSystemService(NotificationManager.class).areNotificationsEnabled()) return;
            JSONObject x = d.s.optJSONObject("extra");
            JSONArray all = Diary.services(x == null || !d.linked() ? new JSONObject() : x, inspection(c), java.time.LocalDate.now());
            java.util.Set<String> told = p.getStringSet("told", new java.util.HashSet<>()), now = new java.util.HashSet<>();
            boolean it = "it".equals(Lang.get(c));
            Locale l = it ? Locale.ITALY : Locale.US;
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < all.length(); i++) {
                JSONObject s = all.getJSONObject(i);
                int level = s.getInt("level");
                if (level == 0) continue;
                String key = s.optString("kind") + s.optString("title") + level;
                now.add(key);
                if (told.contains(key)) continue;
                text.append(text.length() > 0 ? "\n" : "").append(name(s, it)).append(": ");
                if (level == 2) text.append(it ? "scadenza passata" : "overdue");
                else if (s.has("km") && s.getDouble("km") <= 1500) text.append(String.format(l, it ? "tra %.0f km" : "in %.0f km", s.getDouble("km")));
                else if (s.has("days")) text.append(String.format(l, it ? "tra %d giorni" : "in %d days", s.getLong("days")));
                else text.append(it ? "in scadenza" : "due soon");
            }
            if (text.length() > 0) show(c, 3, Channels.DUE, it ? "Scadenze della tua BMW" : "Your BMW: coming up", text.toString());
            // Fatto il tagliando la voce sparisce da qui, e la prossima volta si avvisa di nuovo.
            p.edit().putStringSet("told", now).apply();
        } catch (JSONException e) {
            // dati incompleti: nessun avviso
        }
    }

    static File image(Context c) {
        return new File(c.getFilesDir(), "auto.png");
    }

    /** La foto da mostrare: quella di BMW senza targa e, se scelto, con un altro colore. Si prepara una volta e resta solo sul telefono. */
    static File shown(Context c) {
        return shown(c, new Settings(c).paint());
    }

    /** La foto nel colore chiesto dalla pagina, che può non essere più quello scelto se si tocca in fretta: ogni indirizzo dà sempre lo stesso colore. */
    static synchronized byte[] picture(Context c, String paint) {
        try {
            return Files.readAllBytes(shown(c, paint.matches("[0-9a-f]{6}") ? paint : "").toPath());
        } catch (IOException e) {
            return null;
        }
    }

    private static synchronized File shown(Context c, String paint) {
        File f = image(c), out = new File(c.getFilesDir(), "auto-2-" + paint + ".png");
        if (!f.exists() || out.lastModified() == f.lastModified()) return out.exists() ? out : f;
        Bitmap b = BitmapFactory.decodeFile(f.getPath());
        if (b == null) return f;
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        boolean plate = Photo.plate(px, w, h), can = Photo.mask(px, w, h) != null;
        prefs(c).edit().putBoolean("paintable", can).apply();
        if (can && !paint.isEmpty()) Photo.paint(px, w, h, Integer.parseInt(paint, 16));
        else if (!plate) return f;
        File tmp = new File(c.getFilesDir(), "auto.tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, o);
        } catch (IOException e) {
            return f;
        }
        forgetShown(c);
        return tmp.setLastModified(f.lastModified()) && tmp.renameTo(out) ? out : f;
    }

    private static void forgetShown(Context c) {
        File[] old = c.getFilesDir().listFiles((dir, name) -> name.startsWith("auto-"));
        if (old != null) for (File x : old) x.delete();
    }

    // ---- Porte, cofano, baule e finestrini

    private static String opening(JSONObject o, boolean it) {
        String k = o.optString("k");
        boolean half = o.optBoolean("half");
        switch (k) {
            case "door_fl": return it ? "porta del guidatore aperta" : "driver's door open";
            case "door_fr": return it ? "porta del passeggero aperta" : "passenger door open";
            case "door_rl": return it ? "porta posteriore lato guida aperta" : "rear door open, driver's side";
            case "door_rr": return it ? "porta posteriore lato passeggero aperta" : "rear door open, passenger side";
            case "hood": return it ? "cofano aperto" : "bonnet open";
            case "trunk": return it ? "baule aperto" : "boot open";
            case "sunroof": return it ? half ? "tetto socchiuso" : "tetto aperto" : half ? "sunroof partly open" : "sunroof open";
            default:
                String how = it ? half ? "un po' abbassato" : "abbassato" : half ? "partly open" : "open";
                switch (k) {
                    case "window_fl": return (it ? "finestrino del guidatore " : "driver's window ") + how;
                    case "window_fr": return (it ? "finestrino del passeggero " : "passenger window ") + how;
                    case "window_rl": return (it ? "finestrino posteriore lato guida " : "rear window, driver's side, ") + how;
                    default: return (it ? "finestrino posteriore lato passeggero " : "rear window, passenger side, ") + how;
                }
        }
    }

    /** Un avviso per ogni cosa lasciata aperta, anche di notte: solo se l'auto tace da almeno dieci minuti, cioè sembra ferma. */
    static void remindOpen(Context c) {
        try {
            CarData d = open(c);
            JSONArray open = d.s.optJSONArray("open");
            SharedPreferences p = prefs(c);
            NotificationManager m = c.getSystemService(NotificationManager.class);
            if (!d.linked() || open == null) return;
            if (open.length() == 0) {
                p.edit().remove("openTold").apply();
                m.cancel(4);
                return;
            }
            if (!new Settings(c).openNotify() || !m.areNotificationsEnabled()) return;
            long heard = Diary.time(d.s.optString("heard"), 0);
            if (heard == 0 || System.currentTimeMillis() - heard < QUIET) return;
            boolean it = "it".equals(Lang.get(c)), fresh = false;
            java.util.Set<String> told = p.getStringSet("openTold", new java.util.HashSet<>()), now = new java.util.HashSet<>();
            StringBuilder t = new StringBuilder();
            for (int i = 0; i < open.length(); i++) {
                JSONObject o = open.getJSONObject(i);
                now.add(o.getString("k"));
                fresh |= !told.contains(o.getString("k"));
                t.append(i > 0 ? ", " : "").append(opening(o, it));
            }
            if (fresh) {
                String at = java.time.Instant.ofEpochMilli(heard).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern(it ? "d MMM, HH:mm" : "MMM d, HH:mm", it ? Locale.ITALY : Locale.US));
                show(c, 4, Channels.OPEN, it ? "Hai lasciato aperto qualcosa?" : "Did you leave something open?",
                        Character.toUpperCase(t.charAt(0)) + t.substring(1) + (it ? ". Ultimo dato dell'auto: " : ". Last data from the car: ") + at + ".");
            }
            p.edit().putStringSet("openTold", now).apply();
        } catch (JSONException e) {
            // dati incompleti: nessun avviso
        }
    }

    /** Se qualcosa risulta aperto ma l'auto è ancora in uso la si riguarda tra poco, invece di aspettare l'ora, se restano richieste. */
    private static void follow(Context c, CarData d) {
        if (!new Settings(c).openNotify() || d.s.optJSONArray("openSeen") == null || d.s.optJSONArray("openSeen").length() == 0 || d.spare(System.currentTimeMillis()) <= 0) return;
        boolean open = d.s.optJSONArray("open") != null && d.s.optJSONArray("open").length() > 0;
        if (open && System.currentTimeMillis() - Diary.time(d.s.optString("heard"), 0) < QUIET) UpdateJob.soon(c, 12);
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
            if (done) {
                read(c);
                Live.restart(c);
            } else if (!p.s.has("device")) changed();
            wait(c);
        }, d.s.optInt("interval", 5), TimeUnit.SECONDS);
    }

    // ---- Tempo reale

    /** Ricollega l'auto chiedendo anche il permesso di ascoltarla; finché non è confermato resta valido il collegamento di prima. */
    static void askLive(Context context) {
        Context c = context.getApplicationContext();
        WORK.execute(() -> {
            step(c, d -> d.start(d.s.optString("client"), System.currentTimeMillis(), true));
            if (!polling) wait(c);
        });
    }

    static void stopLive(Context context) {
        Context c = context.getApplicationContext();
        WORK.execute(() -> {
            CarData d = open(c);
            d.silence();
            save(c, d);
            Live.restart(c);
            changed();
        });
    }

    /** Le chiavi per ascoltare, rinnovate sul thread dell'auto perché BMW le cambia tutte insieme. */
    static String[] liveKeys(Context c, boolean renew) throws CarData.Failure, InterruptedException {
        try {
            return WORK.submit(() -> {
                CarData d = open(c);
                String before = d.s.toString();
                try {
                    return d.liveKeys(System.currentTimeMillis(), renew);
                } finally {
                    if (!before.equals(d.s.toString())) save(c, d);
                }
            }).get();
        } catch (java.util.concurrent.ExecutionException e) {
            if (e.getCause() instanceof CarData.Failure) throw (CarData.Failure) e.getCause();
            throw new CarData.Failure("bmw", 0);
        }
    }

    private static final java.util.Queue<String> NEWS = new java.util.concurrent.ConcurrentLinkedQueue<>();

    /** In viaggio arrivano molti messaggi: si raccolgono per mezzo secondo e si scrivono insieme. */
    static void received(Context c, String message) {
        NEWS.add(message);
        WORK.schedule(() -> {
            if (NEWS.isEmpty()) return;
            CarData d = open(c);
            boolean fresh = false;
            for (String m; (m = NEWS.poll()) != null; ) {
                try {
                    fresh |= d.live(m, System.currentTimeMillis(), new Settings(c).tank());
                } catch (JSONException | RuntimeException e) {
                    // messaggio che non si capisce: si salta
                }
            }
            if (!fresh) return;
            save(c, d);
            changed();
        }, 500, TimeUnit.MILLISECONDS);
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
            forgetShown(c);
            Diary y = diary(c);
            y.forgetCar();
            save(c, y);
            c.getSystemService(NotificationManager.class).cancel(1);
            Live.restart(c);
            changed();
        });
    }

    /** Rilegge l'auto se l'ultima lettura ha più di maxAge millisecondi (0: sempre). done può essere null. */
    static void refresh(Context context, long maxAge, Runnable done) {
        Context c = context.getApplicationContext();
        WORK.execute(() -> {
            CarData d = open(c);
            long age = System.currentTimeMillis() - d.s.optLong("read");
            if (d.linked() && (maxAge == 0 || age > maxAge || age < 0)) {
                read(c);
                d = open(c);
                if (d.linked() && !d.s.has("error")) follow(c, d);
            }
            complete(c);
            if (done != null) done.run();
        });
    }

    /** L'app torna sullo schermo: si rilegge subito, perché il tempo reale non racconta quello che è successo ad app chiusa. */
    static void opened(Context context) {
        long keep = open(context).keepOnOpen(System.currentTimeMillis());
        if (keep >= 0) refresh(context, keep, null);
    }

    /** Trascinando la pagina: le richieste per i controlli di ogni ora, fino a mezzanotte, non si toccano. */
    static void refreshFromApp(Context context) {
        if (open(context).spare(System.currentTimeMillis()) > 0) refresh(context, STALE, null);
    }

    /** Aprendo l'auto in 3D: un dato più vecchio di cinque minuti si rilegge, se restano richieste. */
    static void look(Context context) {
        if (open(context).spare(System.currentTimeMillis()) > 0) refresh(context, 5 * 60_000L, null);
    }

    /** Il pulsante in Dettagli: subito, se restano richieste oltre a quelle di ogni ora; altrimenti lo dice. */
    static void refreshNow(Context context) {
        Context c = context.getApplicationContext();
        if (open(c).spare(System.currentTimeMillis()) > 0) refresh(c, 0, null);
        else WORK.execute(() -> step(c, d -> {
            throw new CarData.Failure("spare", 0);
        }));
    }

    /** Il meteo dove sta l'auto, o dove sta il telefono se non si sa. */
    static void weather(Context c) {
        CarData d = open(c);
        Settings s = new Settings(c);
        double lat = d.linked() ? d.s.optDouble("lat", Double.NaN) : Double.NaN, lon = d.s.optDouble("lon", Double.NaN);
        Weather.refresh(c, Double.isNaN(lat) || Double.isNaN(lon) ? s.lat() : lat, Double.isNaN(lat) || Double.isNaN(lon) ? s.lon() : lon, Car::changed);
    }

    // ---- Per la pagina

    /** Stato senza chiavi né numero di telaio: alla pagina non servono. */
    static JSONObject state(Context c) throws JSONException {
        CarData d = open(c);
        JSONObject o = new JSONObject().put("linked", d.linked()).put("busy", busy).put("client", d.s.optString("client"))
                .put("fuel", fuel(c)).put("show", new Settings(c).carShow()).put("scene", new Settings(c).scene()).put("scene3d", new Settings(c).scene3d()).put("horn", new Settings(c).horn()).put("hornVolume", new Settings(c).hornVolume()).put("voice", Voice.ready(c)).put("talk", new Settings(c).talk()).put("dnd", new Settings(c).dnd()).put("talkVolume", new Settings(c).talkVolume()).put("weather", Weather.now(c)).put("notify", notify(c)).put("allowed", c.getSystemService(NotificationManager.class).areNotificationsEnabled());
        for (String k : new String[]{"litres", "level", "range", "when", "read", "error", "http", "lat", "lon", "parked"}) if (d.s.has(k)) o.put(k, d.s.get(k));
        if (d.linked()) o.put("live", !d.s.optBoolean("live") ? "" : "off".equals(Live.state) ? "wait" : Live.state);
        if (Weather.info(c) != null) o.put("weatherInfo", Weather.info(c));
        if (d.pending(System.currentTimeMillis())) o.put("code", d.s.optString("code"));
        if (d.linked() && image(c).exists()) o.put("image", image(c).lastModified() + "-" + new Settings(c).paint()).put("paint", new Settings(c).paint()).put("paintable", prefs(c).getBoolean("paintable", true));
        o.put("openNotify", new Settings(c).openNotify()).put("plate", new Settings(c).plate());
        if (d.linked() && d.s.has("open")) {
            JSONArray open = d.s.getJSONArray("open"), words = new JSONArray();
            for (int i = 0; i < open.length(); i++) words.put(opening(open.getJSONObject(i), "it".equals(Lang.get(c))));
            o.put("open", words).put("openAt", d.s.optString("heard")).put("openSeen", d.s.getJSONArray("openSeen").length()).put("groups", CarData.groups(d.s)).put("hourly", d.keepOnOpen(System.currentTimeMillis()) < 0);
            if (d.s.has("lights")) o.put("lights", d.s.getBoolean("lights"));
        }
        if (d.linked() && d.s.has("litres")) {
            JSONObject a = advice(c, d);
            if (a != null) o.put("advice", a.put("phrase", Phrase.of(a.getString("code"), a.getDouble("part"), "it".equals(Lang.get(c)), java.time.LocalDate.now())));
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
            // "best" resta il più economico, per avviso e widget; l'elenco segue l'ordine scelto a mano, se c'è.
            if (list.length() > 0) a.put("best", list.getJSONObject(0));
            a.put("list", Engine.ordered(list, s.favoriteOrder()));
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
            String title = Phrase.of(code, a.getDouble("part"), it, java.time.LocalDate.now());
            StringBuilder t = new StringBuilder(advice(code, it)).append(". ").append(String.format(l, it ? "Restano %.0f litri" : "%.0f litres left", d.s.getDouble("litres")));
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

    /** Il consiglio in parole, per la notifica (gli stessi testi di assets/i18n.js). */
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
                return it ? "Puoi aspettare" : "You can wait";
        }
    }

    /** Notifica di Android, visibile anche con l'app chiusa. */
    private static void show(Context c, String title, String text) {
        show(c, 1, Channels.FUEL, title, text);
    }

    private static void show(Context c, int id, String channel, String title, String text) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        Channels.create(c);
        m.notify(id, new Notification.Builder(c, channel).setSmallIcon(R.drawable.ic_stat_fuel).setContentTitle(title).setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build());
    }

    /** Notifica di prova, chiesta da Dettagli. */
    static void test(Context c) {
        boolean it = "it".equals(Lang.get(c));
        show(c, it ? "Le notifiche funzionano" : "Notifications work", it ? "Quando sarà ora di fare il pieno, Fuel for my BMW ti avviserà così." : "Fuel for my BMW will alert you like this when it's time to fill up.");
    }
}
