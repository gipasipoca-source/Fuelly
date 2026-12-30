package it.valori.fuelly;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Aggiorna i prezzi e, se è collegata, l'auto in secondo piano, circa ogni 12 ore e solo con la rete, anche con l'app chiusa e dopo un riavvio. */
public class UpdateJob extends JobService {
    private static final int ID = 1;

    static void schedule(Context c) {
        JobScheduler s = c.getSystemService(JobScheduler.class);
        // Se è già programmato non si tocca: riprogrammarlo a ogni apertura farebbe ripartire le 12 ore da capo.
        if (s == null || s.getPendingJob(ID) != null) return;
        s.schedule(new JobInfo.Builder(ID, new ComponentName(c, UpdateJob.class))
                .setPeriodic(12 * 3600_000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build());
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        Store.refresh(this, true, ok -> Car.refresh(this, true, () -> {
            Car.remind(getApplicationContext());
            jobFinished(params, !ok);
        }));
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true; // interrotto (per esempio rete persa): Android riprova più tardi
    }
}
