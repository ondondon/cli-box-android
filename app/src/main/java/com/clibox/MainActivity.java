package com.clibox;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static com.clibox.Depot.*;
import static com.clibox.Archives.check;

public final class MainActivity extends Screen {
    int tab;
    Tool focus;
    TextView note,body;
    boolean renderedBusy;
    String lastCode="";
    final Runnable listener=this::refresh;
    static final String REGION="只限供應商支援地區及合資格帳戶。香港未列入 OpenAI 及 Anthropic 支援地區。";
    static final String[] NAMES={"工具","連接","設定"};
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if(state!=null) {
            tab=state.getInt("tab");
            String id=state.getString("tool");
            if(id!=null) focus=Tool.valueOf(id);
        }
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state); state.putInt("tab",tab);
        if(focus!=null) state.putString("tool",focus.name());
    }
    @Override protected void onStart() {
        super.onStart();
        boolean login=box.resumeLogin();
        if(login) { tab=0; focus=Tool.CODEX; }
        box.watch(listener); render(login);
    }
    @Override protected void onStop() { box.unwatch(listener); super.onStop(); }
    @Override public void onBackPressed() {
        if(box.signingIn || box.checkingLogin) {
            message("仍在確認 Codex 登入。如要停止，請按「取消操作」。");
            return;
        }
        if(box.busy) { moveTaskToBack(true); return; }
        if(focus!=null || tab!=0) navigate(0,null);
        else super.onBackPressed();
    }
    void navigate(int next,Tool tool) {
        if(box.busy) { message("請先等候或取消操作"); return; }
        box.clear(); focus=tool; tab=next; render(true);
    }
    void refresh() {
        if(!box.busy || box.busy!=renderedBusy || !box.deviceCode.equals(lastCode)) render(true);
        else if(note!=null) { note.setText(box.status); body.setText(box.output); }
    }
    private void copyDeviceCode(String shownCode) {
        if(!box.busy || box.canceled || shownCode.isEmpty() || !shownCode.equals(box.deviceCode)) return;
        ClipboardManager clipboard=getSystemService(ClipboardManager.class);
        if(clipboard==null) { message("剪貼簿暫時無法使用"); return; }
        ClipData clip=ClipData.newPlainText("Codex 裝置碼",shownCode);
        PersistableBundle flags=new PersistableBundle();
        String sensitive=Build.VERSION.SDK_INT>=33 ? ClipDescription.EXTRA_IS_SENSITIVE
                : "android.content.extra.IS_SENSITIVE";
        flags.putBoolean(sensitive,true);
        clip.getDescription().setExtras(flags);
        try {
            clipboard.setPrimaryClip(clip);
            if(Build.VERSION.SDK_INT<33) message("已複製裝置碼");
        } catch(SecurityException denied) {
            message("無法複製，請手動輸入裝置碼");
        }
    }
    void render(boolean top) {
        if(isFinishing() || isDestroyed()) return;
        page.removeAllViews(); bar.removeAllViews(); bar.setVisibility(View.VISIBLE);
        if(top) scroll.scrollTo(0,0);
        renderedBusy=box.busy; lastCode=box.deviceCode;
        for(int i=0;i<NAMES.length;i++) {
            final int index=i;
            flex(bar,button(NAMES[i],tab==i?MINT:INK,tab==i?INK:WHITE,()->navigate(index,null)),i==0?0:5);
        }
        heading("CLI Box");
        if(!box.status.isEmpty()) {
            LinearLayout c=card(INK);
            note=line(c,box.status,16,box.error?0xffffb18a:MINT,true,0);
            body=line(c,box.output,15,WHITE,false,6);
            if(box.busy && !box.canceled && !box.deviceCode.isEmpty()) {
                String code=box.deviceCode;
                LinearLayout codeRow=row(); add(c,codeRow,4);
                TextView value=label(code,26,WHITE,true);
                value.setTextDirection(View.TEXT_DIRECTION_LTR);
                value.setAutoSizeTextTypeUniformWithConfiguration(16,26,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                value.setPadding(0,0,dp(8),0);
                flex(codeRow,value,0);
                Button copy=button("複製",0xff264243,MINT,()->copyDeviceCode(code));
                copy.setContentDescription("複製裝置碼");
                codeRow.addView(copy,new LinearLayout.LayoutParams(WRAP,WRAP));
                add(c,button("前往官方登入頁",MINT,INK,()->{
                    if(!box.busy || box.canceled || !code.equals(box.deviceCode) || box.loginUrl.isEmpty()) return;
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(box.loginUrl))
                                .addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch(ActivityNotFoundException | SecurityException e) {
                        message("未能開啟瀏覽器");
                    }
                }),12);
                line(c,"完成授權後返回 CLI Box，等候手機確認登入。",13,0xffc0d7d2,false,10);
            }
            if(box.busy) {
                ProgressBar progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
                progress.setIndeterminate(true); add(c,progress,8);
                add(c,button("取消操作",0xff264243,WHITE,box::cancel),10);
                return;
            }
            body.setTextIsSelectable(true);
            add(c,button("關閉",0xff264243,WHITE,()->{box.clear();render(false);}),12);
        }
        if(tab==1) sharing();
        else if(tab==2) settings();
        else if(focus!=null && box.installed(focus)) detail(focus);
        else library();
    }
    void library() {
        int count=0;
        for(Tool t:Tool.values()) if(box.installed(t)) count++;
        LinearLayout hero=card(INK);
        TextView caption=line(hero,"ARM64    /    ANDROID",11,MINT,true,0);
        caption.setLetterSpacing(.14f);
        line(hero,count==0?"揀一款 CLI 開始":count+" 款工具已就緒",24,WHITE,true,10);
        line(hero,count==0?"按需安裝，毋須 Root 或另裝 Termux。":"登入、揀模型或更新已安裝工具。",14,0xffc0d7d2,false,6);
        for(Tool t:Tool.values()) {
            boolean installed=box.installed(t);
            LinearLayout c=card(WHITE),row=row(); add(c,row,0);
            int bg=t==Tool.CODEX?0xffd5f5e5:t==Tool.CLAUDE?0xffffe3cd:0xffe4e4fe;
            TextView mark=label(t==Tool.CODEX?">_":t==Tool.CLAUDE?"✳":"[ ]",20,INK,true);
            mark.setGravity(Gravity.CENTER); mark.setBackground(shape(bg,14));
            row.addView(mark,new LinearLayout.LayoutParams(dp(46),dp(46)));
            LinearLayout names=column(); flex(row,names,11);
            line(names,t.title,18,INK,true,0);
            line(names,installed?"v"+box.version(t):t==Tool.CODEX?"OpenAI":t==Tool.CLAUDE?"Anthropic":"OpenCode Zen",12,SUB,false,4);
            row.addView(button(installed?"管理":"下載安裝",installed?FAINT:GREEN,installed?GREEN:WHITE,
                    ()->{if(installed) navigate(0,t);else install(t);}));
        }
        line(page,"首次安裝會一併下載 Linux 執行環境。AI 分析需要連線，可能消耗訂閱額度或產生 API 費用。",13,SUB,false,16);
        line(page,REGION,13,SUB,false,6);
    }
    void install(Tool t) {
        boolean first=!box.installed(t);
        String message="從 npm 下載 "+t.pkg+" 的 ARM64 正式版，驗簽並試行。"+
            (!box.depot.env.exists()?"首次一併下載 Termux PRoot 及 Debian 元件。":"")+
            "\n\n建議使用 Wi-Fi，每款預留 1 GB。請保持 App 開啟。安裝不會登入。"+
            "\n\n只安裝你信任的工具。PRoot 共用此 App 權限，並無完整安全隔離。工具受各自授權條款約束。";
        confirm((first?"安裝 ":"更新 ")+t.title,message,first?"下載安裝":"檢查及更新",()->{
            focus=t;
            box.submit("準備下載",()->box.install(t,first),null);
        });
    }
    void detail(Tool t) {
        add(page,button("‹  返回工具庫",FAINT,GREEN,()->navigate(0,null)),12);
        LinearLayout c=card(INK);
        line(c,t.title,24,WHITE,true,0); line(c,"v"+box.version(t)+"   ·   ARM64",13,MINT,false,5);
        String model=box.model(t);
        line(c,model.isEmpty()?"使用 CLI 預設模型":model,15,WHITE,false,12);
        add(c,button("新分析",MINT,INK,()->ask(t)),14);
        LinearLayout login=card(WHITE);
        line(login,"帳戶與模型",17,INK,true,0);
        if(t==Tool.CODEX) {
            line(login,"用官方裝置碼授權，登入資料由 Codex 管理。",14,SUB,false,6);
            action(login,"登入 ChatGPT",()->confirm("Codex 裝置登入",REGION+"\n\n登入期間會顯示臨時通知，方便返回 App。只限自己發起的登入，請勿向其他人透露裝置碼。","開始",box::beginLogin));
            add(login,button("檢查登入",FAINT,GREEN,()->box.submit("檢查 Codex",()->box.checkAccount(false),null)),8);
            add(login,button("選擇模型",FAINT,GREEN,this::chooseModel),8);
            add(login,button("登出 Codex",FAINT,RED,()->confirm("登出 Codex","會清除 Codex 的本機登入。","登出",()->
                box.submit("登出中",()->{ box.runner.command(t,30,null,"logout"); return "已登出 Codex"; },null))),8);
        } else {
            String vendor=t==Tool.CLAUDE?"Anthropic Console":"OpenCode Zen";
            line(login,vendor+" 個人 API Key · 獨立收費。密鑰以 Android Keystore 加密儲存。",14,SUB,false,6);
            action(login,box.vault.has(t)?"更換 API Key":"設定 API Key",()->input(vendor,"個人 API Key","",true,false,
                key->box.submit("加密儲存",()->{box.vault.save(t,key);return "已儲存，未驗證額度";},null)));
            add(login,button("設定模型",FAINT,GREEN,()->input("模型 ID",t==Tool.OPEN?"opencode/模型名稱":"留空使用預設",model,false,false,id->{
                if(!(t==Tool.OPEN?id.matches("opencode/[a-zA-Z0-9._-]{1,100}"):id.matches("[a-zA-Z0-9._-]{0,100}"))) {
                    message("請檢查模型名稱");return;
                }
                setModel(t,id);
            })),8);
            if(box.vault.has(t)) add(login,button("移除本機密鑰",FAINT,RED,()->confirm("移除密鑰","不會撤銷供應商帳戶上的密鑰。","移除",
                ()->box.submit("移除中",()->{box.vault.forget(t);return "已移除";},null))),8);
        }
        LinearLayout tools=card(WHITE);
        line(tools,"版本管理",17,INK,true,0);
        action(tools,"檢查及更新",()->install(t));
        add(tools,button("測試啟動",FAINT,GREEN,()->box.submit("測試中",()->{
            box.runner.probe(t,box.runner.current(t),box.version(t));return t.title+" 啟動成功";
        },null)),8);
        String previous=box.depot.versions(t)[1];
        if(!previous.isEmpty()) add(tools,button("回復 v"+previous,FAINT,GREEN,()->confirm("回復上一版","會同步關閉定時更新。","回復",()->{
            Updates.set(box,false);
            box.submit("檢查上一版",()->{
                box.runner.probe(t,box.depot.binary(t,previous).getParentFile(),previous);
                box.depot.select(t,previous,box.version(t));return "已回復 v"+previous;
            },null);
        })),8);
        add(tools,button("解除安裝",FAINT,RED,()->confirm("移除 "+t.title+"？","會刪除這款工具及其本機資料，無法復原。雲端帳戶不受影響。","移除",()->{
            focus=null; box.submit("移除中",()->{
                if(t!=Tool.CODEX) box.vault.forget(t);
                Depot.remove(box.depot.dir(t)); box.prefs.edit().remove("model_"+t.id).apply();
                return "已移除 "+t.title;
            },null);
        })),8);
    }
    void setModel(Tool t,String id) {
        box.prefs.edit().putString("model_"+t.id,id).apply(); box.clear();render(true);
    }
    void chooseModel() {
        AtomicReference<List<String>> options=new AtomicReference<>();
        box.submit("讀取 Codex 模型",()->{options.set(box.models());return "清單不保證帳戶有權使用";},ok->{
            if(!ok || isFinishing() || isDestroyed()) return;
            List<String> names=options.get(); names.add(0,"使用預設");
            new AlertDialog.Builder(this).setTitle("Codex 模型").setItems(names.toArray(new String[0]),
                (d,i)->setModel(Tool.CODEX,i==0?"":names.get(i))).show();
        });
    }
    void ask(Tool t) {
        input("新分析","輸入要分析的內容","",false,true,text->{
            if(text.isEmpty()) return;
            confirm("傳送至 "+t.title+" 雲端？",REGION+"\n可能產生費用。CLI 亦可能附帶執行環境資料。\n\n"+text,
                "傳送",()->box.submit("分析中",()->box.ask(t,text,box::display),null));
        });
    }
    void sharing() {
        LinearLayout c=card(INK);
        line(c,"跨 App 分析",22,WHITE,true,0);
        line(c,"每次顯示來源及完整文字，由你決定是否傳送。其他 App 只會收到你同意交回的結果。",14,0xffc0d7d2,false,9);
        boolean enabled=box.prefs.getBoolean("sharing",false);
        add(c,button(enabled?"關閉接收請求":"開啟接收請求",MINT,INK,()->{
            box.prefs.edit().putBoolean("sharing",!enabled).apply();render(false);
        }),14);
        LinearLayout info=card(WHITE);
        line(info,"Android 介面  ·  v1",17,INK,true,0);
        line(info,"已安裝 Codex 後可使用。支援查詢模型及單次文字分析，沒有開放指令執行、登入資料或背景調用。",14,SUB,false,8);
        line(info,"OddsBeam AI v0.6.1 只支援 PocketPal，仍需另行接入。",14,SUB,false,10);
        line(info,"其他工具目前只限在 CLI Box 內使用。",14,SUB,false,10);
    }
    void settings() {
        boolean auto=box.prefs.getBoolean("auto",false);
        LinearLayout c=card(WHITE);
        line(c,"自動更新  ·  "+(auto?"已開啟":"已關閉"),18,INK,true,0);
        line(c,"每日約一次，限充電及非計量網絡。只更新已安裝的 CLI，實際時間由 Android 安排。",14,SUB,false,8);
        action(c,auto?"關閉自動更新":"開啟自動更新",()->{
            if(!Updates.set(box,!auto)) message("系統未能設定排程");
            render(false);
        });
        long when=box.prefs.getLong("when",0);
        if(when>0) line(c,DateFormat.getDateTimeInstance().format(new Date(when))+"\n"+box.prefs.getString("last",""),13,SUB,false,10);
        LinearLayout privacy=card(WHITE);
        line(privacy,"私隱及使用限制",17,INK,true,0);
        line(privacy,"工具會連接各自供應商，可能保存記錄。執行環境使用網絡提供的 DNS。PRoot 無法將不同 CLI 徹底隔離。\n\n"+REGION,14,SUB,false,8);
        line(privacy,"CLI Box  ·  MIT  /  XZ for Java  ·  0BSD\nPRoot、Debian 元件及各 CLI 按需另行下載。",13,SUB,false,15);
    }
}
