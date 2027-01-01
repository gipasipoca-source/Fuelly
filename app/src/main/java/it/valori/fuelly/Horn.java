package it.valori.fuelly;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/** Due colpetti di clacson quando l'auto arriva, insieme ai due lampeggi. Il suono è calcolato qui: nessun file e nessuna registrazione altrui. */
final class Horn {
    static final int RATE = 44100;
    /** Inizio e durata dei colpetti in secondi, sui lampeggi di assets/index.html. */
    static final double[][] TOOTS = {{0.08, 0.15}, {0.52, 0.20}};
    /** Le due trombe di un clacson, in Hz, e quanto pesano le loro armoniche. */
    private static final double[] NOTES = {415, 503}, PARTIALS = {.55, 1, .8, .6, .38, .22, .12};

    private static AudioTrack track;
    /** Il volume su cui è stato preparato track. */
    private static int ready;

    private Horn() {
    }

    /**
     * Suona con il volume delle notifiche, non con quello di musica e video, abbassato di quanto scelto nell'app (volume, 0–100).
     * Non chiede l'audio per sé: la musica in riproduzione continua. Niente se il telefono è in silenzioso o in vibrazione; in "Non disturbare" solo se permesso (Sound).
     */
    static synchronized void play(Context c, int volume) {
        int usage = Sound.usage(c);
        if (usage == Sound.QUIET) return;
        try {
            if (track != null && ready != usage) {
                track.release();
                track = null;
            }
            if (track == null) {
                short[] s = samples();
                AudioTrack t = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                        .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(s.length * 2).build();
                if (t.write(s, 0, s.length) != s.length) {
                    t.release();
                    return;
                }
                track = t;
                ready = usage;
            }
            track.stop();
            track.reloadStaticData();
            // L'orecchio sente in modo logaritmico: al quadrato metà cursore suona circa come metà volume.
            track.setVolume(volume * volume / 10000f);
            track.play();
        } catch (RuntimeException e) {
            // audio occupato o non disponibile: l'auto arriva in silenzio
            if (track != null) track.release();
            track = null;
        }
    }

    static short[] samples() {
        double[] last = TOOTS[TOOTS.length - 1];
        double[] wave = new double[(int) ((last[0] + last[1] + .1) * RATE)];
        double peak = 0;
        for (double[] toot : TOOTS) {
            int from = (int) (toot[0] * RATE), n = (int) (toot[1] * RATE);
            for (int i = 0; i < n; i++) {
                double t = i / (double) RATE, v = 0;
                for (double note : NOTES) for (int k = 0; k < PARTIALS.length; k++) v += PARTIALS[k] * Math.sin(2 * Math.PI * note * (k + 1) * t + k * k);
                // Attacco e fine morbidi: senza si sentirebbe uno scatto.
                v *= Math.min(1, Math.min(t / .012, (n - 1 - i) / (.05 * RATE)));
                wave[from + i] = v;
                peak = Math.max(peak, Math.abs(v));
            }
        }
        short[] out = new short[wave.length];
        for (int i = 0; i < out.length; i++) out[i] = (short) Math.round(wave[i] / peak * .6 * Short.MAX_VALUE);
        return out;
    }
}
