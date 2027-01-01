package it.valori.fuelly;
import static org.junit.Assert.*;
import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.junit.Test;
public class VoiceTest {
    @Test public void loadsAndTalks() throws Exception {
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        byte[] mp3;
        try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("t.mp3")) {
            ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] x = new byte[4096]; for (int n; (n = in.read(x)) > 0; ) b.write(x, 0, n); mp3 = b.toByteArray();
        }
        ByteArrayOutputStream z = new ByteArrayOutputStream();
        try (ZipOutputStream o = new ZipOutputStream(z)) { for (String k : new String[]{"ciao", "km300"}) { o.putNextEntry(new ZipEntry(k + ".mp3")); o.write(mp3); } }
        assertFalse(Voice.ready(c));
        assertFalse(Voice.load(c, new ByteArrayInputStream(new byte[50])));
        assertTrue(Voice.load(c, new ByteArrayInputStream(z.toByteArray())));
        assertTrue(Voice.load(c, new ByteArrayInputStream(z.toByteArray())));
        assertTrue(Voice.ready(c));
        long t = System.currentTimeMillis();
        Voice.say(c, Arrays.asList("ciao", "km300"), 100);
        Thread.sleep(600); assertTrue("parla", Voice.talking());
        Thread.sleep(900); assertTrue("seconda frase", Voice.talking());
        while (Voice.talking() && System.currentTimeMillis() - t < 15000) Thread.sleep(50);
        long ms = System.currentTimeMillis() - t;
        android.util.Log.i("VOCE", "durata " + ms);
        assertTrue("dura " + ms, ms > 1900 && ms < 6000);
        Voice.say(c, Arrays.asList("ciao", "km300"), 100); Thread.sleep(500); Voice.stop(); Thread.sleep(1500); assertFalse("si ferma", Voice.talking());
        Voice.remove(c); assertFalse(Voice.ready(c));
    }
}
