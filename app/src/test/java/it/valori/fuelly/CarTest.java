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
                .put("vin", VIN).put("container", "C1"));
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
    public void averagesKm() throws Exception {
        assertTrue(Double.isNaN(CarData.kmPerDay(new JSONObject("{\"log\":[[\"2026-12-01\",100],[\"2026-12-03\",200]]}"))));
        assertEquals(30, CarData.kmPerDay(new JSONObject("{\"log\":[[\"2026-12-01\",100],[\"2026-12-05\",150],[\"2026-12-11\",400]]}")), 1e-9);
    }
}
