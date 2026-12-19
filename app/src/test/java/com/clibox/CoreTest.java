package com.clibox;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import static com.clibox.Depot.*;
import static com.clibox.Codex.obj;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.nio.file.*;
import java.security.*;

public class CoreTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    static final String VERSION="0.179.0-linux-arm64";
    static final String HASH="sha512-lC8ru79BqsM45MgS5GD7oRYKucRp7KrKrSPkk9WMecOZPJ2M9HQc/RAHn7kujvevS5UDQG1d+eBAExAvL9jTzg==";
    static final String SIG="MEYCIQC6x3dCdSQiUGXbFVd1uRmuPnTfBF5Faw1IpXKn932juwIhALw2UUw2r4/wfm2wov4Dq1AKO5XyxiNXo76vrAZwU4hE";
    JSONObject pkg() throws Exception {
        return obj("name","@openai/codex","version",VERSION,"dist",obj("integrity",HASH,
            "tarball",REG+"@openai/codex/-/codex-"+VERSION+".tgz",
            "signatures",new JSONArray().put(obj("keyid",KID,"sig",SIG))));
    }
    @Test public void noAutomaticDownloadsOnCleanDevice() throws Exception {
        Depot d=new Depot(tmp.getRoot(),x->fail()) {
            @Override JSONObject json(String path) {throw new AssertionError("no network");}
        };
        for(Tool t:Tool.values()) assertFalse(d.install(t,false,(a,b,c)->fail()));
        assertEquals(0,tmp.getRoot().list().length);
    }
    @Test public void validNpmSignatureAndTamper() throws Exception {
        JSONObject j=pkg();
        assertEquals(128,verify(j,"@openai/codex",VERSION).length());
        j.getJSONObject("dist").put("integrity",HASH.replace("lC8","aC8"));
        assertThrows(GeneralSecurityException.class,()->verify(j,"@openai/codex",VERSION));
        assertThrows(IOException.class,()->verify(j,"other",VERSION));
    }
    @Test public void failedUpdateKeepsOldBinary() throws Exception {
        Depot d=new Depot(tmp.getRoot(),x->{}) {
            @Override JSONObject json(String path) throws Exception {return path.endsWith("latest")?obj("version","0.179.0"):pkg();}
            @Override File fetch(String url,String hash,String label) throws Exception {
                File f=new File(base,"incoming"); write(f,"truncated"); return f;
            }
        };
        d.env.mkdir();
        File f=d.binary(Tool.CODEX,"0.178.0"); f.getParentFile().mkdirs();
        write(f,"old");f.setExecutable(true);
        d.select(Tool.CODEX,"0.178.0","");
        assertThrows(IOException.class,()->d.install(Tool.CODEX,false,(a,b,c)->fail()));
        assertEquals("0.178.0",d.versions(Tool.CODEX)[0]);
        assertEquals("old",new String(Files.readAllBytes(f.toPath())));
        assertFalse(new File(d.base,"incoming").exists());
    }
    @Test public void downgradeAndVersionOrder() {
        assertTrue(compare("1.10.0","1.9.9")>0);
        assertTrue(compare("1.0.12","1.1.0")<0);
        assertEquals(0,compare("2.2.3","2.2.3"));
    }
    @Test public void ignoreUnknownPathsAndRejectLinks() throws Exception {
        byte[] b=new byte[1536];
        System.arraycopy("../../escape".getBytes(),0,b,0,12); b[124]='1';b[156]='0';
        b[1024]='x';b[1024+124]='1';b[1024+156]='2';
        File out=new File(tmp.getRoot(),"target");
        assertThrows(IOException.class,()->Archives.tar(new ByteArrayInputStream(b),Collections.singletonMap("x",out),128));
        assertFalse(out.exists());
    }
    @Test public void deletionDoesNotFollowLinks() throws Exception {
        File a=tmp.newFolder("remove"),other=tmp.newFile("keep");
        Files.createSymbolicLink(new File(a,"link").toPath(),other.toPath());
        Depot.remove(a); assertTrue(other.isFile());
    }
    Codex rpc(JSONObject... lines) {
        StringBuilder s=new StringBuilder();
        for(JSONObject j:lines)s.append(j).append('\n');
        return new Codex(new ByteArrayInputStream(s.toString().getBytes()),new ByteArrayOutputStream(),()->{});
    }
    @Test public void rejectsApprovalRequests() throws Exception {
        assertThrows(IOException.class,()->rpc(obj("method","item/commandExecution/requestApproval","id",44)).read());
    }
    @Test public void deviceLoginPairsOnlyMatchingId() throws Exception {
        Codex c=rpc(obj("id",1,"result",obj("userCode","test","verificationUrl","https://example.invalid","loginId","1")),
            obj("method","account/login/completed","params",obj("success",false,"loginId","2")),
            obj("method","account/login/completed","params",obj("success",true,"loginId","1")));
        AtomicBoolean seen=new AtomicBoolean();
        c.login((url,code)->seen.set(code.equals("test"))); assertTrue(seen.get());
    }
    Codex response(String status) throws Exception {
        return rpc(obj("id",1,"result",obj("account",obj("type","apiKey"))),
            obj("id",2,"result",obj("thread",obj("id","thread"))),
            obj("id",3,"result",obj("turn",obj("id","turn"))),
            obj("method","item/completed","params",obj("threadId","thread","turnId","turn",
                "item",obj("type","agentMessage","text","OK"))),
            obj("method","turn/completed","params",obj("threadId","thread","turn",obj("id","turn","status",status))));
    }
    @Test public void analysisNeedsCompletedTurn() throws Exception {
        assertEquals("OK",response("completed").analyze("test","",x->{}));
        assertThrows(IOException.class,()->response("failed").analyze("test","",x->{}));
        assertThrows(IOException.class,()->response("interrupted").analyze("test","",x->{}));
    }
    @Test public void filtersInvisibleControlCharacters() {
        assertTrue(RequestActivity.valid("123\n你好"));
        assertFalse(RequestActivity.valid("hide\u202etext"));
        assertFalse(RequestActivity.valid(""));
        assertFalse(RequestActivity.valid("a".repeat(12001)));
    }
}
