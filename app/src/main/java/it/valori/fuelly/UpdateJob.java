package it.valori.fuelly;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** In secondo piano, solo con la rete, anche con l'app chiusa e dopo un riavvio: i prezzi circa ogni 12 ore, l'auto (se collegata) circa ogni 3, le versioni nuove di Fuelly circa ogni 6. */
public class UpdateJob extends JobService {
    private static final int PRICES = 1, CAR = 2;

    static void schedule(Context c) {
        JobScheduler s = c.getSystemService(JobScheduler.class);
        if (s == null) return;
        plan(c, s, PRICES, 12);
        // Il serbatoio può scendere in mezza giornata: per avvisare in tempo l'auto si legge più spesso.
        plan(c, s, CAR, 3);
    }

    private static void plan(Context c, JobScheduler s, int id, int hours) {
        // Se è già programmato non si tocca: riprogrammarlo a ogni apertura farebbe ripartire l'attesa da capo.
        if (s.getPendingJob(id) != null) return;
        s.schedule(new JobInfo.Builder(id, new ComponentName(c, UpdateJob.class))
                .setPeriodic(hours * 3600_000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build());
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        boolean prices = params.getJobId() == PRICES;
        Store.refresh(this, prices, ok -> Car.refresh(this, prices ? 0 : Car.STALE, () -> {
            Car.remind(getApplicationContext());
            Car.remindServices(getApplicationContext());
            Update.check(this, false, () -> {
                Update.remind(getApplicationContext());
                Widget.draw(this, () -> jobFinished(params, prices && !ok));
            });
        }));
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true; // interrotto (per esempio rete persa): Android riprova più tardi
    }
}
