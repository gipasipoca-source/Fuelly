package it.valori.fuelly;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Client del servizio ufficiale BMW CarData (OAuth 2.0 "device code" con PKCE, poi API REST in sola lettura).
 * Tutto lo stato (Client ID, chiavi di accesso, telaio, ultime letture) sta in un JSON che il chiamante salva sul telefono.
 * Senza Android: si prova con un server finto nei test.
 */
final class CarData {
    static final String AUTH = "https://customer.bmwgroup.com", API = "https://api-cardata.bmwgroup.com";
    private static final String FUEL = "vehicle.drivetrain.fuelSystem.remainingFuel", LEVEL = "vehicle.drivetrain.fuelSystem.level",
            RANGE = "vehicle.drivetrain.lastRemainingRange", ODO = "vehicle.vehicle.travelledDistance",
            LAT = "vehicle.cabin.infotainment.navigation.currentLocation.latitude", LON = "vehicle.cabin.infotainment.navigation.currentLocation.longitude";
    static final String CBS = "vehicle.status.conditionBasedServices", SERVICE = "vehicle.status.serviceDistance.next",
            LEGAL = "vehicle.status.serviceTime.inspectionDateLegal", LIFE = "vehicle.drivetrain.fuelSystem.consumptionOverLifeTime.overall.";
    /** Dati letti una volta al giorno, in un elenco a parte: se BMW ne rifiuta uno, respinge tutto l'elenco, e litri e autonomia non devono fermarsi. */
    static final String[] EXTRA = {SERVICE, LEGAL, LIFE + "fuel", LIFE + "referenceDistance", CBS};
    static final String[] MAIN = {FUEL, LEVEL, RANGE, ODO, LAT, LON};
    /** Cosa può restare aperto: nome usato da Fuelly e dato di BMW. */
    static final String[][] OPENINGS = {
            {"door_fl", "vehicle.cabin.door.row1.driver.isOpen"}, {"door_fr", "vehicle.cabin.door.row1.passenger.isOpen"},
            {"door_rl", "vehicle.cabin.door.row2.driver.isOpen"}, {"door_rr", "vehicle.cabin.door.row2.passenger.isOpen"},
            {"hood", "vehicle.body.hood.isOpen"}, {"trunk", "vehicle.body.trunk.isOpen"},
            {"window_fl", "vehicle.cabin.window.row1.driver.status"}, {"window_fr", "vehicle.cabin.window.row1.passenger.status"},
            {"window_rl", "vehicle.cabin.window.row2.driver.status"}, {"window_rr", "vehicle.cabin.window.row2.passenger.status"},
            {"sunroof", "vehicle.cabin.sunroof.overallStatus"}};
    /** Le stesse cose con i nomi che BMW offre per il tempo reale: posizione in percentuale (0 chiusa) e portellone in due parti. */
    static final String[][] PARTS = {
            {"door_fl", "vehicle.cabin.door.row1.driver.position"}, {"door_fr", "vehicle.cabin.door.row1.passenger.position"},
            {"door_rl", "vehicle.cabin.door.row2.driver.position"}, {"door_rr", "vehicle.cabin.door.row2.passenger.position"},
            {"trunk", "vehicle.body.trunk.upper.door.isOpen"}, {"trunk", "vehicle.body.trunk.left.door.isOpen"},
            {"sunroof", "vehicle.cabin.sunroof.relativePosition"}};
    /** Luci accese: in un elenco a parte, perché se BMW rifiutasse questo dato porte e finestrini devono continuare ad arrivare. */
    static final String LIGHTS = "vehicle.body.lights.isRunningOn";
    // Il nome del contenitore resta quello vecchio: con un altro andrebbe creato di nuovo.
    private static final String CONTAINER = "Fuelly", PURPOSE = "Fuel level and position v2", WITH_OPENINGS = "Fuel level, position and openings v1", WITH_LIGHTS = "Fuel level, position, openings and lights v1";
    /** BMW ammette 50 richieste al giorno per account: ci si ferma prima. */
    static final int DAILY = 45;
    /** Oltre alle letture di ogni ora: scadenze, foto, le due con i prezzi e un po' di margine. */
    private static final int RESERVED = 5;
    private static final int LOG = 60;

