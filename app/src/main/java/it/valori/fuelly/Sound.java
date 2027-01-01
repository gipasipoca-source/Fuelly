package it.valori.fuelly;

import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.provider.Settings.Global;

/** Su quale volume suonano voce e clacson: quello delle notifiche, oppure quello delle sveglie in "Non disturbare" se lo si è permesso. */
final class Sound {
    /** Non si suona. */
    static final int QUIET = 0;

    private Sound() {
    }

    static int usage(Context c) {
        AudioManager m = c.getSystemService(AudioManager.class);
        NotificationManager n = c.getSystemService(NotificationManager.class);
        if (m == null || n == null) return QUIET;
        int filter = n.getCurrentInterruptionFilter();
        // In "Non disturbare" Android può dire "silenzioso" anche se la suoneria è normale: vale quella scelta sul telefono.
        int chosen = filter == NotificationManager.INTERRUPTION_FILTER_PRIORITY ? read(c, Global.MODE_RINGER) : read(c, "zen_mode_ringer_level");
        int usage = usage(filter, m.getRingerMode(), chosen, new Settings(c).dnd());
        return usage == AudioAttributes.USAGE_ALARM && m.getStreamVolume(AudioManager.STREAM_ALARM) == 0 ? QUIET : usage;
    }

    /** -1 se il telefono non lo fa sapere. */
    private static int read(Context c, String key) {
        try {
            return Global.getInt(c.getContentResolver(), key, -1);
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /** filter: stato di "Non disturbare"; ringer: suoneria secondo Android; chosen: suoneria scelta sul telefono o -1; allowed: permesso dato nell'app. */
    static int usage(int filter, int ringer, int chosen, boolean allowed) {
        switch (filter) {
            case NotificationManager.INTERRUPTION_FILTER_PRIORITY:
            case NotificationManager.INTERRUPTION_FILTER_ALARMS:
                return allowed && (chosen == AudioManager.RINGER_MODE_NORMAL || chosen == -1 && ringer != AudioManager.RINGER_MODE_VIBRATE) ? AudioAttributes.USAGE_ALARM : QUIET;
            case NotificationManager.INTERRUPTION_FILTER_NONE:
                return QUIET; // silenzio totale: Android ferma anche le sveglie
            default:
                return ringer == AudioManager.RINGER_MODE_NORMAL ? AudioAttributes.USAGE_NOTIFICATION : QUIET;
        }
    }
}
