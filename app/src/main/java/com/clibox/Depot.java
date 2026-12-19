package com.clibox;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import java.util.function.Consumer;
import static com.clibox.Archives.*;

class Depot {
    enum Tool {
        CODEX("Codex","codex","@openai/codex","vendor/aarch64-unknown-linux-musl/bin/codex"),
        CLAUDE("Claude Code","claude","@anthropic-ai/claude-code-linux-arm64","claude"),
        OPEN("OpenCode","opencode","opencode-linux-arm64","bin/opencode");
        final String title, id, pkg, path;
        Tool(String title,String id,String pkg,String path) {
            this.title=title; this.id=id; this.pkg=pkg; this.path=path;
        }
    }

    static final String REG="https://registry.npmjs.org/";
    static final String APT="https://packages.termux.dev/apt/termux-main/pool/main/";
    static final String PREFIX="data/data/com.termux/files/usr/";
    static final String DEBIAN="https://raw.githubusercontent.com/debuerreotype/docker-debian-artifacts/"
        +"c6456e3451089a15330de6fa33c75d47fa1ef247/trixie/slim/oci/blobs/rootfs.tar.gz";
    static final String KEY="MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEY6Ya7W++7aUPzvMTrezH6Ycx3c+HOKYCcNGybJZSCJq/fd7Qa8uuAKtdIkUQtQiEKERhAmE5lMMJhP8OkDOa2g==";
    static final String KID="SHA256:DhQ8wR5APBvFHLF/+Tc+AYvPOdTpcIDqOhxsBHRwC7U";
    static final String VERSION="[0-9]{1,6}\\.[0-9]{1,6}\\.[0-9]{1,6}";
    final File base, env;
    final Consumer<String> status;
    Depot(File base, Consumer<String> status) {
        this.base=base; this.status=status; env=new File(base,"runtime-1");
    }
    static String hex(byte[] bytes) {
        StringBuilder s=new StringBuilder();
        for(byte b:bytes) s.append(Integer.toHexString((b&255)+256).substring(1));
        return s.toString();
    }
    static void remove(File dir) throws IOException {
        if (!Files.isSymbolicLink(dir.toPath()) && dir.isDirectory()) {
            File[] entries=dir.listFiles();
            if(entries==null) throw new IOException("無法讀取目錄");
            for(File f:entries) remove(f);
        }
        Files.deleteIfExists(dir.toPath());
    }
    static void move(File src, File dest) throws IOException {
        Files.move(src.toPath(),dest.toPath(), StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    }
    static void write(File f,String value) throws IOException {
        Files.write(f.toPath(),value.getBytes(StandardCharsets.UTF_8));
    }
    File dir(Tool t) { return new File(base,t.id); }
    File binary(Tool t,String version) { return new File(dir(t),version+"/"+t.id); }
    String[] versions(Tool t) {
        String[] out={"",""};
        try {
            File file=new File(dir(t),"versions");
            if(file.length()>90 || !file.isFile()) return out;
            String[] lines=new String(Files.readAllBytes(file.toPath()), StandardCharsets.US_ASCII).split("\n");
            for(int i=0;i<Math.min(2,lines.length);i++)
                if(lines[i].matches(VERSION) && binary(t,lines[i]).canExecute()) out[i]=lines[i];
        } catch(IOException ignored) {}
        return out;
    }
    void select(Tool t,String current,String backup) throws IOException {
        File file=new File(dir(t),"next");
        write(file,current+"\n"+backup+"\n");
        move(file,new File(dir(t),"versions"));
    }
    static int compare(String a,String b) {
        if(b.isEmpty()) return 1;
        String[] va=a.split("\\."), vb=b.split("\\.");
        for(int i=0;i<3;i++) {
            int n=Integer.compare(Integer.parseInt(va[i]),Integer.parseInt(vb[i]));
            if(n!=0) return n;
        }
        return 0;
    }
    static String verify(JSONObject j, String pkg, String ver) throws Exception {
        check(j.getString("name").equals(pkg) && j.getString("version").equals(ver),"套件名稱或版本不符");
        JSONObject dist=j.getJSONObject("dist");
        String integrity=dist.getString("integrity");
        check(integrity.matches("sha512-[A-Za-z0-9+/]{86}=="),"缺少 SHA-512");
        Signature verifier=Signature.getInstance("SHA256withECDSA");
        verifier.initVerify(KeyFactory.getInstance("EC").generatePublic(
            new X509EncodedKeySpec(Base64.getDecoder().decode(KEY))));
        JSONArray signatures=dist.getJSONArray("signatures");
        for (int i=0;i<signatures.length();i++) {
            JSONObject sig=signatures.getJSONObject(i);
            if(!KID.equals(sig.getString("keyid"))) continue;
            verifier.update((pkg+"@"+ver+":"+integrity).getBytes(StandardCharsets.UTF_8));
            if(verifier.verify(Base64.getDecoder().decode(sig.getString("sig"))))
                return hex(Base64.getDecoder().decode(integrity.substring(7)));
        }
        throw new GeneralSecurityException("npm 簽署未能確認");
    }

    void transfer(String url,OutputStream out,int limit,String expected,String label) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(18000); c.setReadTimeout(30000);
        c.setRequestProperty("Accept-Encoding","identity");
        c.setRequestProperty("User-Agent","CLI-Box-Android/0.1");
        try {
            check(c.getResponseCode()==200,"下載失敗 HTTP "+c.getResponseCode()+" · "+label);
            MessageDigest hash=MessageDigest.getInstance(expected.length()==128?"SHA-512":"SHA-256");
            try(InputStream in=c.getInputStream()) {
                byte[] buf=new byte[65536];
                int total=0, last=-1;
                for(int n;(n=in.read(buf))!=-1;) {
                    if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                    total+=n;
                    check(total<=limit,"下載超出大小限制");
                    hash.update(buf,0,n); out.write(buf,0,n);
                    if(total/MB!=last && total>=MB) {
                        last=total/MB; status.accept(label+"  ·  "+last+" MiB");
                    }
                }
            }
            check(expected.isEmpty() || expected.equals(hex(hash.digest())),"下載內容驗證失敗");
        } finally { c.disconnect(); }
    }
    JSONObject json(String path) throws Exception {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        transfer(REG+path,out,2*MB,"","npm");
        return new JSONObject(out.toString("UTF-8"));
    }
    File fetch(String url,String hash,String label) throws Exception {
        File f=new File(base,"incoming");
        try(FileOutputStream out=new FileOutputStream(f)) {
            transfer(url,out,450*MB,hash,label);
        }
        return f;
    }
    void prepare() throws Exception {
        if(env.isDirectory()) return;
        status.accept("設定 Linux 執行環境");
        File temp=new File(base,"runtime-stage"); remove(temp);
        check(temp.mkdirs(),"未能建立環境");
        Map<String,File> files=new HashMap<>();
        files.put(PREFIX+"bin/proot",new File(temp,"proot"));
        files.put(PREFIX+"libexec/proot/loader",new File(temp,"loader"));
        deb(fetch(APT+"p/proot/proot_5.1.107.105_aarch64.deb",
            "da329490a50b9708d3be17357013cb3cd1c20b84c1849b51d437cb19ea2b1439","PRoot"),files);
        deb(fetch(APT+"libt/libtalloc/libtalloc_2.5.0_aarch64.deb",
            "556591f43bb773ad8777e1a29522640866a55f95dab71914418b94a8c58ad5a7","talloc"),
            Collections.singletonMap(PREFIX+"lib/libtalloc.so.2.5.0",new File(temp,"libtalloc.so.2")));
        deb(fetch(APT+"liba/libandroid-shmem/libandroid-shmem_0.7_aarch64.deb",
            "0da3a24d558b93c92bcf8d611e0826a99ff96e396b148e6cdf33b47c47c57ff6","shmem"),
            Collections.singletonMap(PREFIX+"lib/libandroid-shmem.so",new File(temp,"libandroid-shmem.so")));
        File root=new File(temp,"root");
        for(String dir:new String[]{"bin","lib","dev","proc","sys","etc/ssl/certs","home","tmp","work","opt","usr","run"})
            check(new File(root,dir).mkdirs(),"未能設定目錄");
        files.clear();
        for(String name:new String[]{"libc.so.6","libdl.so.2","libpthread.so.0","librt.so.1","libm.so.6","ld-linux-aarch64.so.1","libgcc_s.so.1"})
            files.put("usr/lib/aarch64-linux-gnu/"+name,new File(root,"lib/"+name));
        for(String name:new String[]{"dash","env","cat","uname","pwd","ls","id","mkdir","date","sleep","true","false","dirname","basename","readlink","touch","printenv"})
            files.put("usr/bin/"+name,new File(root,"bin/"+name));
        files.put("usr/lib/aarch64-linux-gnu/libselinux.so.1",new File(root,"lib/libselinux.so.1"));
        files.put("usr/lib/aarch64-linux-gnu/libpcre2-8.so.0.14.0",new File(root,"lib/libpcre2-8.so.0"));
        tgz(fetch(DEBIAN,"9ecb652be573c707bd41b8b97f2597c2edd52a5ca421b966f5c8fc8a118ba6ed","Debian ARM64"),files);
        for(String[] pair:new String[][]{{"bin/sh","dash"},{"usr/bin","../bin"},{"usr/lib","../lib"}})
            Files.createSymbolicLink(new File(root,pair[0]).toPath(),new File(pair[1]).toPath());
        write(new File(root,"etc/passwd"),"root:x:0:0:CLI Box:/home:/bin/sh\n");
        write(new File(root,"etc/group"),"root:x:0:\n");
        write(new File(root,"etc/hosts"),"127.0.0.1 localhost\n::1 localhost\n");
        write(new File(root,"etc/nsswitch.conf"),"hosts: files dns\n");
        move(temp,env);
    }
    interface Probe { void test(Tool t, File folder, String version) throws Exception; }
    boolean install(Tool t, boolean manualFirstInstall, Probe probe) throws Exception {
        String[] old=versions(t);
        if(old[0].isEmpty() && !manualFirstInstall) return false;
        status.accept("檢查 "+t.title+" 版本");
        JSONObject j=json(t.pkg+"/latest");
        String version=j.getString("version");
        check(version.matches(VERSION),"只接受正式版本");
        if(compare(version,old[0])<=0) return false;
        String v=version;
        if(t==Tool.CODEX) {
            v+="-linux-arm64";
            j=json(t.pkg+"/"+v);
        }
        String hash=verify(j,t.pkg,v);
        String url=REG+t.pkg+"/-/"+t.pkg.substring(t.pkg.lastIndexOf('/')+1)+"-"+v+".tgz";
        check(url.equals(j.getJSONObject("dist").getString("tarball")),"下載來源不符");
        File stage=new File(dir(t),"stage");
        remove(stage);
        try {
            prepare();
            // Keep a conservative threshold without reclaiming other applications' caches.
            check(base.getUsableSpace()>900L*MB,"請預留至少 900 MiB 空間");
            File tgz=fetch(url,hash,t.title);
            status.accept("已驗簽，解壓 "+t.title);
            Map<String,File> cli=new HashMap<>();
            cli.put("package/"+t.path,new File(stage,t.id));
            if(t==Tool.CODEX)
                cli.put("package/vendor/aarch64-unknown-linux-musl/codex-resources/bwrap",new File(stage,"bwrap"));
            tgz(tgz,cli);
            status.accept("測試 "+t.title+" "+version);
            probe.test(t,stage,version);
            File dest=new File(dir(t),version);
            if(dest.exists()) remove(dest);
            move(stage,dest);
            select(t,version,old[0]);
            if(!old[1].isEmpty() && !old[1].equals(version)) remove(new File(dir(t),old[1]));
            return true;
        } finally {
            Files.deleteIfExists(new File(base,"incoming").toPath());
            remove(stage);
        }
    }
}
