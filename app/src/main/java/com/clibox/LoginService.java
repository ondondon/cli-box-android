package com.clibox;

import android.app.*;
import android.content.Intent;
import android.os.IBinder;

/** Keeps the existing device login alive while the user is in the browser.
 * No second CLI, background sign-in or automatic restart. */
public final class LoginService extends Service {
    private static final String CHANNEL="device_login";
    static final int ID=1708;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        Box box=(Box)getApplication();
        try {
            NotificationManager manager=getSystemService(NotificationManager.class);
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                    "Codex 登入進度",NotificationManager.IMPORTANCE_LOW));
            Intent back=new Intent(this,MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent open=PendingIntent.getActivity(this,0,back,
                    PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n=new Notification.Builder(this,CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                    .setContentTitle("CLI Box · Codex 登入中")
                    .setContentText("完成瀏覽器授權後，按此返回 CLI Box")
                    .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
                    .setVisibility(Notification.VISIBILITY_PRIVATE).build();
            startForeground(ID,n);
            if(box.signingIn && !box.canceled) box.loginService=this;
            else finishLogin();
        } catch(RuntimeException unavailable) {
            stopSelf();
            box.loginProtectionUnavailable();
        }
        return START_NOT_STICKY;
    }

    void finishLogin() {
        Box box=(Box)getApplication();
        if(box.loginService==this) box.loginService=null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        Box box=(Box)getApplication();
        if(box.loginService==this) {
            box.loginService=null;
            box.loginProtectionUnavailable();
        }
        super.onDestroy();
    }
}
