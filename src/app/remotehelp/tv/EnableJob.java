package app.remotehelp.tv;

import android.app.job.JobParameters;
import android.app.job.JobService;

public class EnableJob extends JobService {
    @Override
    public boolean onStartJob(JobParameters params) {
        Remote.ensure(this);
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