    /** why: "network", "bmw" (con il codice HTTP), "client", "denied", "code", "expired", "access", "limit", "nocar", "nofuel". */
    static final class Failure extends Exception {
        final String why;
        final int http;

        Failure(String why, int http) {
            super(why);
            this.why = why;
            this.http = http;
        }
    }

    private final String auth, api;
    final JSONObject s;

    CarData(String auth, String api, JSONObject state) {
        this.auth = auth;
        this.api = api;
        this.s = state;
    }

    boolean linked() {
        return s.has("refresh");
    }

    /** Vero se si aspetta che l'utente confermi il codice sul sito BMW. */
    boolean pending(long now) {
        return s.has("device") && now < s.optLong("until");
    }

    static boolean validClient(String id) {
        return id != null && id.matches("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");
    }

    // ---- Collegamento

    /** Chiede a BMW il codice da confermare: poi in "code" e "url" c'è quello da mostrare. */
    void start(String client, long now) throws Failure, JSONException {
        start(client, now, false);
    }

    /** Con live chiede anche il permesso di ascoltare l'auto in tempo reale: BMW lo dà solo se sul suo sito lo Streaming è acceso. */
    void start(String client, long now, boolean live) throws Failure, JSONException {
        if (!validClient(client)) throw new Failure("client", 0);
        byte[] r = new byte[48];
        new SecureRandom().nextBytes(r);
        String verifier = b64(r), challenge;
        try {
            challenge = b64(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
        Reply a = send("POST", auth + "/gcdm/oauth/device/code", null, form("client_id", client, "response_type", "device_code",
                "scope", "authenticate_user openid cardata:api:read" + (live ? " cardata:streaming:read" : ""), "code_challenge", challenge, "code_challenge_method", "S256"), false);
        if (a.code != 200) throw new Failure(a.code == 400 || a.code == 401 || a.code == 403 ? live ? "live" : "client" : "bmw", a.code);
        JSONObject o = a.object();
        String page = o.optString("verification_uri_complete", o.optString("verification_uri"));
        if (!trusted(page) || o.optString("device_code").isEmpty()) throw new Failure("bmw", a.code);
        s.put("client", client).put("verifier", verifier).put("device", o.getString("device_code")).put("code", o.optString("user_code"))
                .put("url", page).put("interval", Math.max(5, o.optInt("interval", 5))).put("until", now + o.optLong("expires_in", 300) * 1000).put("wantLive", live);
    }

    /** Nel browser si apre solo una pagina sicura di BMW. */
    static boolean trusted(String url) {
        try {
            java.net.URI u = new java.net.URI(url);
            String h = u.getHost();
            return "https".equals(u.getScheme()) && h != null && u.getUserInfo() == null
                    && h.matches("([a-z0-9-]+\\.)*(bmwgroup\\.com|bmw\\.[a-z]{2,3}|bmw\\.co\\.uk)");
        } catch (java.net.URISyntaxException e) {
            return false;
        }
    }

    /** Una sola domanda a BMW: confermato? Falso se bisogna ancora aspettare "interval" secondi. */
    boolean poll(long now) throws Failure, JSONException {
        if (!pending(now)) {
            cancel();
            throw new Failure("code", 0);
        }
        Reply a = send("POST", auth + "/gcdm/oauth/token", null, form("client_id", s.getString("client"), "device_code", s.getString("device"),
                "grant_type", "urn:ietf:params:oauth:grant-type:device_code", "code_verifier", s.getString("verifier")), false);
        if (a.code == 200) {
            boolean live = s.optBoolean("wantLive");
            cancel();
            tokens(a.object(), now);
            if (live && s.has("gcid") && s.has("id")) s.put("live", true);
            else silence();
            return true;
        }
        switch (a.error()) {
            case "authorization_pending":
                return false;
            case "slow_down":
                s.put("interval", s.optInt("interval", 5) + 5);
                return false;
            case "expired_token":
                cancel();
                throw new Failure("code", a.code);
            case "access_denied":
                cancel();
                throw new Failure("denied", a.code);
            default:
                if (a.code >= 500 || a.code == 429) return false; // guasto passeggero: si riprova finché il codice vale
                cancel();
                throw new Failure("bmw", a.code);
        }
    }

    /** Dimentica il codice in attesa. */
    void cancel() {
        for (String k : new String[]{"device", "verifier", "code", "url", "interval", "until", "wantLive"}) s.remove(k);
    }

    /** Spegne il tempo reale: le letture normali continuano. */
    void silence() {
        for (String k : new String[]{"live", "gcid", "id", "idUntil"}) s.remove(k);
    }

    /** Per ascoltare l'auto: nome, chiave (dura circa un'ora) e telaio. Null se il tempo reale non è attivo. */
    String[] liveKeys(long now, boolean renew) throws Failure, JSONException {
        if (!linked() || !s.optBoolean("live") || !s.has("vin")) return null;
        if (renew || now > s.optLong("idUntil") - 300_000) access(now, true);
        if (now > s.optLong("idUntil") - 60_000) throw new Failure("live", 0);
        return new String[]{s.getString("gcid"), s.getString("id"), s.getString("vin")};
    }

    private void tokens(JSONObject o, long now) throws Failure, JSONException {
        String access = o.optString("access_token"), refresh = o.optString("refresh_token", s.optString("refresh"));
        if (access.isEmpty() || refresh.isEmpty()) throw new Failure("bmw", 200);
        s.put("access", access).put("refresh", refresh).put("accessUntil", now + o.optLong("expires_in", 3600) * 1000);
        if (!o.optString("id_token").isEmpty()) s.put("id", o.getString("id_token")).put("idUntil", now + o.optLong("expires_in", 3600) * 1000);
        if (!o.optString("gcid").isEmpty()) s.put("gcid", o.getString("gcid"));
    }

    private String access(long now, boolean renew) throws Failure, JSONException {
        if (!linked()) throw new Failure("expired", 0);
        if (renew || now > s.optLong("accessUntil") - 60_000) {
            Reply a = send("POST", auth + "/gcdm/oauth/token", null,
                    form("grant_type", "refresh_token", "refresh_token", s.getString("refresh"), "client_id", s.getString("client")), false);
            if (a.code == 400 || a.code == 401 || a.code == 403) {
                // La chiave vale due settimane dall'ultimo uso: scaduta o revocata, bisogna ricollegare l'auto.
                s.remove("refresh");
                s.remove("access");
                throw new Failure("expired", a.code);
            }
            if (a.code != 200) throw new Failure("bmw", a.code);
            tokens(a.object(), now);
        }
        return s.getString("access");
    }

    // ---- Lettura dell'auto

    /** Legge litri, livello, autonomia e chilometri. La prima volta trova anche l'auto e prepara l'elenco dei dati da chiedere. */
    void read(long now, double tank) throws Failure, JSONException {
        // Una sola richiesta per tutto. Se BMW respinge l'elenco con porte e finestrini si torna a quello di prima, e si riprova dopo tre giorni.
        boolean openings = now >= s.optLong("openingsFrom");
        String key = openings ? "containerOpen" : "container";
        if (openings && now >= s.optLong("lightsFrom")) {
            try {
                read(now, tank, "containerLights", true);
                return;
            } catch (Failure f) {
                if (f.http != 400) throw f;
                s.remove("containerLights");
                s.remove("lights");
                s.put("lightsFrom", now + 3 * 86_400_000L);
            }
        }
        try {
            read(now, tank, key, openings);
        } catch (Failure f) {
            if (!openings || f.http != 400) throw f;
            s.remove("containerOpen");
            s.put("openingsFrom", now + 3 * 86_400_000L);
            s.remove("open");
            s.remove("openSeen");
            s.remove("lights");
            read(now, tank, "container", false);
        }
    }

    private void read(long now, double tank, String key, boolean openings) throws Failure, JSONException {
        if (!s.has("vin") || !s.has(key)) {
            if (!s.has(key)) s.put(key, key.equals("containerLights") ? container(now, WITH_LIGHTS, watched()) : openings ? container(now, WITH_OPENINGS, withOpenings()) : container(now, PURPOSE, MAIN));
            if (s.has("vin")) {
                fetch(now, s.getString("vin"), tank, key, openings);
                return;
            }
            Failure last = new Failure("nocar", 0);
            for (String vin : cars(now)) {
                try {
                    fetch(now, vin, tank, key, openings);
                    s.put("vin", vin);
                    return;
                } catch (Failure f) {
                    if (!"nofuel".equals(f.why)) throw f;
                    last = f;
                }
            }
            throw last;
        }
        try {
            fetch(now, s.getString("vin"), tank, key, openings);
        } catch (Failure f) {
            if (openings && f.http == 400) throw f;
            // Auto cambiata o elenco cancellato dal portale: la prossima volta si ricomincia da capo.
            if (f.http == 404 || f.http == 400) {
                s.remove("vin");
                s.remove(key);
            }
            throw f;
        }
    }

    private List<String> cars(long now) throws Failure, JSONException {
        String body = call(now, "GET", "/customers/vehicles/mappings", null).body;
        JSONArray list;
        if (body.trim().startsWith("[")) {
            list = new JSONArray(body);
        } else {
            JSONObject o = new JSONObject(body);
            list = o.optJSONArray("mappings");
            if (list == null) list = new JSONArray().put(o);
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            // I dati li può leggere solo l'utente principale dell'auto.
            if (o != null && "PRIMARY".equals(o.optString("mappingType", "PRIMARY")) && o.optString("vin").matches("[A-HJ-NPR-Z0-9]{17}") && out.size() < 4)
                out.add(o.getString("vin"));
        }
        return out;
    }

    /**
     * Tagliando, revisione e consumo da sempre: una richiesta al giorno. A ottobre 2026 per una settimana BMW ha respinto ogni elenco
     * con l'elenco degli interventi (CBS): se succede si riprova senza, e con tutto dopo due settimane.
     */
    void readExtra(long now) throws Failure, JSONException {
        if (!s.has("vin")) return;
        for (int attempt = 0; attempt < 2; attempt++) {
            boolean plain = now < s.optLong("plainUntil");
            String key = plain ? "extraPlain" : "extraFull";
            try {
                if (!s.has(key)) s.put(key, container(now, plain ? "Service and consumption v1" : "Service details and consumption v1", plain ? java.util.Arrays.copyOf(EXTRA, EXTRA.length - 1) : EXTRA));
                JSONObject d = call(now, "GET", "/customers/vehicles/" + s.getString("vin") + "/telematicData?containerId=" + s.getString(key), null).object().optJSONObject("telematicData");
                JSONObject out = new JSONObject();
                for (String k : EXTRA) {
                    JSONObject o = d == null ? null : d.optJSONObject(k);
                    if (o == null || o.isNull("value") || o.get("value").toString().trim().isEmpty()) continue;
                    String v = o.get("value").toString();
                    if (v.length() < 20_000) out.put(k, new JSONObject().put("v", v).put("u", o.isNull("unit") ? "" : o.optString("unit")).put("t", time(d, k)));
                }
                s.put("extra", out).put("extraAt", now);
                return;
            } catch (Failure f) {
                if ("network".equals(f.why)) throw f;
                s.put("extraAt", now); // comunque non più di una volta al giorno
                if (f.http != 400 && f.http != 404) throw f;
                s.remove(key);
                if (f.http == 400 && !plain) s.put("plainUntil", now + 14 * 86_400_000L);
            }
        }
    }

    private static String[] withOpenings() {
        List<String> all = new ArrayList<>(java.util.Arrays.asList(MAIN));
        for (String[] o : OPENINGS) all.add(o[1]);
        return all.toArray(new String[0]);
    }

    private static String[] watched() {
        String[] all = java.util.Arrays.copyOf(withOpenings(), withOpenings().length + 1);
        all[all.length - 1] = LIGHTS;
        return all;
    }

    /** Tutto quello che si capisce di un messaggio in tempo reale. */
    private static List<String> streamed() {
        List<String> all = new ArrayList<>(java.util.Arrays.asList(watched()));
        for (String[] p : PARTS) all.add(p[1]);
        return all;
    }

    private String container(long now, String purpose, String[] keys) throws Failure, JSONException {
        JSONArray list = call(now, "GET", "/customers/containers", null).object().optJSONArray("containers");
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o != null && "ACTIVE".equals(o.optString("state")) && CONTAINER.equals(o.optString("name")) && purpose.equals(o.optString("purpose")))
                return id(o);
        }
        return id(call(now, "POST", "/customers/containers", new JSONObject().put("name", CONTAINER).put("purpose", purpose)
                .put("technicalDescriptors", new JSONArray(java.util.Arrays.asList(keys))).toString()).object());
    }

