package com.clibox;

import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.Looper;
import android.view.*;
import android.widget.Button;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static com.clibox.Codex.obj;
import static com.clibox.Depot.Tool.CODEX;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,33},application=LoginReturnTest.Fixture.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class LoginReturnTest {
    public static class Fixture extends Box {
        final Queue<Codex> clients=new ArrayDeque<>();
        final List<Integer> connections=new ArrayList<>();
        @Override void network() {} // No network or real accounts.
        @Override Codex openSession(int seconds) {
            connections.add(seconds);
            return clients.remove();
        }
    }
    Fixture box;
    static String lines(JSONObject... events) {
        StringBuilder s=new StringBuilder();
        for(JSONObject j:events) s.append(j).append('\n');
        return s.toString();
    }
    static Codex fake(String text) {
        return new Codex(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)),
                new ByteArrayOutputStream(),()->{});
    }
    static String account(boolean signed) throws Exception {
        return lines(obj("id",1,"result",obj()),obj("id",2,"result",
                obj("account",signed?obj("type","chatgpt"):JSONObject.NULL)));
    }
    static String device() throws Exception {
        return account(false)+lines(obj("id",3,"result",obj("userCode","MOCK-CODE",
            "verificationUrl","https://auth.openai.com/device","loginId","mock")));
    }
    static String complete(Object id) throws Exception {
        return lines(obj("method","account/login/completed","params",obj("loginId",id,"success",true)));
    }
    @Before public void setup() throws Exception {
        box=(Fixture)RuntimeEnvironment.getApplication();
        if(Build.VERSION.SDK_INT>=31)
            shadowOf(box).grantPermissions(android.Manifest.permission.HIDE_OVERLAY_WINDOWS);
        drain();
        File exe=box.depot.binary(CODEX,"1.0.0");
        exe.getParentFile().mkdirs();
        Depot.write(exe,"test fixture only");
        assertTrue(exe.setExecutable(true));
        box.depot.select(CODEX,"1.0.0","");
    }
    void drain() throws Exception {
        box.executor.submit(()->{}).get(10,TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
    }
    Button button(View v,String text) {
        if(v instanceof Button && text.contentEquals(((Button)v).getText())) return (Button)v;
        if(v instanceof ViewGroup) {
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++) {
                Button b=button(g.getChildAt(i),text);
                if(b!=null) return b;
            }
        }
        return null;
    }

    @Test public void browserRoundTripKeepsSingleSignInAndStopsNotification() throws Exception {
        CountDownLatch waiting=new CountDownLatch(1),accepted=new CountDownLatch(1);
        InputStream input=new SequenceInputStream(
            new ByteArrayInputStream(device().getBytes(StandardCharsets.UTF_8)),
            new ByteArrayInputStream(complete("mock").getBytes(StandardCharsets.UTF_8)) {
                @Override public synchronized int read(byte[] b,int off,int len) {
                    waiting.countDown();
                    try {assertTrue(accepted.await(12,TimeUnit.SECONDS));}
                    catch(InterruptedException e){throw new AssertionError(e);}
                    return super.read(b,off,len);
                }
            });
        box.clients.add(new Codex(input,new ByteArrayOutputStream(),()->{}));
        box.clients.add(fake(account(true)));
        try(var ctl=Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity screen=ctl.get();
            screen.navigate(0,CODEX);
            box.beginLogin();
            Intent serviceIntent=shadowOf(box).getNextStartedService();
            assertEquals(LoginService.class.getName(),serviceIntent.getComponent().getClassName());
            LoginService service=Robolectric.buildService(LoginService.class).create().get();
            assertEquals(Service.START_NOT_STICKY,service.onStartCommand(serviceIntent,0,1));
            assertTrue(waiting.await(10,TimeUnit.SECONDS));
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(box.prefs.contains(Box.PENDING));
            assertFalse(box.prefs.getAll().toString().contains("MOCK-CODE"));
            Notification notice=shadowOf(service).getLastForegroundNotification();
            assertNotNull(notice.contentIntent);
            assertFalse(notice.extras.toString().contains("MOCK-CODE"));
            assertFalse(notice.extras.toString().contains("auth.openai.com"));
            button(screen.page,"前往官方登入頁").performClick();
            Intent browser=shadowOf(screen).getNextStartedActivity();
            assertEquals(Intent.ACTION_VIEW,browser.getAction());
            assertTrue((browser.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK)!=0);
            ctl.pause().stop();
            accepted.countDown();
            drain();
            assertFalse(box.busy);
            assertTrue(shadowOf(service).isForegroundStopped());
            assertTrue(shadowOf(service).isStoppedBySelf());
            assertTrue(box.prefs.contains(Box.PENDING));
            ctl.restart().start().resume().visible();
            assertEquals(CODEX,screen.focus);
            assertTrue(box.status.contains("已登入"));
            assertFalse(box.prefs.contains(Box.PENDING));
            assertNull(button(screen.page,"複製"));
            assertEquals(Arrays.asList(900,45),box.connections);
            service.onDestroy();
        } finally { accepted.countDown(); }
    }

    @Test public void appRestartChecksSavedAccountOnceWithoutNewCode() throws Exception {
        box.prefs.edit().putLong(Box.PENDING,1L).commit();
        box.clients.add(fake(account(true)));
        try(var ctl=Robolectric.buildActivity(MainActivity.class).setup()) {
            drain();
            assertEquals(CODEX,ctl.get().focus);
            assertTrue(box.status.contains("已登入"));
            assertTrue(box.deviceCode.isEmpty());
            assertFalse(box.prefs.contains(Box.PENDING));
            ctl.pause().stop().restart().start().resume().visible();
            assertEquals(Collections.singletonList(45),box.connections);
        }
    }

    @Test public void oldInstallChecksTheCliAndNeverTrustsFilePresence() throws Exception {
        File marker=new File(box.depot.dir(CODEX),"home/.codex/auth.json");
        marker.getParentFile().mkdirs();
        Depot.write(marker,"{}");
        box.clients.add(fake(account(false)));
        assertTrue(box.resumeLogin());
        drain();
        assertTrue(box.status.contains("未有可用"));
        box.clear();
        assertFalse(box.resumeLogin());
        assertEquals(Collections.singletonList(45),box.connections);
    }

    @Test @Config(sdk=33) public void recoveryShowsOnlyTheRelevantSystemReason() throws Exception {
        var am=shadowOf(box.getSystemService(android.app.ActivityManager.class));
        am.addApplicationExitInfo(org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder
                .newBuilder().setPid(101).setProcessName(box.getPackageName()).setTimestamp(200)
                .setReason(android.app.ApplicationExitInfo.REASON_LOW_MEMORY)
                .setDescription("private details").build());
        box.prefs.edit().putLong(Box.PENDING,100).commit();
        box.clients.add(fake(account(false)));
        assertTrue(box.resumeLogin());
        drain();
        assertTrue(box.status.contains("記憶體不足"));
        assertFalse(box.status.contains("private details"));
        assertTrue(box.status.contains("新裝置碼"));
    }

    @Test public void recreatedActivityUsesTheSamePendingLogin() {
        box.busy=true;
        box.signingIn=true;
        box.status="等待授權";
        box.deviceCode="MOCK-CODE";
        try(var ctl=Robolectric.buildActivity(MainActivity.class).setup()) {
            ctl.recreate();
            assertEquals(CODEX,ctl.get().focus);
            assertNotNull(button(ctl.get().page,"複製"));
            ctl.get().onBackPressed();
            assertFalse(ctl.get().isFinishing());
            assertTrue(box.connections.isEmpty());
        }
    }

    @Test public void refusedLoginDoesNotTriggerAnotherSession() throws Exception {
        box.clients.add(fake(device()+lines(obj("method","account/login/completed",
                "params",obj("success",false,"loginId","mock")))));
        assertThrows(IOException.class,box::signIn);
        assertEquals(Collections.singletonList(900),box.connections);
    }

    @Test public void completionAloneDoesNotProveLogin() throws Exception {
        box.clients.add(fake(device()+complete("mock")));
        box.clients.add(fake(account(false)));
        assertThrows(IOException.class,box::signIn);
        assertEquals(Arrays.asList(900,45),box.connections);
    }

    @Test public void successfulCompletionWithoutIdRequiresSavedSession() throws Exception {
        box.clients.add(fake(device()+complete(JSONObject.NULL)));
        box.clients.add(fake(account(true)));
        assertTrue(box.signIn().contains("已登入"));
        assertEquals(Arrays.asList(900,45),box.connections);
    }

    @Test public void closedPipeCanRecoverPersistedAccount() throws Exception {
        box.clients.add(fake(device()));
        box.clients.add(fake(account(true)));
        assertTrue(box.signIn().contains("已登入"));
        assertEquals(Arrays.asList(900,45),box.connections);
    }

    @Test public void cancellationRemovesNotificationAndRecoveryMarker() throws Exception {
        box.signingIn=true; box.busy=true;
        box.prefs.edit().putLong(Box.PENDING,1L).commit();
        LoginService service=Robolectric.buildService(LoginService.class).create().get();
        service.onStartCommand(new Intent(),0,1);
        box.cancel();
        assertTrue(shadowOf(service).isStoppedBySelf());
        assertFalse(box.prefs.contains(Box.PENDING));
        service.onDestroy();
    }
}
