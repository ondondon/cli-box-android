package com.clibox;

import android.app.job.*;
import android.content.ComponentName;
import java.util.concurrent.TimeUnit;

public final class Updates extends JobService {
    static final int ID=1707;
    private boolean running;
    static boolean set(Box box,boolean enabled) {
        JobScheduler js=box.getSystemService(JobScheduler.class);
        if(enabled) {
            JobInfo job=new JobInfo.Builder(ID,new ComponentName(box,Updates.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setRequiresCharging(true)
                .setRequiresStorageNotLow(true).setPersisted(true)
                .setPeriodic(TimeUnit.DAYS.toMillis(1)).build();
            if(js.schedule(job)!=JobScheduler.RESULT_SUCCESS) return false;
        } else js.cancel(ID);
        box.prefs.edit().putBoolean("auto",enabled).apply();
        return true;
    }
    @Override public boolean onStartJob(JobParameters params) {
        Box box=(Box)getApplication();
        if(!box.prefs.getBoolean("auto",false)) return false;
        running=box.submit("檢查已安裝工具",box::scheduleRun,ok->{
            if(running) jobFinished(params,false);
            running=false;
        });
        return running;
    }
    @Override public boolean onStopJob(JobParameters params) {
        if(running) ((Box)getApplication()).cancel();
        running=false;
        return false;
    }
}