    private static String id(JSONObject o) throws Failure {
        String id = o.optString("containerId");
        if (!id.matches("[A-Za-z0-9_-]+")) throw new Failure("bmw", 200);
        return id;
    }

    private void fetch(long now, String vin, double tank, String container, boolean openings) throws Failure, JSONException {
        JSONObject d = call(now, "GET", "/customers/vehicles/" + vin + "/telematicData?containerId=" + s.getString(container), null)
                .object().optJSONObject("telematicData");
        if (d != null) s.put("raw", d = newest(d, s.optJSONObject("raw")));
        s.put("read", now);
        apply(d, now, tank, openings);
    }

    /** Un messaggio in tempo reale: porta solo quello che è cambiato. Vero se c'era qualcosa di nuovo che interessa. */
    boolean live(String message, long now, double tank) throws JSONException {
        JSONObject m = new JSONObject(message), news = m.optJSONObject("data"), raw = s.optJSONObject("raw");
        if (!linked() || news == null || raw == null || !s.optString("vin").equals(m.optString("vin"))) return false;
        boolean fresh = false, openings = s.has("open");
        for (String k : streamed()) {
            JSONObject o = news.optJSONObject(k);
            if (o == null || o.isNull("value") || Diary.time(time(news, k), 0) < Diary.time(time(raw, k), 0)) continue;
            raw.put(k, o);
            fresh = true;
            openings |= !java.util.Arrays.asList(MAIN).contains(k);
        }
        if (!fresh) return false;
        try {
            apply(raw, now, tank, openings);
        } catch (Failure e) {
            return false; // senza carburante: lo dirà la prossima lettura
        }
        return true;
    }

