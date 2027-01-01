package it.valori.fuelly;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.drawable.ColorDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Mostra la pagina inclusa nell'app e le passa prezzi, posizione e impostazioni. */
public class MainActivity extends Activity {
    private static final String PAGE = "file:///android_asset/index.html";
    private static final String SOURCE = "https://www.mimit.gov.it/it/open-data/elenco-dataset/carburanti-prezzi-praticati-e-anagrafica-degli-impianti";

    /** Indirizzo finto: la foto dell'auto è un file dell'app. */
    private static final String CAR_IMAGE = "https://auto.fuelly.invalid/";

    private final Handler main = new Handler(Looper.getMainLooper());
    /** Lo storico si legge su un thread suo, per non fermare la pagina. */
    private final ExecutorService files = Executors.newSingleThreadExecutor();
    /** Anche la ricerca ha un thread suo: mentre si scrive la tastiera non deve aspettare. */
    private final ExecutorService lookups = Executors.newSingleThreadExecutor();
    private volatile String wanted = "";
    private WebView web;
    private Tiles tiles;
    private Settings settings;
    private volatile boolean locating;
    /** Quante volte la posizione è stata trovata: la pagina capisce così che la sua richiesta è finita. */
    private volatile int fixes;
    /** Ultima posizione nota al telefono, usata se quella nuova non arriva in tempo. */
    private Location fallback;
    /** Perché la posizione non c'è: "denied", "off" o "timeout"; vuoto se tutto bene. */
    private volatile String locationError = "";
    private boolean dialog;
    private Object backCallback;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        settings = new Settings(this);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        // La pagina è solo quella inclusa nell'app. Dalla rete passano soltanto i riquadri della mappa, chiesti da Tiles.
        tiles = new Tiles(new File(getCacheDir(), "mappa"), Tiles.BASE);
        files.execute(tiles::trim);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String u = r.getUrl().toString();
                if (u.startsWith("file:///android_asset/")) return null;
                byte[] b = null;
                if (u.startsWith(Tiles.BASE)) {
                    boolean dark = u.endsWith(Tiles.DARK);
                    b = tiles.get(u.substring(Tiles.BASE.length(), u.length() - (dark ? Tiles.DARK.length() : 0)), System.currentTimeMillis());
                    if (dark && b != null) b = darkTile(b);
                }
                else if (u.startsWith(CAR_IMAGE)) b = Car.picture(MainActivity.this, u.substring(u.lastIndexOf('-') + 1));
                return b == null ? new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, new ByteArrayInputStream(new byte[0]))
                        : new WebResourceResponse("image/png", null, new ByteArrayInputStream(b));
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                // Un collegamento (la nota di OpenStreetMap) si apre nel browser, mai dentro l'app.
                if ("https".equals(r.getUrl().getScheme())) open(new Intent(Intent.ACTION_VIEW, r.getUrl()));
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(), "app");
        web.loadUrl(PAGE);
        FrameLayout root = new FrameLayout(this);
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (Build.VERSION.SDK_INT >= 35) {
            // Da Android 15 la finestra va sotto le barre di sistema: qui si lascia lo spazio alle barre e alla tastiera.
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets b = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(b.left, b.top, b.right, b.bottom);
                return WindowInsets.CONSUMED;
            });
            getWindow().setNavigationBarContrastEnforced(false);
        }
        setContentView(root);
        applyChrome();
        Store.listen(this::changed);
        Car.listen(this::changed);
        Update.listen(this::changed);
        Car.resume(this);
        Channels.create(this);
        UpdateJob.schedule(this);
    }

    /** Il riquadro con i colori della mappa scura: chiaro e scuro scambiati, tinte uguali. Gira sui thread delle richieste. */
    private static byte[] darkTile(byte[] png) {
        android.graphics.Bitmap in = android.graphics.BitmapFactory.decodeByteArray(png, 0, png.length);
        if (in == null) return png;
        android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(in.getWidth(), in.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Paint p = new android.graphics.Paint();
        p.setColorFilter(new android.graphics.ColorMatrixColorFilter(Tiles.NIGHT));
        new android.graphics.Canvas(out).drawBitmap(in, null, new android.graphics.Rect(0, 0, in.getWidth(), in.getHeight()), p);
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream(1 << 16);
        out.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, b);
        in.recycle();
        out.recycle();
        return b.toByteArray();
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyChrome();
        web.evaluateJavascript("window.themeChanged && themeChanged()", null);
        Store.refresh(this, false, null);
        Car.refreshFromApp(this);
        Car.weather(this);
        Update.check(this, false, null);
        changed(); // il permesso delle notifiche può essere cambiato nelle impostazioni
        if ("gps".equals(settings.placeKind()) && allowed()) locate(300);
    }

    @Override
    protected void onStart() {
        super.onStart();
        Live.show(this);
    }

    @Override
    protected void onStop() {
        super.onStop();
        Live.hide();
        Voice.stop();
        Widget.draw(this, null); // impostazioni, preferiti o dati possono essere cambiati
    }

    @Override
    protected void onDestroy() {
        Store.listen(null);
        Car.listen(null);
        Update.listen(null);
        stopLocating();
        files.shutdown();
        lookups.shutdownNow();
        web.destroy();
        super.onDestroy();
    }

    /** Dati, posizione o impostazioni cambiati: la pagina rilegge tutto. */
    private void changed() {
        main.post(() -> {
            if (!isDestroyed()) web.evaluateJavascript("window.changed && changed()", null);
        });
    }

    // ---- Tasto Indietro: con una finestra aperta nella pagina la chiude, altrimenti esce

    private void dialogState(boolean open) {
        if (dialog == open) return;
        dialog = open;
        if (Build.VERSION.SDK_INT >= 33) backCallback = Back33.set(this, open, backCallback);
    }

    private void closeDialog() {
        web.evaluateJavascript("window.closeDialog && closeDialog()", null);
    }

    private static final class Back33 {
        static Object set(MainActivity a, boolean open, Object old) {
            android.window.OnBackInvokedDispatcher d = a.getOnBackInvokedDispatcher();
            if (old != null) d.unregisterOnBackInvokedCallback((android.window.OnBackInvokedCallback) old);
            if (!open) return null;
            android.window.OnBackInvokedCallback c = a::closeDialog;
            d.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, c);
            return c;
        }
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (dialog) closeDialog();
        else super.onBackPressed();
    }

    // ---- Posizione: solo quando serve e solo mentre l'app è aperta; resta sul telefono

    private boolean allowed() {
        return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private final LocationListener listener = new LocationListener() {
        @Override
        public void onLocationChanged(Location l) {
            found(l);
        }

        // Su Android 10 questi metodi non hanno un corpo predefinito.
        @Override
        public void onProviderEnabled(String provider) {
        }

        @Override
        public void onProviderDisabled(String provider) {
        }

        @Override
        public void onStatusChanged(String provider, int status, Bundle extras) {
        }
    };
    private final Runnable timeout = () -> {
        Location l = fallback;
        if (l != null) {
            found(l);
            return;
        }
        stopLocating();
        locationError = "timeout";
        changed();
    };

    /** Una posizione nota da meno di maxAgeSeconds va già bene; altrimenti se ne aspetta una nuova. */
    @SuppressLint("MissingPermission")
    private void locate(int maxAgeSeconds) {
        if (locating) return;
        LocationManager m = getSystemService(LocationManager.class);
        Location last = null;
        boolean any = false;
        locationError = "";
        if (m != null) {
            for (String p : m.getProviders(true)) {
                if (LocationManager.PASSIVE_PROVIDER.equals(p)) continue;
                try {
                    Location l = m.getLastKnownLocation(p);
                    if (l != null && (last == null || l.getElapsedRealtimeNanos() > last.getElapsedRealtimeNanos())) last = l;
                    m.requestLocationUpdates(p, 0, 0, listener, Looper.getMainLooper());
                    any = true;
                } catch (SecurityException | IllegalArgumentException e) {
                    // il GPS chiede la posizione precisa: senza quel permesso si usano gli altri
                }
            }
        }
        if (!any) {
            locationError = "off";
        } else {
            locating = true;
            main.postDelayed(timeout, 25_000);
            long age = last == null ? Long.MAX_VALUE : android.os.SystemClock.elapsedRealtimeNanos() - last.getElapsedRealtimeNanos();
            fallback = age < 10 * 60_000_000_000L ? last : null;
            if (age < maxAgeSeconds * 1_000_000_000L) {
                found(last);
                return;
            }
        }
        changed();
    }

    private void found(Location l) {
        stopLocating();
        locationError = "";
        fixes++;
        settings.place("gps", "", l.getLatitude(), l.getLongitude());
        changed();
    }

    private void stopLocating() {
        locating = false;
        main.removeCallbacks(timeout);
        LocationManager m = getSystemService(LocationManager.class);
        if (m != null) m.removeUpdates(listener);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == 2) {
            changed();
            return;
        }
        if (allowed()) {
            locate(30);
        } else {
            locationError = "denied";
            changed();
        }
    }

    /** Da Android 13 le notifiche vanno chieste. */
    private void askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2);
    }

    /** Il file con la voce dell'auto, scelto dall'utente. */
    private static final int VOICE_FILE = 3;
    /** Com'è andato l'ultimo caricamento: "ok", "bad" o vuoto. */
    private volatile String voiceResult = "";

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        Uri u = code == VOICE_FILE && result == RESULT_OK && data != null ? data.getData() : null;
        if (u == null) return;
        files.execute(() -> {
            boolean ok = false;
            try (java.io.InputStream in = getContentResolver().openInputStream(u)) {
                ok = in != null && Voice.load(this, in);
            } catch (IOException | RuntimeException e) {
                // file non più disponibile: si dice nella pagina
            }
            voiceResult = ok ? "ok" : "bad";
            changed();
        });
    }

    private void open(Intent i) {
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            // nessuna app per aprirlo
        }
    }

    // ---- Quello che la pagina può chiedere

    private final class Bridge {
        private String orEmpty(Answer a) {
            Prices db = Store.db;
            try {
                Object o = db == null ? null : a.from(db);
                return o == null ? "" : o.toString();
            } catch (JSONException e) {
                return "";
            }
        }

        @JavascriptInterface
        public String state() {
            Prices db = Store.db;
            try {
                JSONObject o = new JSONObject().put("fuel", settings.fuel()).put("mode", settings.mode()).put("radius", settings.radius())
                        .put("tank", settings.tank()).put("place", settings.placeKind()).put("placeName", settings.placeName())
                        .put("favorites", new JSONArray(settings.favorites())).put("byHand", settings.favoriteOrder() != null).put("locating", locating).put("fixes", fixes).put("locationError", locationError)
                        .put("busy", Store.busy).put("error", Store.error).put("checked", Store.checked(MainActivity.this))
                        .put("ready", db != null)
                        .put("version", getPackageManager().getPackageInfo(getPackageName(), 0).versionName);
                if (!Double.isNaN(settings.lat())) o.put("lat", settings.lat()).put("lon", settings.lon());
                if (db != null) o.put("date", db.date).put("stations", db.stations.size());
                return o.toString();
            } catch (JSONException | PackageManager.NameNotFoundException e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public boolean set(String key, String value) {
            boolean ok = settings.set(key, value);
            if (ok && "scene".equals(key)) Car.weather(MainActivity.this);
            return ok;
        }

        @JavascriptInterface
        public String near(String sort) {
            if (Double.isNaN(settings.lat())) return "";
            return orEmpty(db -> Engine.near(db, settings.fuel(), settings.mode(), settings.lat(), settings.lon(), settings.radius(), sort, 50));
        }

        @JavascriptInterface
        public String box(double south, double west, double north, double east) {
            return orEmpty(db -> Engine.box(db, settings.fuel(), settings.mode(), south, west, north, east, settings.favorites(), 250));
        }

        /** La risposta arriva a showFound() nella pagina; se nel frattempo si è scritto altro, questa ricerca si salta. */
        @JavascriptInterface
        public void search(String q) {
            String text = q == null ? "" : q;
            wanted = text;
            lookups.execute(() -> {
                if (!text.equals(wanted)) return;
                String json = orEmpty(db -> Engine.search(db, text, settings.fuel(), settings.mode(), settings.lat(), settings.lon()));
                String answer = "window.showFound && showFound(" + JSONObject.quote(text) + "," + (json.isEmpty() ? "null" : json) + ")";
                main.post(() -> {
                    if (!isDestroyed() && text.equals(wanted)) web.evaluateJavascript(answer, null);
                });
            });
        }

        @JavascriptInterface
        public String favorites() {
            return orEmpty(db -> Engine.ordered(Engine.pick(db, settings.favorites(), settings.fuel(), settings.mode(), settings.lat(), settings.lon()), settings.favoriteOrder()));
        }

        @JavascriptInterface
        public String station(int id) {
            return orEmpty(db -> Engine.station(db, id, settings.lat(), settings.lon()));
        }

        @JavascriptInterface
        public String averages() {
            return orEmpty(db -> Engine.averages(db, settings.fuel(), settings.mode()));
        }

        /** Storico di un distributore, o media d'Italia con id 0; la risposta arriva a showHistory() nella pagina (sono molti file da leggere). */
        @JavascriptInterface
        public void loadHistory(int id) {
            String fuel = settings.fuel(), mode = settings.mode();
            files.execute(() -> {
                String json;
                try {
                    json = History.read(Store.history(MainActivity.this), id, fuel, mode).toString();
                } catch (JSONException e) {
                    json = "[]";
                }
                String answer = "window.showHistory && showHistory(" + id + "," + JSONObject.quote(fuel + "/" + mode) + "," + json + ")";
                main.post(() -> {
                    if (!isDestroyed()) web.evaluateJavascript(answer, null);
                });
            });
        }

        @JavascriptInterface
        public boolean toggleFavorite(int id) {
            return settings.toggleFavorite(id);
        }

        @JavascriptInterface
        public boolean orderFavorites(String ids) {
            return settings.orderFavorites(ids);
        }

        /** Il colpetto quando una riga si stacca per essere trascinata. */
        @JavascriptInterface
        public void bump() {
            main.post(() -> web.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS));
        }

        /** Lo scatto di un cursore della pagina, un po' più forte ai due estremi. */
        @JavascriptInterface
        public void tick(boolean end) {
            main.post(() -> web.performHapticFeedback(end ? android.view.HapticFeedbackConstants.CONTEXT_CLICK : android.view.HapticFeedbackConstants.CLOCK_TICK));
        }

        @JavascriptInterface
        public void setTown(String name, double lat, double lon) {
            if (name == null || Double.isNaN(lat) || Double.isNaN(lon)) return;
            settings.place("town", name, lat, lon);
            locationError = "";
            main.post(MainActivity.this::stopLocating);
        }

        /** Usa la posizione del telefono; se il permesso manca lo chiede (se Android non lo chiede più, la pagina propone le impostazioni). */
        @JavascriptInterface
        public void useGps() {
            main.post(() -> {
                if (allowed()) locate(30);
                else requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION}, 1);
            });
        }

        @JavascriptInterface
        public void openSettings() {
            open("off".equals(locationError) ? new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                    : new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)));
        }

        /** Aggiornamento manuale: controlla subito. */
        @JavascriptInterface
        public void refresh() {
            Store.refresh(MainActivity.this, true, null);
        }

        /** Pagina principale trascinata verso il basso: controlla prezzi e auto (questa al massimo ogni mezz'ora). */
        @JavascriptInterface
        public void pull() {
            Store.refresh(MainActivity.this, true, null);
            Car.refreshFromApp(MainActivity.this);
            Car.weather(MainActivity.this);
        }

        /** Apre l'app di mappe scelta dall'utente. */
        @JavascriptInterface
        public void navigate(int id) {
            Prices db = Store.db;
            Prices.Station s = db == null ? null : db.stations.get(id);
            if (s == null) return;
            Navigator.go(MainActivity.this, s.lat, s.lon, Double.isNaN(s.lat) ? s.address + ", " + s.town + " " + s.prov : s.brand);
        }

        /** App di navigazione trovate sul telefono e quella scelta. */
        @JavascriptInterface
        public String navApps() {
            try {
                return new JSONObject().put("apps", Navigator.apps(MainActivity.this)).put("chosen", settings.nav()).toString();
            } catch (JSONException | RuntimeException e) {
                return "{}";
            }
        }

        // ---- Auto (BMW CarData)

        @JavascriptInterface
        public String car() {
            try {
                return Car.state(MainActivity.this).toString();
            } catch (JSONException e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public void carConnect(String client) {
            Car.connect(MainActivity.this, client == null ? "" : client);
            main.post(MainActivity.this::askNotifications);
        }

        /** L'app My BMW, per i comandi che CarData non permette; se non c'è, la sua pagina sul Play Store. */
        @JavascriptInterface
        public void myBmw() {
            for (String p : new String[]{"de.bmw.connected.mobile20.row", "de.bmw.connected.mobile20.na"}) {
                Intent i = getPackageManager().getLaunchIntentForPackage(p);
                if (i == null) continue;
                try {
                    startActivity(i);
                    return;
                } catch (RuntimeException e) {
                    // disattivata: si prova l'altra o il Play Store
                }
            }
            open(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=de.bmw.connected.mobile20.row")));
        }

        /** Indicazioni per tornare all'auto. */
        @JavascriptInterface
        public void carGo() {
            try {
                JSONObject c = Car.state(MainActivity.this);
                if (c.has("lat") && c.has("lon")) Navigator.go(MainActivity.this, c.getDouble("lat"), c.getDouble("lon"), "BMW");
            } catch (JSONException e) {
                // posizione non disponibile
            }
        }

        /** Apre nel browser la pagina di BMW dove confermare il codice (l'indirizzo lo controlla Java). */
        @JavascriptInterface
        public void carOpen() {
            String u = Car.url(MainActivity.this);
            if (u != null) open(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
        }

        @JavascriptInterface
        public void carCancel() {
            Car.cancel(MainActivity.this);
        }

        @JavascriptInterface
        public void carDisconnect() {
            Car.disconnect(MainActivity.this);
        }

        @JavascriptInterface
        public void carRefresh() {
            Car.refreshNow(MainActivity.this);
        }

        @JavascriptInterface
        public void carLive(boolean on) {
            if (on) Car.askLive(MainActivity.this);
            else Car.stopLive(MainActivity.this);
        }

        @JavascriptInterface
        public void carLook() {
            Car.look(MainActivity.this);
        }

        @JavascriptInterface
        public void carFuel(String fuel) {
            Car.setFuel(MainActivity.this, fuel);
        }

        @JavascriptInterface
        public void horn() {
            Horn.play(MainActivity.this, settings.hornVolume());
        }

        /** L'auto parla: falso se il telefono è in silenzioso o non c'è niente da dire. */
        @JavascriptInterface
        public boolean voiceSpeak() {
            return Voice.speak(MainActivity.this, settings.talkVolume());
        }

        @JavascriptInterface
        public void voiceStop() {
            Voice.stop();
        }

        @JavascriptInterface
        public void voiceLoad() {
            voiceResult = "";
            main.post(() -> {
                try {
                    // Alcuni telefoni non riconoscono il tipo dei .zip: si sceglie tra tutti i file e si controlla dopo.
                    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), VOICE_FILE);
                } catch (RuntimeException e) {
                    voiceResult = "bad";
                    changed();
                }
            });
        }

        @JavascriptInterface
        public void voiceRemove() {
            voiceResult = "";
            Voice.remove(MainActivity.this);
        }

        @JavascriptInterface
        public String voiceResult() {
            return voiceResult;
        }

        @JavascriptInterface
        public void carNotify(boolean on) {
            Car.setNotify(MainActivity.this, on);
            if (on) main.post(MainActivity.this::askNotifications);
        }

        /** Rifornimenti, consumo, scadenze. */
        @JavascriptInterface
        public String journal() {
            try {
                return Car.journal(MainActivity.this).toString();
            } catch (JSONException e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public boolean editFill(int id, String date, double litres, double price, String station) {
            return litres > 0 && Car.editFill(MainActivity.this, id, date, litres, price, station);
        }

        @JavascriptInterface
        public boolean deleteFill(int id) {
            return Car.editFill(MainActivity.this, id, "", 0, 0, "");
        }

        @JavascriptInterface
        public void setInspection(String month) {
            Car.setInspection(MainActivity.this, month);
        }

        @JavascriptInterface
        public void dueNotify(boolean on) {
            Car.setDueNotify(MainActivity.this, on);
            if (on) main.post(MainActivity.this::askNotifications);
        }

        // ---- Aggiornamento in app

        @JavascriptInterface
        public String update() {
            try {
                return Update.state(MainActivity.this).toString();
            } catch (JSONException e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public void updateCheck() {
            Update.check(MainActivity.this, true, null);
        }

        @JavascriptInterface
        public void updateInstall() {
            Update.install(MainActivity.this);
        }

        @JavascriptInterface
        public void updateHide() {
            Update.hide(MainActivity.this);
        }

        @JavascriptInterface
        public void updatePage() {
            open(new Intent(Intent.ACTION_VIEW, Uri.parse(Update.PAGE)));
        }

        @JavascriptInterface
        public boolean canPin() {
            return Widget.canPin(MainActivity.this);
        }

        @JavascriptInterface
        public int getOpacity() {
            return Widget.opacity(MainActivity.this);
        }

        @JavascriptInterface
        public void setOpacity(int percent) {
            Widget.setOpacity(MainActivity.this, percent);
        }

        @JavascriptInterface
        public void pinWidget() {
            main.post(() -> Widget.pin(MainActivity.this));
        }

        @JavascriptInterface
        public void carTest() {
            Car.test(MainActivity.this);
        }

        @JavascriptInterface
        public void notificationSettings() {
            open(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }

        @JavascriptInterface
        public void openSource() {
            open(new Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE)));
        }

        @JavascriptInterface
        public void dialogOpen(boolean open) {
            main.post(() -> dialogState(open));
        }

        @JavascriptInterface
        public String getLang() {
            return Lang.get(MainActivity.this);
        }

        @JavascriptInterface
        public String getLangPref() {
            return Lang.pref(MainActivity.this);
        }

        /** Cambia lingua e ricarica la pagina, riaprendo Dettagli. */
        @JavascriptInterface
        public void setLang(String lang) {
            if (!Lang.set(MainActivity.this, lang)) return;
            Channels.create(MainActivity.this);
            main.post(() -> web.loadUrl(PAGE + "?v=" + System.nanoTime() + "#dettagli"));
        }

        @JavascriptInterface
        public String getTheme() {
            return Theme.get(MainActivity.this);
        }

        @JavascriptInterface
        public void setTheme(String theme) {
            if (theme == null || !Theme.valid(theme)) return;
            Theme.set(MainActivity.this, theme);
            main.post(MainActivity.this::applyChrome);
        }

        @JavascriptInterface
        public boolean isNight() {
            return Theme.night(MainActivity.this);
        }

        @JavascriptInterface
        public boolean dynamicSupported() {
            return Build.VERSION.SDK_INT >= DynamicColors.MIN_SDK;
        }

        @JavascriptInterface
        public String getDynamicColors() {
            DynamicColors.Result r = Theme.dynamic(MainActivity.this, Theme.systemNight(MainActivity.this));
            return r == null ? "" : r.json();
        }
    }

    private interface Answer {
        Object from(Prices db) throws JSONException;
    }

    // ---- Tema (come in Voltly)

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        applyChrome();
        web.evaluateJavascript("window.themeChanged && themeChanged()", null);
    }

    private void applyChrome() {
        boolean night = Theme.night(this);
        int bg = night ? Theme.BG_DARK : Theme.BG_LIGHT;
        if ("dynamic".equals(Theme.get(this))) {
            // Dinamico: stesso sfondo della pagina; senza colori di sistema resta chiaro o scuro di Android (già impostato sopra).
            DynamicColors.Result r = Theme.dynamic(MainActivity.this, Theme.systemNight(MainActivity.this));
            if (r != null) {
                night = r.night;
                bg = r.bg;
            }
        }
        Window w = getWindow();
        w.setBackgroundDrawable(new ColorDrawable(bg));
        w.setStatusBarColor(bg);
        w.setNavigationBarColor(bg);
        if (web != null) web.setBackgroundColor(bg);
        // Icone delle barre scure su sfondo chiaro e viceversa.
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(night ? 0 : light, light);
            }
        } else {
            View d = w.getDecorView();
            int light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            d.setSystemUiVisibility(night ? d.getSystemUiVisibility() & ~light : d.getSystemUiVisibility() | light);
        }
    }
}
