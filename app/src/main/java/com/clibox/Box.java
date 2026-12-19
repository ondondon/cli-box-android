package com.clibox;

import android.app.*;
import android.content.*;
import android.net.*;
import android.os.*;
import java.io.*;
import java.net.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import static com.clibox.Depot.*;
import static com.clibox.Archives.check;

public class Box extends Application {
    final Handler ui=new Handler(Looper.getMainLooper());
    final ExecutorService executor=Executors.newSingleThreadExecutor();
    SharedPreferences prefs;
    Depot depot;
    Runner runner;
    Vault vault;
    volatile boolean busy, canceled;
    static final String PENDING="codex_login_pending";
    static final String HANDLED_UPGRADE="codex_alpha3_checked";
    boolean signingIn, checkingLogin, loginNotice, protectionUnavailable;
    LoginService loginService;
    private volatile Thread worker;
    private Runnable watch;
    String status="", output="", loginUrl="", deviceCode="";
    boolean error;
    interface Task { String run() throws Exception; }
    @Override public void onCreate() {
        super.onCreate();
        prefs=getSharedPreferences("box",MODE_PRIVATE);
        vault=new Vault(this);
        depot=new Depot(getFilesDir(),this::progress);
        runner=new Runner(depot);
        // A killed download is never activated or resumed without an explicit request.
        executor.execute(()->{
            try {
                remove(new File(depot.base,"incoming"));
                remove(new File(depot.base,"runtime-stage"));
                for(Tool t:Tool.values()) remove(new File(depot.dir(t),"stage"));
            } catch(IOException ignored) {}
        });
    }
    void watch(Runnable listener) { watch=listener; }
    void unwatch(Runnable listener) { if(watch==listener) watch=null; }
    void refresh() { if(watch!=null) watch.run(); }
    void progress(String msg) { ui.post(()->{if(!canceled){status=msg; refresh();}}); }
    void display(String value) { ui.post(()->{if(!canceled){output=value; refresh();}}); }
    void clear() { loginNotice=false; output=""; loginUrl=""; deviceCode=""; status=""; error=false; }
    boolean submit(String initial,Task task,Consumer<Boolean> done) {
        if(busy) return false;
        clear(); busy=true; canceled=false; status=initial; refresh();
        executor.execute(()->{
            worker=Thread.currentThread();
            String result;
            boolean failed=false;
            try {
                if(canceled) throw new InterruptedException();
                result=task.run();
            } catch(Exception e) {
                failed=true;
                if(e instanceof UnknownHostException || e instanceof SocketTimeoutException)
                    result="暫時連線唔到，請檢查網絡再試";
                else if(e instanceof IOException && e.getMessage()!=null && e.getMessage().matches("(?s)^[\\p{IsHan}].{1,110}$"))
                    result=e.getMessage();
                else result="操作未完成 · "+e.getClass().getSimpleName();
            } finally {
                worker=null;
                Thread.interrupted();
            }
            final String note=result;
            final boolean ok=!failed;
            ui.post(()->{
                busy=false; loginUrl=""; deviceCode="";
                error=!ok || canceled;
                status=canceled?"已取消":note;
                if(error) output="";
                if(done!=null) done.accept(!error);
                refresh();
            });
        });
        return true;
    }
    void cancel() {
        if(!busy) return;
        canceled=true; status="停止中…"; output=""; loginUrl=""; deviceCode="";
        if(signingIn) {
            prefs.edit().remove(PENDING).apply();
            if(loginService!=null) loginService.finishLogin();
        }
        Thread thread=worker;
        if(thread!=null) thread.interrupt();
        java.lang.Process p=runner.active;
        if(p!=null) runner.timer.execute(()->Runner.stop(p));
        refresh();
    }
    String version(Tool t) { return depot.versions(t)[0]; }
    boolean installed(Tool t) { return !version(t).isEmpty(); }
    String model(Tool t) { return prefs.getString("model_"+t.id,""); }
    String install(Tool t,boolean manual) throws Exception {
        check(Arrays.asList(Build.SUPPORTED_64_BIT_ABIS).contains("arm64-v8a"),"需要 ARM64 手機");
        boolean changed=depot.install(t,manual,runner::probe);
        return t.title+(changed?" 已安裝  ":" 已是最新版本  ")+version(t);
    }
    void network() throws Exception {
        ConnectivityManager cm=getSystemService(ConnectivityManager.class);
        LinkProperties lp=cm.getLinkProperties(cm.getActiveNetwork());
        StringBuilder dns=new StringBuilder();
        if(lp!=null) for(InetAddress ip:lp.getDnsServers()) {
            if(!ip.isAnyLocalAddress() && !ip.isLoopbackAddress())
                dns.append("nameserver ").append(ip.getHostAddress()).append('\n');
        }
        check(dns.length()>0,"未能取得網絡 DNS");
        runner.dns=dns.toString();
        KeyStore ks=KeyStore.getInstance("AndroidCAStore"); ks.load(null);
        StringBuilder pem=new StringBuilder();
        for(String name:Collections.list(ks.aliases())) {
            if(!name.startsWith("system:")) continue;
            pem.append("-----BEGIN CERTIFICATE-----\n")
                .append(Base64.getMimeEncoder(64,new byte[]{10}).encodeToString(ks.getCertificate(name).getEncoded()))
                .append("\n-----END CERTIFICATE-----\n");
        }
        check(pem.length()>0,"無法載入系統憑證");
        write(new File(depot.env,"root/etc/ssl/certs/ca-certificates.crt"),pem.toString());
    }
    Codex openSession(int seconds) throws Exception { return runner.codex(seconds); }

