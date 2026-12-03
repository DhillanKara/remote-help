package app.remotehelp.tv;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    static final int RETRY_JOB = 1;
    static final int WATCHDOG_JOB = 2;
    static final long WATCHDOG_PERIOD_MS = 15 * 60 * 1000L;

    @Override
    public void onReceive(Context context, Intent intent) {
        Remote.ensure(context);
        scheduleRetry(context);
        scheduleWatchdog(context);
    }

    /** One more try once the network is up, since Wi-Fi is often not ready at boot. */
    static void scheduleRetry(Context c) {
        JobInfo job = new JobInfo.Builder(RETRY_JOB, new ComponentName(c, EnableJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(false)
                .build();
        c.getSystemService(JobScheduler.class).schedule(job);
    }

    /** Re-checks debugging and the VPN every 15 minutes. Kept if already scheduled. */
    static void scheduleWatchdog(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js.getPendingJob(WATCHDOG_JOB) != null) return;
        JobInfo job = new JobInfo.Builder(WATCHDOG_JOB, new ComponentName(c, EnableJob.class))
                .setPeriodic(WATCHDOG_PERIOD_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build();
        js.schedule(job);
    }
}