    /** I dati appena letti, tranne quelli che il tempo reale ha già portato più nuovi. */
    private static JSONObject newest(JSONObject read, JSONObject before) throws JSONException {
        for (String k : streamed()) {
            if (before == null || !before.has(k) || Diary.time(time(before, k), 0) <= Diary.time(time(read, k), 0) || Diary.time(time(before, k), 0) == 0) continue;
            read.put(k, before.get(k));
        }
        return read;
    }

    private void apply(JSONObject d, long now, double tank, boolean openings) throws Failure, JSONException {
        double litres = value(d, FUEL), level = value(d, LEVEL), range = value(d, RANGE), odo = value(d, ODO);
        String unit = d == null || d.optJSONObject(RANGE) == null ? "" : d.optJSONObject(RANGE).optString("unit");
        if (unit.toLowerCase(java.util.Locale.ROOT).startsWith("mi")) range *= 1.609344;
        if (!(litres >= 0 && litres <= 150)) litres = level >= 0 && level <= 100 ? tank * level / 100 : Double.NaN;
        if (Double.isNaN(litres)) throw new Failure("nofuel", 200);
        String when = time(d, FUEL);
        if (when.isEmpty()) when = time(d, LEVEL);
        put("litres", litres);
        put("level", level >= 0 && level <= 100 ? level : Double.NaN);
        put("range", range > 0 && range < 2000 ? range : Double.NaN);
        s.put("when", when);
        double lat = value(d, LAT), lon = value(d, LON);
        boolean here = Math.abs(lat) <= 90 && Math.abs(lon) <= 180 && !(lat == 0 && lon == 0);
        put("lat", here ? lat : Double.NaN);
        put("lon", here ? lon : Double.NaN);
        s.put("parked", here ? time(d, LAT) : "");
        JSONArray sent = new JSONArray();
        for (String k : MAIN) if (d.optJSONObject(k) != null && !d.optJSONObject(k).isNull("value")) sent.put(k);
        s.put("sent", sent);
        // Con le miglia anche il contachilometri va convertito.
        if (d.optJSONObject(ODO) != null && d.optJSONObject(ODO).optString("unit").toLowerCase(java.util.Locale.ROOT).startsWith("mi")) odo *= 1.609344;
        put("odo", odo > 0 ? odo : Double.NaN);
        if (openings) openings(d);
        String heard = latest(d);
        s.put("heard", heard);
        // Un punto al giorno di contachilometri: serve a sapere quanti km fai in media.
        if (odo > 0) {
            String day = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toString();
            JSONArray old = s.optJSONArray("log"), log = new JSONArray();
            int n = old == null ? 0 : old.length();
            for (int i = Math.max(0, n - LOG); i < n; i++) if (!day.equals(old.getJSONArray(i).getString(0))) log.put(old.getJSONArray(i));
            s.put("log", log.put(new JSONArray().put(day).put(odo)));
        }
    }