    void beginLogin() {
        if(busy) return;
        signingIn=true;
        protectionUnavailable=false;
        if(!submit("向 Codex 取得裝置碼",this::signIn,ok->{
            signingIn=false;
            if(loginService!=null) loginService.finishLogin();
            loginNotice=!canceled;
            // If the browser is still visible, retain the marker until the result is seen.
            if(watch!=null || canceled) prefs.edit().remove(PENDING).apply();
        })) { signingIn=false; return; }
        try {
            startForegroundService(new Intent(this,LoginService.class));
        } catch(RuntimeException unavailable) {
            loginProtectionUnavailable();
        }
    }

    void loginProtectionUnavailable() {
        if(!signingIn || canceled) return;
        protectionUnavailable=true;
        if(!deviceCode.isEmpty()) {
            status=devicePrompt();
            refresh();
        }
    }
    String devicePrompt() {
        return protectionUnavailable
            ? "系統未能保護背景登入，請完成驗證後盡快返回。只在官方登入頁輸入裝置碼。"
            : "只喺官方登入頁輸入以下裝置碼";
    }

    String signIn() throws Exception {
        network();
        Codex.deviceSession(this::openSession,(url,code)->{
            URI uri=URI.create(url);
            if(!"https".equals(uri.getScheme()) || uri.getUserInfo()!=null ||
                !Arrays.asList("auth.openai.com","chatgpt.com","www.chatgpt.com","openai.com").contains(uri.getHost()))
                throw new IllegalArgumentException();
            // Only persist a timestamp. Neither the URL nor the code is saved.
            if(canceled) return;
            boolean saved=prefs.edit().putLong(PENDING,System.currentTimeMillis())
                    .putBoolean(HANDLED_UPGRADE,true).commit();
            ui.post(()->{
                if(canceled) { prefs.edit().remove(PENDING).apply(); return; }
                if(!saved) protectionUnavailable=true;
                loginUrl=url; deviceCode=code; status=devicePrompt(); refresh();
            });
        },()->canceled || Thread.currentThread().isInterrupted(),()->ui.post(()->{
            if(canceled) return;
            deviceCode=""; loginUrl=""; status="確認手機有冇保存 Codex 登入…"; refresh();
        }));
        return "Codex 已登入，手機已保存登入資料";
    }

