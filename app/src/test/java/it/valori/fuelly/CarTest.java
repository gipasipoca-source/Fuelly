package it.valori.fuelly;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

/** Collegamento BMW contro un server finto con le risposte descritte nella documentazione CarData, e regole del consiglio. */
public class CarTest {
    private static final String CLIENT = "00000000-1111-2222-3333-444444444444", VIN = "WBA00000000000001";
    private static final long NOW = 1_798_600_000_000L;
    private ServerSocket server;
    private final Queue<String[]> replies = new ArrayDeque<>();
    private final List<String> seen = new ArrayList<>();
    private String url;

    @Before
    public void start() throws IOException {
        server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        url = "http://127.0.0.1:" + server.getLocalPort();
        Thread t = new Thread(() -> {
            while (true) {
                try (Socket c = server.accept()) {
                    InputStream in = c.getInputStream();
                    StringBuilder head = new StringBuilder();
                    while (head.indexOf("\r\n\r\n") < 0) head.append((char) in.read());
                    int n = 0;
                    for (String l : head.toString().split("\r\n")) if (l.toLowerCase().startsWith("content-length:")) n = Integer.parseInt(l.substring(15).trim());
                    byte[] body = new byte[n];
                    for (int i = 0; i < n; i++) body[i] = (byte) in.read();
                    String[] r;
                    synchronized (replies) {
                        seen.add(head + new String(body, StandardCharsets.UTF_8));
                        r = replies.remove();
                    }
                    byte[] out = r[1].getBytes(StandardCharsets.UTF_8);
                    c.getOutputStream().write(("HTTP/1.1 " + r[0] + " X\r\nContent-Length: " + out.length + "\r\nConnection: close\r\n\r\n").getBytes());
                    c.getOutputStream().write(out);
                } catch (IOException e) {
                    return;
                }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    @After
    public void stop() throws IOException {
        server.close();
    }

    private void reply(int code, String body) {
        synchronized (replies) {
            replies.add(new String[]{"" + code, body});
        }
    }

    private static final String TOKENS = "{\"access_token\":\"A1\",\"refresh_token\":\"R1\",\"expires_in\":3600}";

    private static String car(String litres, String level) {
        return "{\"telematicData\":{\"vehicle.drivetrain.fuelSystem.remainingFuel\":{\"timestamp\":\"2026-12-29T18:00:00Z\",\"unit\":\"l\",\"value\":" + litres + "},"
                + "\"vehicle.drivetrain.fuelSystem.level\":{\"timestamp\":\"2026-12-29T18:00:00Z\",\"unit\":\"%\",\"value\":" + level + "},"
                + "\"vehicle.drivetrain.lastRemainingRange\":{\"timestamp\":null,\"unit\":\"km\",\"value\":\"221\"},"
                + "\"vehicle.cabin.infotainment.navigation.currentLocation.latitude\":{\"timestamp\":\"2026-12-29T18:00:00Z\",\"unit\":\"degrees\",\"value\":\"44.7\"},"
                + "\"vehicle.cabin.infotainment.navigation.currentLocation.longitude\":{\"timestamp\":null,\"unit\":\"degrees\",\"value\":\"10.6\"},"
                + "\"vehicle.vehicle.travelledDistance\":{\"timestamp\":null,\"unit\":\"km\",\"value\":\"41000\"}}}";
    }

    private CarData linked() throws Exception {
        return new CarData(url, url, new JSONObject().put("client", CLIENT).put("access", "A1").put("refresh", "R1").put("accessUntil", NOW + 3_000_000)
                .put("vin", VIN).put("container", "C1").put("containerOpen", "C1").put("containerLights", "C1"));
    }

    private static String why(org.junit.function.ThrowingRunnable r) {
        return assertThrows(CarData.Failure.class, r).why;
    }

    @Test
    public void connectsAndReads() throws Exception {
        CarData d = new CarData(url, url, new JSONObject());
        reply(200, "{\"user_code\":\"ABCD-EFGH\",\"device_code\":\"D1\",\"interval\":5,\"expires_in\":300,\"verification_uri_complete\":\"https://customer.bmwgroup.com/oneid/link?user_code=ABCD-EFGH\"}");
        d.start(CLIENT, NOW);
        assertEquals("ABCD-EFGH", d.s.getString("code"));
        assertTrue(seen.get(0).contains("scope=authenticate_user+openid+cardata%3Aapi%3Aread"));
        reply(403, "{\"error\":\"authorization_pending\"}");
        assertFalse(d.poll(NOW + 5000));
        reply(400, "{\"error\":\"slow_down\"}");
        assertFalse(d.poll(NOW + 10000));
        assertEquals(10, d.s.getInt("interval"));
        reply(200, TOKENS);
        assertTrue(d.poll(NOW + 20000));
        assertTrue(d.linked());
        assertFalse(d.s.has("device"));
        reply(200, "{\"containers\":[{\"name\":\"Fuelly\",\"purpose\":\"Fuel level v1\",\"state\":\"DELETED\",\"containerId\":\"OLD\"}]}");
        reply(201, "{\"containerId\":\"C1\",\"state\":\"ACTIVE\"}");
        reply(200, "[{\"vin\":\"WBA00000000000002\",\"mappingType\":\"SECONDARY\"},{\"vin\":\"" + VIN + "\",\"mappingType\":\"PRIMARY\"}]");
        reply(200, car("\"16\"", "\"31\""));
        d.read(NOW + 20000, 51);
        assertEquals(16, d.s.getDouble("litres"), 0);
        assertEquals(221, d.s.getDouble("range"), 0);
        assertEquals(VIN, d.s.getString("vin"));
        String last = seen.get(seen.size() - 1);
        assertTrue(last.startsWith("GET /customers/vehicles/" + VIN + "/telematicData?containerId=C1 "));
        assertTrue(last.contains("Authorization: Bearer A1") && last.contains("x-version: v1"));
        assertEquals(4, d.s.getInt("used"));
        assertEquals(44.7, d.s.getDouble("lat"), 0);
        reply(200, "\u0089PNG");
        assertNull("non è un'immagine", d.image(NOW + 20000));
        assertTrue(seen.get(seen.size() - 1).contains("Accept: image/*"));
        reply(404, "{}");
        assertNull(d.image(NOW + 20000));
    }

    @Test
    public void usesLevelWhenLitresAreMissing() throws Exception {
        CarData d = linked();
        reply(200, car("null", "\"50\""));
        d.read(NOW, 51);
        assertEquals(25.5, d.s.getDouble("litres"), 1e-9);
        reply(200, car("null", "null"));
        assertEquals("nofuel", why(() -> d.read(NOW, 51)));
    }

    @Test
    public void renewsKeys() throws Exception {
        CarData d = linked();
        reply(200, "{\"access_token\":\"A2\",\"refresh_token\":\"R2\",\"expires_in\":3600}");
        reply(200, car("\"16\"", "null"));
        d.read(NOW + 4_000_000, 51);
        assertTrue(seen.get(0).contains("refresh_token=R1"));
        assertTrue(seen.get(1).contains("Bearer A2"));
        assertEquals("R2", d.s.getString("refresh"));
        reply(400, "{\"error\":\"invalid_grant\"}");
        assertEquals("expired", why(() -> d.read(NOW + 90_000_000, 51)));
        assertFalse(d.linked());
    }

    @Test
    public void reportsProblems() throws Exception {
        CarData d = linked();
        reply(403, "{}");
        assertEquals("access", why(() -> d.read(NOW, 51)));
        reply(429, "{}");
        assertEquals("limit", why(() -> d.read(NOW, 51)));
        d.s.put("used", 45);
        assertEquals("limit", why(() -> d.read(NOW, 51)));
        assertEquals("client", why(() -> d.start("ciao", NOW)));
        assertEquals("code", why(() -> new CarData(url, url, new JSONObject().put("device", "D").put("until", NOW - 1)).poll(NOW)));
        server.close();
        assertEquals("network", why(() -> linked().read(NOW, 51)));
        assertTrue(CarData.trusted("https://customer.bmwgroup.com/x"));
        for (String u : new String[]{"http://customer.bmwgroup.com/", "https://bmwgroup.com.evil.it/", "https://evilbmw.it.x/", "intent://bmw.it/", ""}) assertFalse(u, CarData.trusted(u));
    }

    @Test
    public void keepsMapTiles() throws Exception {
        java.io.File dir = java.nio.file.Files.createTempDirectory("mappa").toFile();
        Tiles t = new Tiles(dir, url + "/");
        reply(200, "uno");
        assertEquals("uno", new String(t.get("13/4300/2900.png", NOW)));
        assertEquals("dalla memoria", "uno", new String(t.get("13/4300/2900.png", NOW + 1000)));
        assertEquals(1, seen.size());
        assertTrue(seen.get(0).contains("User-Agent: Fuelly/"));
        reply(503, "");
        assertEquals("vecchio se il server non risponde", "uno", new String(t.get("13/4300/2900.png", NOW + 8 * 86_400_000L)));
        assertNull(t.get("../../segreti", NOW));
        assertNull(t.get("25/1/1.png", NOW));
        t.trim();
    }

    private static JSONArray prices(int days, double from, double to) throws Exception {
        JSONArray a = new JSONArray();
        for (int i = 0; i < days; i++)
            a.put(new JSONObject().put("d", LocalDate.of(2026, 12, 1).plusDays(i).toString()).put("v", days == 1 ? from : from + (to - from) * i / (days - 1)));
        return a;
    }

    private static String advise(double litres, double range, double kmPerDay, JSONArray h) throws Exception {
        JSONObject o = Advice.of(litres, range, 51, kmPerDay, h);
        return o.getString("code") + "/" + o.getString("why");
    }

    @Test
    public void advises() throws Exception {
        double nan = Double.NaN;
        JSONArray none = new JSONArray(), up = prices(8, 1.80, 1.84), down = prices(8, 1.84, 1.80), flat = prices(20, 1.80, 1.80);
        assertEquals("poca strada: subito, anche se i prezzi scendono", "now/low", advise(8, 60, nan, down));
        assertEquals("now/low", advise(5, nan, nan, none));
        assertEquals("100 km compresi", "now/low", advise(14, 100, nan, up));
        assertEquals("good/rising", advise(14, 101, nan, up));
        assertEquals("se c'è l'autonomia i litri non contano", "soon/low", advise(5, 120, nan, down));
        assertEquals("full/full", advise(45, 600, nan, up));
        assertEquals("soon/days", advise(16, 221, 80, down));
        assertEquals("wait/nohistory", advise(16, 221, nan, none));
        assertEquals("good/rising", advise(16, 221, nan, up));
        assertEquals("wait/falling", advise(16, 221, 20, down));
        assertEquals("good/cheap", advise(16, 221, nan, flat));
        assertEquals("wait/steady", advise(35, 450, nan, flat));
        assertEquals("storico troppo corto", "wait/nohistory", advise(16, 221, nan, prices(4, 1.7, 1.9)));
    }

    @Test
    public void groupsOpenings() throws Exception {
        JSONObject s = new JSONObject().put("openSeen", new JSONArray("[\"door_fl\",\"door_rr\",\"trunk\"]")).put("open", new JSONArray("[{\"k\":\"door_rr\",\"half\":false}]"));
        JSONArray g = CarData.groups(s);
        assertEquals(5, g.length());
        assertEquals(4, g.getJSONObject(0).getInt("total"));
        assertEquals(2, g.getJSONObject(0).getInt("seen"));
        assertEquals("rr", g.getJSONObject(0).getJSONArray("open").getJSONObject(0).getString("at"));
        assertEquals("finestrini: non si sa", 0, g.getJSONObject(1).getInt("seen"));
        assertEquals("trunk", g.getJSONObject(3).getString("k"));
        assertEquals(0, g.getJSONObject(3).getJSONArray("open").length());
        for (int i = 0; i < 5; i++) assertEquals(0, CarData.groups(new JSONObject()).getJSONObject(i).getInt("seen"));
    }

    @Test
    public void keepsRequestsForEveryHour() throws Exception {
        // Una giornata intera (UTC) con qualcuno che chiede l'auto di continuo: le letture di ogni ora ci sono tutte.
        for (int from : new int[]{0, 7, 20}) {
            long day = LocalDate.of(2027, 1, 10).toEpochDay() * 86_400_000L;
            CarData d = new CarData("", "", new JSONObject());
            int hourly = 0, more = 0;
            for (int minute = 0; minute < 1440; minute++) {
                long now = day + minute * 60_000L;
                if (minute % 60 == 59) {
                    d.count(now);
                    hourly++;
                }
                if (minute == 300 || minute == 301 || minute == 610 || minute == 1330) d.count(now); // scadenze, foto e prezzi
                if (minute >= from * 60 && d.spare(now) > 0) {
                    d.count(now);
                    more++;
                }
            }
            assertEquals(24, hourly);
            assertTrue("dall'app: " + more, more >= 12);
            assertTrue(d.used(day + 86_399_000L) <= CarData.DAILY);
        }
    }

    @Test
    public void readsWheneverTheAppOpens() throws Exception {
        long day = LocalDate.of(2027, 1, 10).toEpochDay() * 86_400_000L, noon = day + 12 * 3_600_000L;
        CarData d = new CarData("", "", new JSONObject());
        for (int i = 0; i < 12; i++) d.count(noon);
        assertEquals("di solito subito", 60_000, d.keepOnOpen(noon));
        while (d.spare(noon) > 5) d.count(noon);
        assertEquals("quando scarseggiano, ogni dieci minuti", 600_000, d.keepOnOpen(noon));
        while (d.spare(noon) > 0) d.count(noon);
        assertEquals("finite", -1, d.keepOnOpen(noon));
        assertEquals("il giorno dopo si riparte", 60_000, d.keepOnOpen(noon + 86_400_000L));
    }

    @Test
    public void reordersFavorites() {
        java.util.Set<Integer> now = new java.util.LinkedHashSet<>(java.util.Arrays.asList(1, 2, 3, 4));
        assertEquals("4,1,2,3", Settings.reorder(now, "4,1,2,3"));
        assertEquals("il 2, senza prezzo e quindi non mostrato, resta dov'è", "4,2,1,3", Settings.reorder(now, "4,1,3"));
        assertEquals("sconosciuti e doppioni non entrano", "3,2,1,4", Settings.reorder(now, "3,9,3,1"));
    }

    @Test
    public void knowsWhenPricesAreLate() {
        java.time.LocalDate today = java.time.LocalDate.parse("2027-01-01");
        assertTrue(Store.late("2026-12-30", today));
        assertFalse("ieri è il più recente che esiste", Store.late("2026-12-31", today));
        assertTrue(Store.late("", today));
    }

    @Test
    public void readsPlates() {
        assertEquals("ZZ 000 ZZ", Settings.plate(" zz000zz "));
        assertEquals("ZZ 000 ZZ", Settings.plate("ZZ-000 ZZ"));
        assertEquals("targa straniera: com'è", "M-X 1234", Settings.plate("m-x  1234"));
        assertEquals("", Settings.plate(" "));
        assertEquals(null, Settings.plate("<b>"));
        assertEquals(null, Settings.plate("1234567890123"));
    }

    private static String said(String open, double km, String code, boolean service, int turn) throws Exception {
        org.json.JSONArray seen = new org.json.JSONArray("[\"door_fl\",\"window_fl\",\"window_fr\",\"hood\",\"trunk\"]"), list = new org.json.JSONArray();
        for (String k : open.split(",")) if (!k.isEmpty()) list.put(new JSONObject().put("k", k));
        JSONObject s = new JSONObject().put("groups", CarData.groups(new JSONObject().put("open", list).put("openSeen", seen)))
                .put("range", km).put("advice", new JSONObject().put("code", code));
        return String.join(" ", Voice.pick(s, service, new java.util.HashSet<>(Voice.CLIPS), turn));
    }

    @Test
    public void saysOnlyWhatIsTrue() throws Exception {
        assertEquals("ciao km300", said("", 320, "wait", false, 0));
        assertEquals("aspetta", said("", 320, "wait", false, 1));
        assertEquals("tagliando", said("", 320, "wait", true, 2));
        assertEquals("finestrino km100", said("window_fl", 180, "soon", false, 0));
        assertEquals("finestrino conviene", said("window_fl", 180, "soon", false, 1));
        assertEquals("aperti km400", said("window_fl,trunk", 450, "full", false, 0));
        assertEquals("a secco non dice che è tutto a posto", "km0", said("", 100, "now", false, 0));
        assertEquals("senza notizie non dice niente", "[]", Voice.pick(new JSONObject(), false, new java.util.HashSet<>(Voice.CLIPS), 0).toString());
        assertEquals("solo le frasi caricate", "[km300]", Voice.pick(new JSONObject().put("range", 320), false, new java.util.HashSet<>(java.util.Arrays.asList("km300")), 7).toString());
    }

    @Test
    public void disturbsOnlyIfAllowed() {
        // Filtri: 1 tutto, 2 con priorità, 3 silenzio totale, 4 solo sveglie. Suoneria: 0 silenziosa, 1 vibrazione, 2 normale. Uscite: 5 notifiche, 4 sveglie.
        assertEquals(5, Sound.usage(1, 2, 2, false));
        assertEquals("fuori da Non disturbare non cambia niente", 5, Sound.usage(1, 2, 2, true));
        assertEquals(0, Sound.usage(1, 0, 0, true));
        assertEquals(0, Sound.usage(1, 1, 1, true));
        assertEquals("senza permesso", 0, Sound.usage(2, 2, 2, false));
        assertEquals(4, Sound.usage(2, 2, 2, true));
        assertEquals("il silenzioso è solo di Non disturbare", 4, Sound.usage(2, 0, 2, true));
        assertEquals("silenzioso scelto sul telefono", 0, Sound.usage(2, 0, 0, true));
        assertEquals(0, Sound.usage(2, 1, 1, true));
        assertEquals(4, Sound.usage(4, 0, 2, true));
        assertEquals("solo sveglie, suoneria ignota", 4, Sound.usage(4, 0, -1, true));
        assertEquals(0, Sound.usage(3, 0, 2, true));
    }

    private static byte[] zip(String name, byte[] data) throws Exception {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(b)) {
            z.putNextEntry(new java.util.zip.ZipEntry(name));
            z.write(data);
        }
        return b.toByteArray();
    }

    @Test
    public void loadsOnlyKnownPhrases() throws Exception {
        byte[] mp3 = new byte[500];
        mp3[0] = 'I';
        mp3[1] = 'D';
        mp3[2] = '3';
        assertEquals("[ciao]", Voice.unzip(new java.io.ByteArrayInputStream(zip("voce/ciao.mp3", mp3))).keySet().toString());
        assertEquals("nomi sconosciuti e percorsi strani si ignorano", 0, Voice.unzip(new java.io.ByteArrayInputStream(zip("../../altro.mp3", mp3))).size());
        assertEquals("non è uno zip", 0, Voice.unzip(new java.io.ByteArrayInputStream(mp3)).size());
        for (byte[] bad : new byte[][]{new byte[500], java.util.Arrays.copyOf(mp3, 1_000_001)}) {
            try {
                Voice.unzip(new java.io.ByteArrayInputStream(zip("ciao.mp3", bad)));
                org.junit.Assert.fail();
            } catch (java.io.IOException e) {
                // giusto così
            }
        }
    }

    @Test
    public void honksTwice() {
        short[] s = Horn.samples();
        int toots = 0, quiet = Horn.RATE, peak = 0;
        for (short v : s) {
            peak = Math.max(peak, Math.abs(v));
            if (Math.abs(v) < 200) quiet++;
            else {
                if (quiet > Horn.RATE / 10) toots++;
                quiet = 0;
            }
        }
        assertEquals(2, toots);
        assertTrue("mai al massimo", peak > 15000 && peak < 21000);
        assertEquals("finisce in silenzio", 0, s[s.length - 1]);
    }

    @Test
    public void coloursTheGauge() throws Exception {
        double[][] in = {{10, 200}, {10.5, 200}, {15, 250}, {15.5, 250}, {40, 600}, {14, 100}, {20, 90}, {14, Double.NaN}};
        String[] level = {"low", "mid", "mid", "ok", "ok", "low", "low", "mid"};
        for (int i = 0; i < in.length; i++) assertEquals(in[i][0] + " litri", level[i], Advice.of(in[i][0], in[i][1], 50, Double.NaN, new JSONArray()).getString("level"));
    }

    @Test
    public void rotatesPhrases() throws Exception {
        assertEquals("tre quarti: quasi pieno", "full/full", advise(39, 480, Double.NaN, new JSONArray()));
        LocalDate day = LocalDate.of(2026, 12, 30);
        for (String code : new String[]{"wait", "good", "now", "full", "soon", "brim"}) for (boolean it : new boolean[]{true, false}) {
            java.util.Set<String> seen = new java.util.HashSet<>();
            int n = Phrase.all(code, it).length;
            for (int i = 0; i < n; i++) seen.add(Phrase.of(code, 0.8, it, day.plusDays(i)));
            assertEquals("tutte, una al giorno", n, seen.size());
            assertTrue(code, n >= 10);
            for (String p : seen) assertTrue("troppo lunga per il widget: " + p, p.length() <= 30);
            assertEquals(Phrase.of(code, 0.8, it, day), Phrase.of(code, 0.8, it, day.plusDays(n)));
        }
        assertTrue(java.util.Arrays.asList(Phrase.all("brim", true)).contains(Phrase.of("full", 0.96, true, day)));
        assertTrue(java.util.Arrays.asList(Phrase.all("full", true)).contains(Phrase.of("full", 0.9, true, day)));
    }

    @Test
    public void removesPlate() {
        for (int w : new int[]{1125, 2000}) {
            int h = w * 3 / 5;
            int[] px = new int[w * h];
            java.util.Arrays.fill(px, 0xFFC8C8C8);
            assertFalse("niente targa, niente ritocco", Photo.plate(px, w, h));
            double k = w / 1125.0;
            for (int y = (int) (414 * k); y < 437 * k; y++) for (int x = (int) (922 * k); x < 981 * k; x++) px[y * w + x] = x < 931 * k ? 0xFF1464E6 : 0xFF000000;
            assertFalse("altre proporzioni", Photo.plate(px, w, h - 40));
            assertTrue(Photo.plate(px, w, h));
            for (int p : px) assertEquals(0xFFC8C8C8, p);
        }
    }

    private static String withOpenings(String at, String trunk, String window) {
        return car("16", "31").replace("{\"telematicData\":{", "{\"telematicData\":{\"vehicle.body.trunk.isOpen\":{\"timestamp\":\"" + at + "\",\"unit\":null,\"value\":" + trunk + "},"
                + "\"vehicle.body.hood.isOpen\":{\"timestamp\":null,\"unit\":null,\"value\":\"INVALID\"},\"vehicle.cabin.door.row1.driver.isOpen\":{\"timestamp\":null,\"unit\":null,\"value\":false},"
                + "\"vehicle.cabin.window.row1.driver.status\":{\"timestamp\":null,\"unit\":null,\"value\":\"" + window + "\"},");
    }

    @Test
    public void readsOpenings() throws Exception {
        CarData d = linked();
        reply(200, withOpenings("2026-12-29T18:30:00Z", "\"OPEN\"", "INTERMEDIATE"));
        d.read(NOW, 50);
        assertEquals("[\"trunk\",\"window_fl\"]", new JSONArray().put(d.s.getJSONArray("open").getJSONObject(0).get("k")).put(d.s.getJSONArray("open").getJSONObject(1).get("k")).toString());
        assertTrue(d.s.getJSONArray("open").getJSONObject(1).getBoolean("half"));
        assertEquals("cofano non valido: non si sa", "[\"door_fl\",\"trunk\",\"window_fl\"]", d.s.getJSONArray("openSeen").toString());
        assertEquals("2026-12-29T18:30:00Z", d.s.getString("heard"));
        reply(200, withOpenings("2026-12-29T18:30:00Z", "true", "CLOSED"));
        d.read(NOW, 50);
        assertEquals(1, d.s.getJSONArray("open").length());
        reply(200, withOpenings("2026-12-29T19:30:00Z", "false", "CLOSED"));
        d.read(NOW, 50);
        assertEquals(0, d.s.getJSONArray("open").length());
    }

    private static String news(String vin, String key, String value, String at) {
        return "{\"vin\":\"" + vin + "\",\"topic\":\"G1\",\"timestamp\":\"" + at + "\",\"data\":{\"" + key + "\":{\"timestamp\":\"" + at + "\",\"value\":" + value + "}}}";
    }

    @Test
    public void followsTheCarLive() throws Exception {
        CarData d = linked();
        assertFalse("prima della prima lettura", d.live(news(VIN, "vehicle.body.trunk.isOpen", "true", "2026-12-29T19:00:00Z"), NOW, 50));
        reply(200, withOpenings("2026-12-29T18:30:00Z", "false", "CLOSED"));
        d.read(NOW, 50);
        assertEquals(0, d.s.getJSONArray("open").length());
        assertFalse("altra auto", d.live(news("WBA00000000000009", "vehicle.body.trunk.isOpen", "true", "2026-12-29T19:00:00Z"), NOW, 50));
        assertFalse("dato vecchio", d.live(news(VIN, "vehicle.body.trunk.isOpen", "true", "2026-12-29T17:00:00Z"), NOW, 50));
        assertFalse("dato che non serve", d.live(news(VIN, "vehicle.cabin.altro", "true", "2026-12-29T19:00:00Z"), NOW, 50));
        assertTrue(d.live(news(VIN, "vehicle.body.trunk.isOpen", "true", "2026-12-29T19:00:00Z"), NOW + 1, 50));
        assertEquals("trunk", d.s.getJSONArray("open").getJSONObject(0).getString("k"));
        assertEquals("2026-12-29T19:00:00Z", d.s.getString("heard"));
        assertEquals("non conta come lettura", NOW, d.s.getLong("read"));
        reply(200, withOpenings("2026-12-29T18:30:00Z", "false", "CLOSED"));
        d.read(NOW + 2, 50);
        assertEquals("la lettura più vecchia non lo cancella", 1, d.s.getJSONArray("open").length());
        reply(200, withOpenings("2026-12-29T19:30:00Z", "false", "CLOSED"));
        d.read(NOW + 3, 50);
        assertEquals(0, d.s.getJSONArray("open").length());
        assertFalse(d.s.has("lights"));
        assertTrue(d.live(news(VIN, "vehicle.body.lights.isRunningOn", "true", "2026-12-29T19:30:00Z"), NOW + 3, 50));
        assertTrue(d.s.getBoolean("lights"));
        assertTrue(d.live(news(VIN, "vehicle.body.lights.isRunningOn", "\"ASN_isFalse\"", "2026-12-29T19:31:00Z"), NOW + 3, 50));
        assertFalse(d.s.getBoolean("lights"));
        assertTrue(d.live(news(VIN, "vehicle.body.lights.isRunningOn", "\"ASN_isTrue\"", "2026-12-29T19:32:00Z"), NOW + 3, 50));
        assertTrue(d.s.getBoolean("lights"));
        assertTrue(d.live(news(VIN, "vehicle.body.lights.isRunningOn", "\"ASN_isUnknown\"", "2026-12-29T19:33:00Z"), NOW + 3, 50));
        assertFalse(d.s.has("lights"));
        assertTrue(d.live(news(VIN, "vehicle.drivetrain.fuelSystem.remainingFuel", "44", "2026-12-29T20:00:00Z"), NOW + 4, 50));
        assertEquals(44, d.s.getDouble("litres"), 0);
    }

    /** I nomi scelti da Flash sul sito BMW: le portiere arrivano come posizione, il portellone in due parti. */
    @Test
    public void followsPositionsLive() throws Exception {
        String door = "vehicle.cabin.door.row1.driver.position", upper = "vehicle.body.trunk.upper.door.isOpen", left = "vehicle.body.trunk.left.door.isOpen", roof = "vehicle.cabin.sunroof.relativePosition";
        CarData d = linked();
        reply(200, withOpenings("2026-12-29T18:30:00Z", "false", "CLOSED"));
        d.read(NOW, 50);
        assertTrue(d.live(news(VIN, door, "100", "2026-12-29T19:00:00Z"), NOW, 50));
        assertEquals("door_fl", d.s.getJSONArray("open").getJSONObject(0).getString("k"));
        assertEquals("2026-12-29T19:00:00Z", d.s.getString("heard"));
        reply(200, withOpenings("2026-12-29T18:30:00Z", "false", "CLOSED"));
        d.read(NOW + 1, 50);
        assertEquals("la lettura più vecchia non la chiude", 1, d.s.getJSONArray("open").length());
        reply(200, withOpenings("2026-12-29T18:30:00Z", "false", "CLOSED").replace("driver.isOpen\":{\"timestamp\":null", "driver.isOpen\":{\"timestamp\":\"2026-12-29T19:05:00Z\""));
        d.read(NOW + 2, 50);
        assertEquals("quella più nuova sì", 0, d.s.getJSONArray("open").length());
        assertTrue(d.live(news(VIN, door, "\"35\"", "2026-12-29T19:06:00Z"), NOW, 50));
        assertEquals(1, d.s.getJSONArray("open").length());
        assertTrue(d.live(news(VIN, door, "0", "2026-12-29T19:07:00Z"), NOW, 50));
        assertEquals(0, d.s.getJSONArray("open").length());
        d.live(news(VIN, door, "255", "2026-12-29T19:08:00Z"), NOW, 50);
        assertEquals("valore impossibile", 0, d.s.getJSONArray("open").length());
        d.live(news(VIN, upper, "true", "2026-12-29T19:10:00Z"), NOW, 50);
        d.live(news(VIN, left, "false", "2026-12-29T19:10:01Z"), NOW, 50);
        assertEquals("basta una parte", "trunk", d.s.getJSONArray("open").getJSONObject(0).getString("k"));
        d.live(news(VIN, upper, "false", "2026-12-29T19:11:00Z"), NOW, 50);
        assertEquals(0, d.s.getJSONArray("open").length());
        d.live(news(VIN, roof, "-100", "2026-12-29T19:12:00Z"), NOW, 50);
        assertTrue("tetto inclinato", d.s.getJSONArray("open").getJSONObject(0).getBoolean("half"));
        d.live(news(VIN, roof, "100", "2026-12-29T19:13:00Z"), NOW, 50);
        assertFalse(d.s.getJSONArray("open").getJSONObject(0).getBoolean("half"));
        d.live(news(VIN, roof, "0", "2026-12-29T19:14:00Z"), NOW, 50);
        assertEquals(0, d.s.getJSONArray("open").length());
        assertFalse("le letture normali chiedono gli stessi dati di prima", String.join("", seen).contains("position"));
    }

    @Test
    public void asksForLive() throws Exception {
        CarData d = linked();
        assertNull(d.liveKeys(NOW, false));
        reply(403, "{}");
        assertEquals("live", why(() -> d.start(CLIENT, NOW, true)));
        assertTrue("resta collegata", d.linked());
        reply(200, "{\"user_code\":\"AB\",\"device_code\":\"D1\",\"interval\":5,\"expires_in\":300,\"verification_uri_complete\":\"https://customer.bmwgroup.com/oneid/link\"}");
        d.start(CLIENT, NOW, true);
        assertTrue(seen.get(1).contains("cardata%3Aapi%3Aread+cardata%3Astreaming%3Aread"));
        reply(200, "{\"access_token\":\"A2\",\"refresh_token\":\"R2\",\"id_token\":\"I2\",\"gcid\":\"G1\",\"expires_in\":3600}");
        assertTrue(d.poll(NOW + 5000));
        assertArrayEquals(new String[]{"G1", "I2", VIN}, d.liveKeys(NOW + 6000, false));
        reply(200, "{\"access_token\":\"A3\",\"refresh_token\":\"R3\",\"id_token\":\"I3\",\"gcid\":\"G1\",\"expires_in\":3600}");
        assertEquals("dopo un'ora si rinnova", "I3", d.liveKeys(NOW + 3_600_000, false)[1]);
        d.silence();
        assertNull(d.liveKeys(NOW + 3_600_000, false));
        assertTrue(d.linked());
    }

    /** Un server MQTT finto: risponde ai pacchetti attesi e manda un messaggio. */
    @Test
    public void speaksMqtt() throws Exception {
        List<byte[]> got = new ArrayList<>();
        try (ServerSocket broker = new ServerSocket(0, 2, InetAddress.getLoopbackAddress())) {
            byte[] body = new byte[300];
            java.util.Arrays.fill(body, (byte) 'x');
            Thread t = new Thread(() -> {
                try (Socket c = broker.accept()) {
                    java.io.DataInputStream in = new java.io.DataInputStream(c.getInputStream());
                    java.io.OutputStream out = c.getOutputStream();
                    got.add(packet(in));
                    out.write(new byte[]{0x20, 6, 0, 0, 3, 0x21, 0, 10});
                    got.add(packet(in));
                    out.write(new byte[]{(byte) 0x90, 4, 0, 1, 0, 1});
                    out.write(new byte[]{0x32, (byte) (308 & 127 | 128), 2, 0, 3, 'G', '/', 'V', 0, 7, 0});
                    out.write(body);
                    got.add(packet(in));
                    got.add(packet(in));
                    out.write(new byte[]{(byte) 0xD0, 0});
                    out.write(new byte[]{(byte) 0xE0, 2, (byte) 0x87, 0});
                    out.flush();
                    Thread.sleep(200);
                } catch (IOException | InterruptedException e) {
                    got.add(new byte[0]);
                }
            });
            t.start();
            List<String> heard = new ArrayList<>();
            try (Mqtt m = new Mqtt(new Socket(InetAddress.getLoopbackAddress(), broker.getLocalPort()), 300)) {
                m.connect("G", "G", "chiave");
                m.subscribe("G/V");
                assertTrue(assertThrows(Mqtt.Refused.class, () -> m.listen(heard::add)).credentials());
            }
            t.join(3000);
            assertEquals(1, heard.size());
            assertEquals(300, heard.get(0).length());
        }
        assertEquals("nome, chiave, versione 5", "\0\4MQTT\5\u00c2\0\74\0\0\1G\0\1G\0\6chiave", new String(got.get(0), 1, got.get(0).length - 1, StandardCharsets.ISO_8859_1));
        assertEquals("\0\1\0\0\3G/V\1", new String(got.get(1), 1, got.get(1).length - 1, StandardCharsets.ISO_8859_1));
        assertArrayEquals("ricevuta", new byte[]{0x40, 0, 7}, got.get(2));
        assertArrayEquals("nel silenzio chiede se c'è ancora", new byte[]{(byte) 0xC0}, got.get(3));
    }

    private static byte[] packet(java.io.DataInputStream in) throws IOException {
        int type = in.readUnsignedByte(), n = in.readUnsignedByte();
        byte[] b = new byte[n + 1];
        b[0] = (byte) type;
        in.readFully(b, 1, n);
        return b;
    }

    @Test
    public void fallsBackWithoutOpenings() throws Exception {
        CarData d = linked();
        d.s.remove("containerLights");
        reply(200, "{\"containers\":[]}");
        reply(400, "{}");
        d.s.remove("containerOpen");
        reply(200, "{\"containers\":[]}");
        reply(400, "{}");
        reply(200, car("16", "31"));
        d.read(NOW, 50);
        assertTrue(seen.get(1).contains("vehicle.body.lights.isRunningOn"));
        assertTrue(seen.get(3).contains("vehicle.body.trunk.isOpen") && !seen.get(3).contains("vehicle.body.lights"));
        assertEquals("C1", d.s.getString("container"));
        assertEquals(16, d.s.getDouble("litres"), 0);
        assertFalse(d.s.has("open"));
        reply(200, car("15", "30"));
        d.read(NOW + 1000, 50);
        assertEquals("per tre giorni non si riprova", 6, seen.size());
    }

    @Test
    public void paintsOnlyLightCars() {
        int w = Photo.W, h = Photo.H;
        int[] px = new int[w * h];
        java.util.Arrays.fill(px, 0xFFE0E0E0);
        assertTrue(Photo.paint(px, w, h, 0xB3141C));
        int body = px[380 * w + 450], glass = px[250 * w + 380], light = px[360 * w + 800], tyre = px[436 * w + 252];
        assertTrue("carrozzeria rossa", (body >> 16 & 255) > 120 && (body & 255) < 70);
        assertEquals(0xFFE0E0E0, glass);
        assertEquals(0xFFE0E0E0, light);
        assertEquals(0xFFE0E0E0, tyre);
        java.util.Arrays.fill(px, 0xFF303030);
        assertFalse("auto già scura", Photo.paint(px, w, h, 0xB3141C));
        assertEquals(0xFF303030, px[380 * w + 450]);
    }

    @Test
    public void readsWeatherCodes() {
        int[] codes = {0, 2, 3, 45, 51, 67, 71, 77, 80, 82, 85, 95, 99, -1};
        String[] kinds = {"clear", "clear", "cloudy", "fog", "rain", "rain", "snow", "snow", "rain", "rain", "snow", "storm", "storm", ""};
        for (int i = 0; i < codes.length; i++) assertEquals("codice " + codes[i], kinds[i], Weather.kind(codes[i]));
    }

    @Test
    public void rainsOnlyWhenWaterFalls() throws Exception {
        String[][] cases = {{"61", "0.0", "580", "fog"}, {"51", "0.0", "null", "cloudy"}, {"95", "0.0", "9000", "cloudy"}, {"61", "0.1", "9000", "rain"},
                {"95", "2.0", "9000", "storm"}, {"73", "0.2", "900", "snow"}, {"73", "0", "9000", "cloudy"}, {"63", "null", "9000", "cloudy"}, {"0", "0", "20000", "clear"}, {"45", "0", "200", "fog"}};
        for (String[] c : cases) assertEquals(c[0] + " " + c[1], c[3], Weather.kind(new JSONObject("{\"interval\":900,\"weather_code\":" + c[0] + ",\"precipitation\":" + c[1] + ",\"visibility\":" + c[2] + "}")));
    }

    private static JSONObject station(String wx, double lat, long at, String raw) throws Exception {
        return new JSONObject().put("name", "Parma Arpt, 45, IT").put("lat", lat).put("lon", 10.3).put("obsTime", at / 1000).put("wxString", wx == null ? JSONObject.NULL : wx).put("rawOb", raw);
    }

    @Test
    public void stationConfirmsRain() throws Exception {
        String[][] wx = {{"-RA BR", "rain"}, {"TSRA", "storm"}, {"SHSN", "snow"}, {"+RASN", "snow"}, {"VCSH", ""}, {"VCTSRA", ""}, {"FG", ""}, {"BR", ""}, {"TS", ""}, {"", ""}, {"FZDZ", "rain"}};
        for (String[] x : wx) assertEquals(x[0], x[1], Weather.falling(x[0]));
        JSONObject rain = new JSONObject("{\"interval\":900,\"weather_code\":61,\"precipitation\":0.2,\"visibility\":9000}"), clear = new JSONObject("{\"interval\":900,\"weather_code\":0,\"precipitation\":0}");
        JSONObject dry = Weather.nearest(new JSONArray().put(station(null, 44.8, NOW, "LIMP 301320Z 00000KT 9999 OVC020")), 44.7, 10.6, NOW);
        assertEquals("Parma Arpt", dry.getString("name"));
        assertEquals("la stazione dice asciutto", "cloudy", Weather.decide(rain, dry));
        JSONObject wet = Weather.nearest(new JSONArray().put(station("-RA", 44.8, NOW, "LIMP")), 44.7, 10.6, NOW);
        assertEquals("rain", Weather.decide(rain, wet));
        assertEquals("a 26 km non basta la stazione", "clear", Weather.decide(clear, wet));
        assertEquals("vicinissima basta", "rain", Weather.decide(clear, wet.put("km", 5)));
        assertEquals("senza stazione vale la stima", "rain", Weather.decide(rain, null));
        assertNull("vecchia", Weather.nearest(new JSONArray().put(station(null, 44.8, NOW - 2 * 3600_000L, "")), 44.7, 10.6, NOW));
        assertNull("lontana", Weather.nearest(new JSONArray().put(station(null, 46, NOW, "")), 44.7, 10.6, NOW));
        assertNull("sensore assente", Weather.nearest(new JSONArray().put(station(null, 44.8, NOW, "LIMP 301320Z AUTO 00000KT 9999 // OVC020")), 44.7, 10.6, NOW));
        JSONObject near = Weather.nearest(new JSONArray().put(station("RA", 45, NOW, "")).put(station(null, 44.8, NOW, "")), 44.7, 10.6, NOW);
        assertEquals("decide la più vicina", "", near.getString("kind"));
    }

    @Test
    public void averagesKm() throws Exception {
        assertTrue(Double.isNaN(CarData.kmPerDay(new JSONObject("{\"log\":[[\"2026-12-01\",100],[\"2026-12-03\",200]]}"))));
        assertEquals(30, CarData.kmPerDay(new JSONObject("{\"log\":[[\"2026-12-01\",100],[\"2026-12-05\",150],[\"2026-12-11\",400]]}")), 1e-9);
    }

    @Test
    public void readsExtraOnceAndSurvivesRefusal() throws Exception {
        CarData d = linked();
        reply(200, "{\"containers\":[]}");
        reply(201, "{\"containerId\":\"X1\"}");
        reply(400, "{\"exveErrorId\":\"CU-400\"}");
        reply(200, "{\"containers\":[]}");
        reply(201, "{\"containerId\":\"X2\"}");
        reply(200, "{\"telematicData\":{\"" + CarData.SERVICE + "\":{\"timestamp\":null,\"unit\":\"km\",\"value\":\"1200\"},\"" + CarData.LEGAL + "\":{\"timestamp\":null,\"unit\":null,\"value\":null}}}");
        d.readExtra(NOW);
        assertTrue(seen.get(1).contains(CarData.CBS));
        assertFalse(seen.get(4).contains(CarData.CBS));
        assertEquals("1200", d.s.getJSONObject("extra").getJSONObject(CarData.SERVICE).getString("v"));
        assertFalse(d.s.getJSONObject("extra").has(CarData.LEGAL));
        assertEquals("C1", d.s.getString("container"));
        assertEquals(NOW, d.s.getLong("extraAt"));
    }

    private static final long DAY = 86_400_000L;

    @Test
    public void logsFills() throws Exception {
        Diary y = new Diary(new JSONObject());
        assertNull(y.reading(NOW, 41000, 30));
        assertNull("stessa lettura", y.reading(NOW, 41000, 50));
        assertNull("oscillazione", y.reading(NOW + DAY, 41100, 26));
        assertNull(y.reading(NOW + 2 * DAY, 41150, 25));
        JSONObject f = y.reading(NOW + 3 * DAY, 41200, 48);
        // Fino a prima: 150 km con 5 litri = 3,3 L/100 km; altri 50 km = 1,7 litri oltre ai 23 in più nel serbatoio.
        assertEquals(24.7, f.getDouble("litres"), 0.01);
        assertTrue(f.getBoolean("est"));
        assertNull(y.reading(NOW + 5 * DAY, 41400, 34));
        // 400 km: 24,7 L messi, 4 L in più nel serbatoio.
        assertEquals(20.7 / 400 * 100, y.consumption(NOW + 5 * DAY), 0.01);
        String day = java.time.Instant.ofEpochMilli(NOW + 3 * DAY).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString();
        assertFalse(y.edit(f.getInt("id"), "ieri", 30, 1.8, ""));
        assertFalse(y.edit(99, day, 30, 1.8, ""));
        Diary old = new Diary(new JSONObject(y.s.toString()));
        long past = System.currentTimeMillis();
        assertTrue(old.edit(0, LocalDate.now().toString(), 32, 1.8, " Tamoil "));
        assertTrue(old.edit(0, LocalDate.now().minusYears(1).toString(), 10, 0, null));
        JSONObject s = old.state(past, 1.7);
        assertEquals(32 * 1.8, s.getDouble("month"), 40); // può esserci anche quello stimato, senza prezzo
        assertEquals("Tamoil", s.getJSONArray("fills").getJSONObject(s.getJSONArray("fills").getJSONObject(0).optString("station").isEmpty() ? 1 : 0).getString("station"));
        assertTrue(y.delete(f.getInt("id")));
        assertFalse(y.delete(f.getInt("id")));
    }

    @Test
    public void listsServices() throws Exception {
        LocalDate today = LocalDate.of(2026, 12, 30);
        assertEquals(LocalDate.of(2027, 2, 28), Diary.date("2027-02"));
        assertEquals(LocalDate.of(2018, 9, 30), Diary.date("30.09.2018 23:00 UTC"));
        assertEquals(LocalDate.of(2018, 9, 30), Diary.date("09/30/2018 23:00 UTC"));
        assertNull(Diary.date("-"));
        String cbs = "[{\"type\":\"BRAKE_FLUID\",\"title\":\"Brake fluid\",\"date\":\"2027-03\",\"unitOfLengthRemaining\":\"-\",\"status\":\"OK\"},"
                + "{\"type\":\"OIL\",\"title\":\"Engine oil\",\"date\":\"2027-01\",\"unitOfLengthRemaining\":\"9000\",\"status\":\"OK\"},{\"title\":\"Bonnet springs\",\"date\":null}]";
        JSONObject x = new JSONObject().put(CarData.CBS, new JSONObject().put("v", cbs)).put(CarData.SERVICE, new JSONObject().put("v", "-50").put("u", "km"));
        JSONArray a = Diary.services(x, "2026-11", today);
        assertEquals(5, a.length());
        assertEquals("service", a.getJSONObject(0).getString("kind"));
        assertEquals(2, a.getJSONObject(0).getInt("level"));
        assertEquals(0, a.getJSONObject(1).getInt("level"));
        assertEquals(1 + 0, a.getJSONObject(2).getInt("level") + (a.getJSONObject(2).getLong("days") == 32 ? 1 : 0));
        assertEquals("Bonnet springs", a.getJSONObject(3).getString("title"));
        assertTrue(a.getJSONObject(4).getBoolean("manual"));
        assertEquals(2, a.getJSONObject(4).getInt("level"));
        assertEquals(0, Diary.services(new JSONObject(), "", today).length());
        assertEquals(1, Diary.services(new JSONObject().put(CarData.CBS, new JSONObject().put("v", "strano")), "2027-05", today).length());
    }
}
