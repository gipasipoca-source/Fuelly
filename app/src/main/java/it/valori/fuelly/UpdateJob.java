package it.valori.fuelly;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** In secondo piano, solo con la rete, anche con l'app chiusa e dopo un riavvio: i prezzi circa ogni 12 ore, l'auto (se collegata) circa ogni ora, le versioni nuove di Fuelly circa ogni ora. */
public class UpdateJob extends JobService {
    private static final int PRICES = 1, CAR = 2, SOON = 3, VERSION = 5;
    private static volatile int running;

    static void schedule(Context c) {
        JobScheduler s = c.getSystemService(JobScheduler.class);
        if (s == null) return;
        plan(c, s, PRICES, 12);
        // Una richiesta a BMW ogni ora: quelle in più passano da CarData.spare, così il limite del giorno basta fino a sera.
        plan(c, s, CAR, 1);
        plan(c, s, VERSION, 1);
    }

    private static void plan(Context c, JobScheduler s, int id, int hours) {
        // Se è già programmato così non si tocca: riprogrammarlo a ogni apertura farebbe ripartire l'attesa da capo.
        JobInfo now = s.getPendingJob(id);
        if (now != null && now.getIntervalMillis() == hours * 3600_000L) return;
        s.schedule(new JobInfo.Builder(id, new ComponentName(c, UpdateJob.class))
                .setPeriodic(hours * 3600_000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build());
    }

    /** Una lettura in più tra qualche minuto. Due numeri a turno: riprogrammare il lavoro in corso lo fermerebbe. */
    static void soon(Context c, int minutes) {
        JobScheduler s = c.getSystemService(JobScheduler.class);
        if (s == null) return;
        int id = running == SOON ? SOON + 1 : SOON;
        if (running != SOON + 1) s.cancel(SOON + 1);
        s.schedule(new JobInfo.Builder(id, new ComponentName(c, UpdateJob.class))
                .setMinimumLatency(minutes * 60_000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build());
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        // Solo la domanda a GitHub: prezzi e auto hanno i loro tempi, e BMW concede 50 richieste al giorno.
        if (params.getJobId() == VERSION) {
            Update.ran(this);
            Update.check(this, false, () -> {
                Update.remind(getApplicationContext());
                jobFinished(params, false);
            });
            return true;
        }
        if (params.getJobId() >= SOON) running = params.getJobId();
        boolean prices = params.getJobId() == PRICES;
        Store.refresh(this, prices, ok -> Car.refresh(this, params.getJobId() >= SOON ? 5 * 60_000L : Car.STALE, () -> {
            Car.remind(getApplicationContext());
            Car.remindOpen(getApplicationContext());
            Car.remindServices(getApplicationContext());
            Update.check(this, false, () -> {
                Update.remind(getApplicationContext());
                Widget.draw(this, () -> {
                    if (running == params.getJobId()) running = 0;
                    jobFinished(params, prices && !ok);
                });
            });
        }));
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        if (running == params.getJobId()) running = 0;
        return true; // interrotto (per esempio rete persa): Android riprova più tardi
    }
}