    private static final int UNKNOWN = -1, SHUT = 0, HALF = 1, OPEN = 2;

    /** Valori: OPEN, INTERMEDIATE, CLOSED, INVALID, oppure true e false; le posizioni vanno da 0 a 100, il tetto inclinato sotto zero. */
    private static int opening(JSONObject d, String key) {
        JSONObject o = d.optJSONObject(key);
        String v = o == null || o.isNull("value") ? "" : o.opt("value").toString().trim().toUpperCase(java.util.Locale.ROOT);
        if (key.toLowerCase(java.util.Locale.ROOT).endsWith("position")) {
            double p = value(d, key);
            if (!(p >= -100 && p <= 100)) return UNKNOWN;
            return p == 0 ? SHUT : key.contains("sunroof") && p < 100 ? HALF : OPEN;
        }
        if (v.contains("INTERMEDIATE") || v.contains("TILT") || v.contains("VENT")) return HALF;
        if (v.startsWith("OPEN") || v.equals("TRUE")) return OPEN;
        return v.contains("CLOSED") || v.equals("FALSE") ? SHUT : UNKNOWN;
    }

    /** open: cosa risulta aperto; openSeen: di cosa l'auto dà notizia. Tra i due nomi della stessa cosa vale il dato più nuovo. */
    private void openings(JSONObject d) throws JSONException {
        JSONArray open = new JSONArray(), seen = new JSONArray();
        for (String[] k : OPENINGS) {
            int is = opening(d, k[1]), part = UNKNOWN;
            long at = is == UNKNOWN ? -1 : Diary.time(time(d, k[1]), 0);
            String t = time(d, k[1]);
            for (String[] p : PARTS) {
                // Il portellone è aperto se lo è una delle sue parti.
                if (!p[0].equals(k[0]) || Diary.time(time(d, p[1]), 0) <= at || opening(d, p[1]) <= part) continue;
                part = opening(d, p[1]);
                t = time(d, p[1]);
            }
            if (part != UNKNOWN) is = part;
            if (is != UNKNOWN) seen.put(k[0]);
            if (is > SHUT) open.put(new JSONObject().put("k", k[0]).put("half", is == HALF).put("t", t));
        }
        s.put("open", open).put("openSeen", seen);
        JSONObject l = d.optJSONObject(LIGHTS);
        String v = l == null || l.isNull("value") ? "" : l.get("value").toString().trim().toUpperCase(java.util.Locale.ROOT);
        // Il catalogo di BMW scrive ASN_isTrue, ASN_isFalse e ASN_isUnknown.
        if (v.endsWith("TRUE") || v.equals("ON")) s.put("lights", true);
        else if (v.endsWith("FALSE") || v.equals("OFF")) s.put("lights", false);
        else s.remove("lights");
    }

