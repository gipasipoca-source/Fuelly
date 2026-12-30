package it.valori.fuelly;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;

/** Le voci dell'app tra le categorie di notifiche di Android. Ci sono da subito, così suono e permesso si controllano prima del primo avviso. */
final class Channels {
    static final String FUEL = "pieno", OPEN = "aperto", DUE = "scadenze", VERSION = "aggiornamenti-suono";

    private Channels() {
    }

    /** Si può richiamare: di una voce che c'è già cambia solo il nome (con la lingua), mai quello che ha scelto chi usa il telefono. */
    static void create(Context c) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        boolean it = "it".equals(Lang.get(c));
        add(m, FUEL, it ? "Quando fare il pieno" : "When to fill up");
        add(m, OPEN, it ? "Auto lasciata aperta" : "Car left open");
        add(m, DUE, it ? "Scadenze dell'auto" : "Car reminders");
        add(m, VERSION, it ? "Aggiornamenti di Fuel for my BMW" : "Fuel for my BMW updates");
        // Fino alla 1.8.4 gli aggiornamenti erano silenziosi, e l'importanza di una voce che esiste già non si può alzare.
        m.deleteNotificationChannel("aggiornamenti");
    }

    private static void add(NotificationManager m, String id, String name) {
        m.createNotificationChannel(new NotificationChannel(id, name, NotificationManager.IMPORTANCE_DEFAULT));
    }
}
