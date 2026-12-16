package de.dticket.bahn;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Aktualisiert alle Widgets etwa alle 15 Minuten, das ist der kürzeste Abstand, den Android erlaubt. */
public class RefreshJob extends JobService {
    private static final int ID = 1;

    static void schedule(Context c) {
        JobScheduler s = c.getSystemService(JobScheduler.class);
        for (JobInfo j : s.getAllPendingJobs()) if (j.getId() == ID) return;
        s.schedule(new JobInfo.Builder(ID, new ComponentName(c, RefreshJob.class)).setPeriodic(15 * 60 * 1000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
    }

    static void cancel(Context c) { c.getSystemService(JobScheduler.class).cancel(ID); }

    @Override public boolean onStartJob(final JobParameters params) {
        new Thread(new Runnable() {
            @Override public void run() {
                new Store(RefreshJob.this, 0).refreshPin();
                for (int id : BahnWidget.ids(RefreshJob.this)) {
                    new Store(RefreshJob.this, id).shown().refresh();
                    BahnWidget.draw(RefreshJob.this, id, false);
                }
                jobFinished(params, false);
            }
        }).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return false; }
}