    /**
     * Lo stato per gruppi (door, window, hood, trunk, sunroof): total voci, seen quante ne manda l'auto, open quelle aperte con half se socchiuse.
     * Con seen 0 non si sa niente: non vuol dire chiuso.
     */
    static JSONArray groups(JSONObject s) throws JSONException {
        JSONArray open = s.optJSONArray("open"), seen = s.optJSONArray("openSeen"), out = new JSONArray();
        for (String group : new String[]{"door", "window", "hood", "trunk", "sunroof"}) out.put(group(group, open, seen));
        return out;
    }

    private static JSONObject group(String group, JSONArray open, JSONArray seen) throws JSONException {
        JSONObject g = new JSONObject().put("k", group).put("total", 0).put("seen", 0).put("open", new JSONArray());
        for (String[] k : OPENINGS) {
            String[] n = k[0].split("_");
            if (!n[0].equals(group)) continue;
            g.put("total", g.getInt("total") + 1);
            for (int i = 0; seen != null && i < seen.length(); i++) if (k[0].equals(seen.getString(i))) g.put("seen", g.getInt("seen") + 1);
            for (int i = 0; open != null && i < open.length(); i++) {
                JSONObject o = open.getJSONObject(i);
                if (k[0].equals(o.getString("k"))) g.getJSONArray("open").put(new JSONObject().put("at", n.length > 1 ? n[1] : "").put("half", o.optBoolean("half")));
            }
        }
        return g;
    }

