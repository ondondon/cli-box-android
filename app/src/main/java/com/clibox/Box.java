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

public final class Box extends Application {
    final Handler ui=new Handler(Looper.getMainLooper());
    final ExecutorService executor=Executors.newSingleThreadExecutor();
    SharedPreferences prefs;
    Depot depot;
    Runner runner;
    Vault vault;
    volatile boolean busy, canceled;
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
    void clear() { output=""; loginUrl=""; deviceCode=""; status=""; error=false; }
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
    String signIn() throws Exception {
        network();
        try(Codex c=runner.codex(900)) {
            c.init();
            if(c.signedIn()) return "Codex 已經登入";
            c.login((url,code)->{
                URI uri=URI.create(url);
                if(!"https".equals(uri.getScheme()) || uri.getUserInfo()!=null ||
                    !Arrays.asList("auth.openai.com","chatgpt.com","www.chatgpt.com","openai.com").contains(uri.getHost()))
                    throw new IllegalArgumentException();
                ui.post(()->{
                    if(canceled) return;
                    loginUrl=url; deviceCode=code; status="只喺官方登入頁輸入以下裝置碼"; refresh();
                });
            });
            return "Codex 已登入";
        }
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