    String checkAccount(boolean interrupted) throws Exception {
        // account/read with refreshToken=false can inspect locally stored state offline.
        try { network(); } catch(IOException offline) { runner.dns=""; }
        if(Codex.savedAccount(this::openSession)) return "Codex 已登入，毋須重新輸入裝置碼";
        return interrupted ? "上次登入中斷，手機未有可用登入。請按「登入 ChatGPT」取得新裝置碼。"
                           : "手機未有可用的 Codex 登入";
    }

    private String previousExit(long since) {
        if(Build.VERSION.SDK_INT<30 || since<=0) return "";
        try {
            ActivityManager am=getSystemService(ActivityManager.class);
            for(ApplicationExitInfo exit:am.getHistoricalProcessExitReasons(getPackageName(),0,8)) {
                if(exit.getTimestamp()<since || !getPackageName().equals(exit.getProcessName())) continue;
                switch(exit.getReason()) {
                    case ApplicationExitInfo.REASON_LOW_MEMORY: return "系統記錄上次因記憶體不足而關閉 App。\n";
                    case ApplicationExitInfo.REASON_CRASH:
                    case ApplicationExitInfo.REASON_CRASH_NATIVE: return "系統記錄上次 App 發生崩潰。\n";
                    case ApplicationExitInfo.REASON_ANR: return "系統記錄上次 App 沒有回應。\n";
                    default: return "";
                }
            }
        } catch(RuntimeException unavailable) { /* Some devices do not expose exit history. */ }
        return "";
    }

    // Called only by the foreground activity. Never restart a browser flow automatically.
    boolean resumeLogin() {
        if(signingIn || checkingLogin) return true;
        if(loginNotice) {
            prefs.edit().remove(PENDING).apply();
            return true;
        }
        if(busy || !installed(Tool.CODEX)) return false;
        boolean pending=prefs.contains(PENDING);
        long since=prefs.getLong(PENDING,0);
        boolean upgrade=!prefs.getBoolean(HANDLED_UPGRADE,false) &&
                new File(depot.dir(Tool.CODEX),"home/.codex/auth.json").isFile();
        if(!pending && !upgrade) return false;
        // Consume before opening the CLI to prevent a restart loop on incompatible devices.
        prefs.edit().putBoolean(HANDLED_UPGRADE,true).remove(PENDING).apply();
        checkingLogin=submit("檢查上次 Codex 登入…",()->previousExit(since)+checkAccount(pending),ok->{
            checkingLogin=false;
            loginNotice=!canceled;
        });
        return checkingLogin;
    }

    List<String> models() throws Exception {
        network();
        try(Codex c=runner.codex(55)) { c.init(); return c.models(); }
    }
    String ask(Tool t,String text,Consumer<String> reply) throws Exception {
        network();
        String model=model(t),answer;
        if(t==Tool.CODEX) {
            try(Codex c=runner.codex(200)) { c.init(); answer=c.analyze(text,model,reply); }
        } else {
            String secret=vault.get(t);
            List<String> args=new ArrayList<>();
            if(t==Tool.CLAUDE) {
                args.addAll(Arrays.asList("-p","--tools","","--disable-slash-commands","--no-session-persistence"));
                if(!model.isEmpty()) args.addAll(Arrays.asList("--model",model));
            } else {
                check(model.matches("opencode/[a-zA-Z0-9._-]+"),"請先設定 Zen 模型名稱");
                args.addAll(Arrays.asList("run","--pure","--model",model));
            }
            answer=runner.run(t,runner.current(t),args,200,null,text,secret);
            check(!answer.contains(secret) && !answer.isEmpty(),"未取得有效回覆");
        }
        reply.accept(answer);
        return "分析完成";
    }
    String scheduleRun() throws Exception {
        int checked=0, changed=0, failed=0;
        for(Tool t:Tool.values()) {
            if(!prefs.getBoolean("auto",false) || canceled) break;
            if(!installed(t)) continue;
            checked++;
            try { if(depot.install(t,false,runner::probe)) changed++; }
            catch(Exception ex) { failed++; }
        }
        String summary="已檢查 "+checked+" 款，更新 "+changed+" 款，失敗 "+failed+" 款";
        prefs.edit().putString("last",summary).putLong("when",System.currentTimeMillis()).apply();
        return summary;
    }
}