    /** L'ora più recente tra tutti i dati: quando l'auto si è fatta sentire. */
    private static String latest(JSONObject d) {
        String best = "";
        long at = 0;
        for (java.util.Iterator<String> i = d.keys(); i.hasNext(); ) {
            String t = time(d, i.next());
            long ms = Diary.time(t, 0);
            if (ms > at) {
                at = ms;
                best = t;
            }
        }
        return best;
    }

    /** La foto dell'auto fatta da BMW, o null se non c'è. Una richiesta: si chiede una volta e si conserva. */
    byte[] image(long now) throws Failure, JSONException {
        if (!s.has("vin")) return null;
        String token = access(now, false);
        count(now);
        Reply a = send("GET", api + "/customers/vehicles/" + s.getString("vin") + "/image", token, null, true, "image/*");
        boolean image = a.data.length > 8 && ((a.data[0] & 0xFF) == 0x89 && a.data[1] == 'P' || (a.data[0] & 0xFF) == 0xFF && (a.data[1] & 0xFF) == 0xD8);
        return a.code == 200 && image ? a.data : null;
    }

    private void put(String key, double v) throws JSONException {
        if (Double.isNaN(v)) s.remove(key);
        else s.put(key, v);
    }

    private static double value(JSONObject d, String key) {
        JSONObject o = d == null ? null : d.optJSONObject(key);
        if (o == null || o.isNull("value")) return Double.NaN;
        try {
            return Double.parseDouble(o.optString("value").replace(',', '.'));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private static String time(JSONObject d, String key) {
        JSONObject o = d == null ? null : d.optJSONObject(key);
        return o == null || o.isNull("timestamp") ? "" : o.optString("timestamp");
    }

    /** Media dei km al giorno; NaN se le letture coprono meno di 4 giorni. */
    static double kmPerDay(JSONObject state) {
        JSONArray log = state.optJSONArray("log");
        if (log == null || log.length() < 2) return Double.NaN;
        try {
            JSONArray a = log.getJSONArray(0), b = log.getJSONArray(log.length() - 1);
            long days = LocalDate.parse(b.getString(0)).toEpochDay() - LocalDate.parse(a.getString(0)).toEpochDay();
            double km = b.getDouble(1) - a.getDouble(1);
            return days < 4 || km < 0 ? Double.NaN : km / days;
        } catch (JSONException | RuntimeException e) {
            return Double.NaN;
        }
    }

    // ---- Rete

    private static final class Reply {
        int code;
        String body = "";
        byte[] data = {};

        JSONObject object() throws Failure {
            try {
                return new JSONObject(body);
            } catch (JSONException e) {
                throw new Failure("bmw", code);
            }
        }

        String error() {
            try {
                return new JSONObject(body).optString("error");
            } catch (JSONException e) {
                return "";
            }
        }
    }

    private Reply call(long now, String method, String path, String json) throws Failure, JSONException {
        for (int attempt = 0; ; attempt++) {
            String token = access(now, attempt > 0);
            count(now);
            Reply a = send(method, api + path, token, json, true);
            if (a.code >= 200 && a.code < 300) return a;
            if (a.code == 401 && attempt == 0) continue;
            if (a.code == 429) throw new Failure("limit", a.code);
            throw new Failure(a.code == 401 || a.code == 403 ? "access" : "bmw", a.code);
        }
    }

    /** Richieste già fatte oggi. */
    int used(long now) {
        return day(now).equals(s.optString("usedDay")) ? s.optInt("used") : 0;
    }

    /** Quante letture in più (dall'app o per ricontrollare) si possono fare senza toglierne a quelle di ogni ora, da qui a mezzanotte UTC. */
    int spare(long now) {
        long day = 86_400_000L, hour = 3_600_000L;
        return DAILY - RESERVED - used(now) - (int) ((day - now % day + hour - 1) / hour);
    }

    /** Quanto può essere vecchio, in millisecondi, il dato che si tiene aprendo l'app: poco finché le letture in più bastano, di più quando scarseggiano; -1 se sono finite. */
    long keepOnOpen(long now) {
        int n = spare(now);
        return n <= 0 ? -1 : n <= 5 ? 10 * 60_000L : 60_000L;
    }

    /** Il conteggio di BMW riparte a mezzanotte UTC. */
    private static String day(long now) {
        return Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate().toString();
    }

    void count(long now) throws Failure, JSONException {
        int n = used(now);
        if (n >= DAILY) throw new Failure("limit", 0);
        s.put("usedDay", day(now)).put("used", n + 1);
    }

    private static Reply send(String method, String url, String token, String body, boolean json) throws Failure {
        return send(method, url, token, body, json, "application/json");
    }

    private static Reply send(String method, String url, String token, String body, boolean json, String accept) throws Failure {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(url).openConnection();
            h.setRequestMethod(method);
            h.setConnectTimeout(15_000);
            h.setReadTimeout(30_000);
            h.setUseCaches(false);
            h.setInstanceFollowRedirects(false); // le chiavi non devono finire su un altro sito
            h.setRequestProperty("Accept", accept);
            h.setRequestProperty("User-Agent", "Fuelly (Android)");
            if (token != null) {
                h.setRequestProperty("Authorization", "Bearer " + token);
                h.setRequestProperty("x-version", "v1");
            }
            if (body != null) {
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", json ? "application/json" : "application/x-www-form-urlencoded");
                try (OutputStream o = h.getOutputStream()) {
                    o.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            Reply r = new Reply();
            r.code = h.getResponseCode();
            try (InputStream in = r.code < 400 ? h.getInputStream() : h.getErrorStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                for (int n; in != null && out.size() < 8 << 20 && (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                r.data = out.toByteArray();
                r.body = accept.startsWith("image") ? "" : new String(r.data, StandardCharsets.UTF_8);
            }
            return r;
        } catch (IOException e) {
            throw new Failure("network", 0);
        } finally {
            if (h != null) h.disconnect();
        }
    }

    private static String form(String... kv) {
        StringBuilder b = new StringBuilder();
        try {
            for (int i = 0; i < kv.length; i += 2)
                b.append(i > 0 ? "&" : "").append(kv[i]).append('=').append(URLEncoder.encode(kv[i + 1], "UTF-8"));
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
        return b.toString();
    }

    private static String b64(byte[] b) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }
}
