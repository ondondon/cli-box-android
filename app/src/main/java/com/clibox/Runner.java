package com.clibox;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import static com.clibox.Depot.*;
import static com.clibox.Archives.check;

final class Runner {
    final Depot depot;
    final ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor(r->{
        Thread t=new Thread(r); t.setDaemon(true); return t;
    });
    volatile Process active;
    String dns="";
    Runner(Depot depot) { this.depot=depot; }

    Process start(Tool t,File folder,List<String> args,int seconds,boolean merged,String apiKey) throws IOException {
        File env=depot.env,root=new File(env,"root"),home=new File(depot.dir(t),"home");
        check(home.isDirectory() || home.mkdirs(),"未能建立私人目錄");
        if(t==Tool.CODEX) new File(home,".codex").mkdirs();
        File work=new File(root,"work"), scratch=new File(root,"tmp");
        remove(scratch); check(scratch.mkdir(),"未能建立暫存目錄");
        remove(work); check(work.mkdir(),"未能建立工作目錄");
        write(new File(root,"etc/resolv.conf"),dns);
        List<String> cmd=new ArrayList<>(Arrays.asList(new File(env,"proot").getPath(),
            "--kill-on-exit","-0","-r",root.getPath(),"-b","/dev","-b","/proc","-b","/sys",
            "-b",home.getPath()+":/home","-b",folder.getPath()+":/opt","-w","/work",
            "/bin/env","-i","HOME=/home","PATH=/bin:/opt","TMPDIR=/tmp","USER=root",
            "SHELL=/bin/sh","TERM=dumb","LANG=C.UTF-8","NO_COLOR=1","BROWSER=/bin/false",
            "SSL_CERT_FILE=/etc/ssl/certs/ca-certificates.crt","CODEX_HOME=/home/.codex",
            "DISABLE_AUTOUPDATER=1","CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC=1",
            "OPENCODE_DISABLE_AUTOUPDATE=true","OPENCODE_DISABLE_DEFAULT_PLUGINS=true",
            "OPENCODE_DISABLE_MODELS_FETCH=true","OPENCODE_PERMISSION={\"*\":\"deny\"}"));
        if(apiKey!=null) {
            // env -i would discard the key. Transfer it through a pipe into the fixed shell script.
            String envName=t==Tool.CLAUDE?"ANTHROPIC_API_KEY":"OPENCODE_API_KEY";
            cmd.addAll(Arrays.asList("/bin/sh","-c","IFS= read -r "+envName+" || exit 1; export "+envName+"; exec \"$@\"","clibox"));
        }
        cmd.add("/opt/"+t.id); cmd.addAll(args);
        ProcessBuilder pb=new ProcessBuilder(cmd).directory(env);
        pb.environment().clear();
        pb.environment().put("LD_LIBRARY_PATH",env.getPath());
        pb.environment().put("PROOT_LOADER",new File(env,"loader").getPath());
        pb.environment().put("PROOT_TMP_DIR",env.getPath());
        pb.environment().put("PROOT_NO_SECCOMP","1");
        pb.redirectErrorStream(merged);
        if(!merged) pb.redirectError(new File("/dev/null"));
        if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        Process proc=pb.start();
        active=proc;
        timer.schedule(()->{if(proc.isAlive()) stop(proc);},seconds,TimeUnit.SECONDS);
        if(Thread.currentThread().isInterrupted()) { stop(proc); throw new InterruptedIOException(); }
        if(apiKey!=null) {
            try {
                proc.getOutputStream().write((apiKey+"\n").getBytes(StandardCharsets.UTF_8));
                proc.getOutputStream().flush();
            } catch(IOException e) {
                stop(proc); active=null; throw e;
            }
        }
        return proc;
    }
    static void stop(Process p) {
        if(p==null) return;
        p.destroy();
        try { if(!p.waitFor(900,TimeUnit.MILLISECONDS)) p.destroyForcibly(); }
        catch(InterruptedException e) { p.destroyForcibly(); Thread.currentThread().interrupt(); }
    }
    File current(Tool t) throws IOException {
        String v=depot.versions(t)[0]; check(!v.isEmpty(),"請先安裝 "+t.title);
        return depot.binary(t,v).getParentFile();
    }
    static String plain(String text) {
        return text.replaceAll("\u001b\\[[0-9;?]*[ -/]*[@-~]","")
            .replaceAll("[\\p{Cntrl}&&[^\n\t]]","").trim();
    }
    String run(Tool t,File folder,List<String> args,int seconds,Consumer<String> progress,
               String input,String apiKey) throws Exception {
        Process proc=start(t,folder,args,seconds,true,apiKey);
        try {
            try(OutputStream out=proc.getOutputStream()) {
                if(input!=null) out.write((input+"\n").getBytes(StandardCharsets.UTF_8));
            }
            Reader in=new InputStreamReader(proc.getInputStream(),StandardCharsets.UTF_8);
            char[] chunk=new char[2048];
            StringBuilder text=new StringBuilder();
            for(int n;(n=in.read(chunk))!=-1;) {
                check(text.length()+n<=120000,"輸出過長，已停止");
                text.append(chunk,0,n);
                if(progress!=null) progress.accept(plain(text.toString()));
            }
            int exit=proc.waitFor();
            check(exit==0,"執行未完成 ("+exit+")，請檢查登入、網絡或手機相容性");
            return plain(text.toString());
        } finally { stop(proc); active=null; }
    }
    void probe(Tool t,File folder,String v) throws Exception {
        String result=run(t,folder,Collections.singletonList("--version"),45,null,null,null);
        check(result.contains(v),"版本檢查失敗，未啟用新版");
    }
    String command(Tool t,int seconds,Consumer<String> onText,String...args) throws Exception {
        return run(t,current(t),Arrays.asList(args),seconds,onText,null,null);
    }
    Codex codex(int seconds) throws Exception {
        List<String> args=new ArrayList<>(Arrays.asList("app-server","-c","web_search=\"disabled\"",
            "-c","analytics.enabled=false","-c","check_for_update_on_startup=false"));
        for(String feature:new String[]{"shell_tool","unified_exec","shell_snapshot","apps","plugins",
            "multi_agent","browser_use","computer_use","code_mode_host","code_mode_prewarm"})
            args.addAll(Arrays.asList("--disable",feature));
        Process p=start(Tool.CODEX,current(Tool.CODEX),args,seconds,false,null);
        return new Codex(p.getInputStream(),p.getOutputStream(),()->{stop(p);active=null;});
    }
}
