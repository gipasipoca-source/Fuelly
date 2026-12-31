package it.valori.fuelly;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Dati inventati, nel formato vero dei file del MIMIT. */
public class EngineTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private static final String REGISTRY = "Estrazione del 2026-12-28\n"
            + "idImpianto|Gestore|Bandiera|Tipo Impianto|Nome Impianto|Indirizzo|Comune|Provincia|Latitudine|Longitudine\n"
            + "1|ROSSI|Q8|Stradale|Uno|VIA ROMA 1 20100|MILANO|MI|45.4642|9.1900\n"
            + "2|BIANCHI|Agip Eni|Stradale|Due \"Nord\"|VIA PO 2|MILANO|MI|45.4700|9.2000\n"
            + "3|VERDI|Esso|Autostradale|Tre|A1 KM 5|LODI|LO|45.3100|9.5000\n"
            + "4|NERI|Pompe Bianche|Stradale|Quattro|VIA X|CANICATT\u00cc|AG||\n"
            + "5|GIALLI|IP|Stradale|Cinque|nome | strano|VIA Y|ROMA|RM|41.9000|12.5000\r\n"
            + "6|VIOLA|IP|Stradale|Sei|VIA Z|ROMA|RM|4.19|125.0\n"
            + "rotta|x\n";
    private static final String PRICES = "Estrazione del 2026-12-28\nidImpianto|descCarburante|prezzo|isSelf|dtComu\n"
            + "1|Benzina|1.900|1|27/12/2026 08:00:00\n1|Benzina|2.100|0|27/12/2026 08:00:00\n1|Blue Diesel|2.300|1|27/12/2026 08:00:00\n"
            + "2|Benzina|1.850|1|28/12/2026 07:00:00\n2|GPL|0.750|0|28/12/2026 07:00:00\n"
            + "3|Benzina|1.000|1|28/12/2026 07:00:00\n3|Benzina|2.200|0|28/12/2026 07:00:00\n"
            + "4|Benzina|1.700|1|28/12/2026 07:00:00\n5|Benzina|1.500|1|01/10/2026 07:00:00\n5|Benzina|1.950|0|20/12/2026 07:00:00\n"
            + "5|HVOlution|1.800|1|20/12/2026 07:00:00\n999|Benzina|1.500|1|28/12/2026 07:00:00\n";

    private static Prices db() {
        return Prices.parse(REGISTRY.getBytes(StandardCharsets.UTF_8), PRICES.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    public void readsTheFiles() {
        Prices db = db();
        assertEquals("2026-12-28", db.date);
        assertEquals(6, db.stations.size());
        assertEquals(11, db.count);
        assertTrue(db.stations.get(3).highway);
        assertTrue("senza coordinate", Double.isNaN(db.stations.get(4).lat));
        assertTrue("fuori dall'Italia", Double.isNaN(db.stations.get(6).lat));
        assertEquals("separatore dentro il nome", "ROMA", db.stations.get(5).town);
        assertEquals(41.9, db.stations.get(5).lat, 1e-9);
        assertFalse("troppo pochi per essere il file intero", db.valid());
        assertFalse(Prices.parse("<html>".getBytes(), "<html>".getBytes()).valid());
    }

    @Test
    public void readsOldSeparatorAndEncoding() {
        Prices db = Prices.parse(REGISTRY.replace("|", ";").getBytes(Charset.forName("windows-1252")), PRICES.replace("|", ";").getBytes(StandardCharsets.UTF_8));
        assertEquals("CANICATT\u00cc", db.stations.get(4).town);
        assertEquals(1.85, db.stations.get(2).best("benzina", "any").euro, 1e-9);
    }

    @Test
    public void ignoresImpossibleAndOldPrices() {
        Prices db = db();
        assertNull("1,000 non è credibile", db.stations.get(3).best("benzina", "self"));
        assertEquals(2.2, db.stations.get(3).best("benzina", "any").euro, 1e-9);
        assertNull("più vecchio di 30 giorni", db.stations.get(5).best("benzina", "self"));
        assertEquals(1.8, db.stations.get(5).best("hvo", "any").euro, 1e-9);
        assertNull(db.stations.get(1).best("gasolio", "any"));
    }

    @Test
    public void findsNearby() throws Exception {
        JSONObject r = Engine.near(db(), "benzina", "any", 45.4642, 9.19, 5, "price", 50);
        assertEquals(2, r.getInt("count"));
        assertEquals(2, r.getJSONObject("best").getInt("id"));
        assertEquals(1, r.getJSONObject("nearest").getInt("id"));
        assertEquals(1.875, r.getDouble("avg"), 1e-9);
        assertEquals(1.01, r.getJSONObject("best").getDouble("km"), 0.05);
        assertEquals(1, Engine.near(db(), "benzina", "any", 45.4642, 9.19, 5, "km", 50).getJSONArray("list").getJSONObject(0).getInt("id"));
        assertEquals(3, Engine.near(db(), "benzina", "any", 45.4642, 9.19, 40, "price", 50).getInt("count"));
        assertEquals(1, Engine.near(db(), "benzina", "served", 45.4642, 9.19, 5, "price", 50).getInt("count"));
        assertEquals(0, Engine.near(db(), "metano", "any", 45.4642, 9.19, 50, "price", 50).getInt("count"));
    }

    @Test
    public void mapBox() throws Exception {
        JSONArray b = Engine.box(db(), "benzina", "any", 45, 9, 46, 10, Arrays.asList(3), 1);
        assertEquals("il più economico e il preferito", 2, b.length());
        assertEquals(2, b.getJSONObject(0).getInt("id"));
        assertEquals(3, b.getJSONObject(1).getInt("id"));
        assertEquals(0, Engine.box(db(), "benzina", "any", 30, 1, 31, 2, Arrays.asList(3), 10).length());
    }

    @Test
    public void searches() throws Exception {
        JSONObject r = Engine.search(db(), "milano", "benzina", "any", Double.NaN, Double.NaN);
        assertEquals("MILANO", r.getJSONArray("towns").getJSONObject(0).getString("name"));
        assertEquals(2, r.getInt("found"));
        assertEquals(2, r.getJSONArray("stations").getJSONObject(0).getInt("id"));
        assertEquals("accenti", 1, Engine.search(db(), "canicatti", "benzina", "any", 45, 9).getInt("found"));
        assertEquals("più parole", 1, Engine.search(db(), "q8 roma", "benzina", "any", 45, 9).getInt("found"));
        assertEquals(0, Engine.search(db(), "||", "benzina", "any", 45, 9).getJSONArray("stations").length());
    }

    @Test
    public void whereToFill() throws Exception {
        JSONArray f = Engine.fillAt(db(), Arrays.asList(1, 5, 6), "benzina", "any", 45.4642, 9.19, 5, 30);
        assertEquals("solo i preferiti con un prezzo", 2, f.length());
        assertEquals("anche fuori zona, dal più economico", 1, f.getJSONObject(0).getInt("id"));
        assertEquals(57, f.getJSONObject(0).getDouble("cost"), 1e-9);
        assertEquals("nessun preferito: il più economico vicino", 2, Engine.fillAt(db(), Arrays.asList(6), "benzina", "any", 45.4642, 9.19, 5, 30).getJSONObject(0).getInt("id"));
        assertEquals(2, Engine.fillAt(db(), null, "benzina", "any", 45.4642, 9.19, 5, 30).getJSONObject(0).getInt("id"));
        assertEquals(0, Engine.fillAt(db(), null, "benzina", "any", Double.NaN, Double.NaN, 5, 30).length());
    }

    @Test
    public void favoritesAndStation() throws Exception {
        JSONArray f = Engine.pick(db(), Arrays.asList(1, 6, 2, 12345), "benzina", "any", 45.4642, 9.19);
        assertEquals(3, f.length());
        assertEquals(2, f.getJSONObject(0).getInt("id"));
        assertEquals("senza prezzo in fondo", 6, f.getJSONObject(2).getInt("id"));
        JSONArray hand = Engine.ordered(f, Arrays.asList(6, 1, 2));
        assertEquals(6, hand.getJSONObject(0).getInt("id"));
        assertEquals(2, hand.getJSONObject(2).getInt("id"));
        assertEquals(2, Engine.ordered(f, null).getJSONObject(0).getInt("id"));
        JSONObject s = Engine.station(db(), 5, Double.NaN, Double.NaN);
        assertTrue(s.getJSONArray("prices").getJSONObject(0).getBoolean("doubt"));
        assertNull(Engine.station(db(), 12345, 45, 9));
    }

    @Test
    public void averages() throws Exception {
        JSONObject a = Engine.averages(db(), "benzina", "any");
        assertEquals((1.9 + 1.85 + 1.7) / 3, a.getJSONObject("self").getDouble("avg"), 1e-9);
        assertEquals(2.2, a.getJSONObject("highway").getDouble("avg"), 1e-9);
        assertEquals("Sicilia", a.getJSONArray("regions").getJSONObject(0).getString("name"));
    }

    @Test
    public void keepsHistory() throws Exception {
        File dir = new File(tmp.getRoot(), "storico");
        History.save(dir, db());
        History.save(dir, db()); // stesso giorno: un solo punto
        Prices next = Prices.parse(REGISTRY.getBytes(StandardCharsets.UTF_8),
                PRICES.replace("Estrazione del 2026-12-28", "Estrazione del 2026-12-29").replace("1.850", "1.830").getBytes(StandardCharsets.UTF_8));
        History.save(dir, next);
        JSONArray h = History.read(dir, 2, "benzina", "any");
        assertEquals(2, h.length());
        assertEquals("2026-12-28", h.getJSONObject(0).getString("d"));
        assertEquals(1.85, h.getJSONObject(0).getDouble("v"), 1e-9);
        assertEquals(1.83, h.getJSONObject(1).getDouble("v"), 1e-9);
        assertEquals(2.1, History.read(dir, 1, "benzina", "served").getJSONObject(0).getDouble("v"), 1e-9);
        assertEquals((1.9 + 1.85 + 1.7) / 3, History.read(dir, 0, "benzina", "self").getJSONObject(0).getDouble("v"), 1e-4);
        assertEquals(0, History.read(dir, 2, "metano", "any").length());
        assertEquals(0, History.read(dir, 777, "benzina", "any").length());
        assertEquals(0, History.read(new File(dir, "manca"), 2, "benzina", "any").length());
    }

    @Test
    public void oldHistoryIsPruned() throws Exception {
        File dir = tmp.getRoot();
        for (int i = 0; i < History.DAYS + 5; i++) {
            String day = java.time.LocalDate.of(2026, 1, 1).plusDays(i).toString();
            History.save(dir, Prices.parse(REGISTRY.getBytes(StandardCharsets.UTF_8), PRICES.replace("Estrazione del 2026-12-28", "Estrazione del " + day).getBytes(StandardCharsets.UTF_8)));
        }
        assertEquals(History.DAYS, dir.listFiles().length);
        assertFalse(new File(dir, "2026-01-05.gz").exists());
        assertTrue(new File(dir, "2026-01-06.gz").exists());
    }

    @Test
    public void updates() throws Exception {
        assertTrue(Update.newer("1.10.0", "1.9.2"));
        assertTrue(Update.newer("1.4.0.1", "1.4"));
        assertFalse(Update.newer("1.4", "1.4.0"));
        assertFalse(Update.newer("1.4-beta", "1.3"));
        String apk = "{\"browser_download_url\":\"https://github.com/gipasipoca-source/Fuelly/releases/download/v1.4.0/Fuelly-1.4.0.apk\",\"size\":5}";
        JSONObject r = Update.release("{\"tag_name\":\"v1.4.0\",\"body\":null,\"assets\":[" + apk + "]}");
        assertEquals("1.4.0", r.getString("version"));
        assertEquals("", r.getString("notes"));
        assertNull("due APK", Update.release("{\"tag_name\":\"v1.4.0\",\"assets\":[" + apk + "," + apk + "]}"));
        assertNull("altro repository", Update.release("{\"tag_name\":\"v1.4.0\",\"assets\":[" + apk.replace("source/Fuelly", "source/Altro") + "]}"));
        assertNull("bozza", Update.release("{\"tag_name\":\"v1.4.0\",\"draft\":true,\"assets\":[" + apk + "]}"));
    }
}
