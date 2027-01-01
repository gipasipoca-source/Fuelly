package it.valori.fuelly;

import android.content.Context;

import java.io.IOException;

/** L'ascolto in tempo reale: una sola connessione a BMW, aperta soltanto mentre l'app è sullo schermo. */
final class Live {
    private static final String HOST = "customer.streaming-cardata.bmwgroup.com";
    private static final int PORT = 9000;

    /** "off": spento o non attivato; "wait": si collega o riprova; "on": in ascolto; "denied": BMW rifiuta; "cert": collegamento sicuro non riuscito. */
    static volatile String state = "off";
    private static boolean visible;
    private static Thread thread;
    private static Mqtt open;

    private Live() {
    }

    static synchronized void show(Context c) {
        visible = true;
        start(c);
    }

    static synchronized void hide() {
        visible = false;
        stop();
    }

    /** Dopo aver attivato o spento il tempo reale, o ricollegato l'auto. */
    static synchronized void restart(Context c) {
        stop();
        start(c);
    }

    private static void start(Context context) {
        if (!visible || thread != null) return;
        Context c = context.getApplicationContext();
        thread = new Thread(() -> run(c), "tempo reale");
        thread.start();
    }

    private static void stop() {
        if (thread == null) return;
        thread.interrupt();
        thread = null;
        Mqtt m = open;
        open = null;
        // Chiudere una connessione sicura scrive in rete: non si fa sul thread dello schermo.
        if (m != null) new Thread(m::close).start();
        state = "off";
    }

    private static synchronized boolean mine() {
        return thread == Thread.currentThread();
    }

    private static synchronized boolean hold(Mqtt m) {
        if (!mine()) return false;
        open = m;
        return true;
    }

    private static synchronized void state(String s) {
        if (!mine() || s.equals(state)) return;
        state = s;
        Car.changed();
    }

    private static synchronized void finish() {
        if (!mine()) return;
        thread = null;
        open = null;
        state = "off";
    }

    private static void run(Context c) {
        long pause = 5;
        boolean renew = false;
        try {
            while (mine()) {
                boolean refused = false, unknown = false;
                try {
                    String[] k = Car.liveKeys(c, renew);
                    if (k == null) {
                        finish();
                        return;
                    }
                    if (!"denied".equals(state) && !"cert".equals(state)) state("wait");
                    try (Mqtt m = Mqtt.tls(HOST, PORT)) {
                        if (!hold(m)) return;
                        m.connect(k[0], k[0], k[1]);
                        m.subscribe(k[0] + "/" + k[2]);
                        renew = false;
                        pause = 5;
                        state("on");
                        m.listen(x -> Car.received(c, x));
                    }
                } catch (Mqtt.Refused e) {
                    // La chiave dura un'ora: la prima volta se ne chiede una nuova, poi vuol dire che BMW non dà il permesso.
                    refused = e.credentials();
                } catch (CarData.Failure e) {
                    refused = !"network".equals(e.why);
                } catch (javax.net.ssl.SSLHandshakeException e) {
                    unknown = true; // un Android vecchio può non conoscere chi firma il certificato di BMW: senza, non ci si collega
                } catch (IOException | RuntimeException e) {
                    // rete caduta: si riprova
                }
                if (!mine()) return;
                if (refused && !renew) {
                    renew = true;
                    state("wait");
                    Thread.sleep(2000);
                    continue;
                }
                state(refused ? "denied" : unknown ? "cert" : "wait");
                Thread.sleep((refused ? 300 : pause) * 1000);
                pause = Math.min(300, pause * 2);
            }
        } catch (InterruptedException e) {
            // app chiusa
        }
    }
}
