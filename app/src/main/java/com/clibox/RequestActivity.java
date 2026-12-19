package com.clibox;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.security.*;
import java.util.*;
import static com.clibox.Depot.*;

/**
 * Foreground API. Android attributes the caller through the result token.
 * Never accept a reply address, package name, command, URI or credentials as input.
 */
public final class RequestActivity extends Screen {
    private String caller, op, prompt, signer, chosen;
    private volatile String answer;
    private volatile String[] models;
    private boolean running;
    private Button approve;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setResult(RESULT_CANCELED);
        try {
            caller=getCallingPackage();
            if(state!=null || caller==null || !box.prefs.getBoolean("sharing",false) ||
                box.busy || !box.installed(Tool.CODEX)) {finish();return;}
            signer=identity();
            op=getIntent().getAction();
            if("com.clibox.ANALYZE".equals(op)) {
                prompt=getIntent().getStringExtra("text");
                if(!valid(prompt)) {finish();return;}
            } else if(!"com.clibox.MODELS".equals(op)) {finish();return;}
            chosen=box.model(Tool.CODEX);
            heading("連接請求");
            LinearLayout c=card(INK);
            line(c,caller,17,MINT,true,0);
            line(c,"簽署 SHA-256\n"+signer,12,WHITE,false,8);
            line(c,prompt==null?"要求取得 Codex 模型名稱":"要求用 Codex 分析以下文字",16,WHITE,true,14);
            line(c,"模型  ·  "+(chosen.isEmpty()?"預設":chosen),13,MINT,false,7);
            line(page,"只批准信任的 App。Codex 連接 OpenAI 雲端，可能附帶環境資料及消耗額度。"+MainActivity.REGION,14,SUB,false,14);
            if(prompt!=null) line(card(WHITE),prompt,16,TEXT,false,0);
            approve=button(prompt==null?"允許讀取清單":"同意送往 OpenAI",GREEN,WHITE,this::run);
            approve.setEnabled(false); approve.setAlpha(.5f);
            add(page,approve,18);
            approve.postDelayed(()->{approve.setEnabled(true);approve.setAlpha(1);},850);
            cancelButton();
        } catch(Exception ex) {finish();}
    }
    @SuppressWarnings("deprecation")
    private String identity() throws Exception {
        PackageInfo info=getPackageManager().getPackageInfo(caller,PackageManager.GET_SIGNATURES);
        if(info.signatures==null || info.signatures.length!=1) throw new SecurityException();
        return hex(MessageDigest.getInstance("SHA-256").digest(info.signatures[0].toByteArray()));
    }
    static boolean valid(String s) {
        return s!=null && s.length()<=12000 && !s.trim().isEmpty() &&
            !java.util.regex.Pattern.compile("[\\x00-\\x08\\x0b-\\x0c\\x0e-\\x1f\\x7f\\u202a-\\u202e\\u2066-\\u2069]").matcher(s).find();
    }
    void cancelButton() {
        add(page,button("取消",FAINT,RED,this::onBackPressed),10);
    }
    boolean ready() {
        try {return box.prefs.getBoolean("sharing",false) && caller.equals(getCallingPackage())
                && signer.equals(identity()) && chosen.equals(box.model(Tool.CODEX));}
        catch(Exception ex){return false;}
    }
    void run() {
        if(!ready() || box.busy) {finish();return;}
        page.removeAllViews(); heading("等待 Codex 回覆"); cancelButton();
        running=box.submit("處理跨 App 請求",()->{
            if(prompt==null) models=box.models().toArray(new String[0]);
            else box.ask(Tool.CODEX,prompt,s->answer=s);
            return "跨 App 請求已處理";
        },ok->{
            running=false;
            if(isFinishing() || isDestroyed()) return;
            page.removeAllViews(); scroll.scrollTo(0,0);
            if(!ok || !ready()) {
                heading("未能完成");
                line(card(WHITE),box.status,15,RED,true,0); cancelButton();return;
            }
            heading("確認交回結果");
            line(page,"接收 App  ·  "+caller,14,SUB,true,12);
            line(card(WHITE),prompt==null?String.join("\n",models):answer,15,INK,false,0);
            action(page,"交回結果",()->{
                if(ready()) {
                    Intent result=new Intent().putExtra("version",1);
                    if(prompt==null) result.putExtra("models",models);
                    else result.putExtra("text",answer);
                    setResult(Activity.RESULT_OK,result);
                }
                finish();
            });
            cancelButton();
        });
        if(!running) finish();
    }
    @Override public void onBackPressed() {
        if(running) box.cancel();
        finish();
    }
    @Override protected void onDestroy() {
        if(running) box.cancel();
        super.onDestroy();
    }
}
