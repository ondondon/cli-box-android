package com.clibox;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.function.Consumer;

abstract class Screen extends Activity {
    static final int INK=0xff112728, TEXT=0xff1a3535, GREEN=0xff106651, MINT=0xffa1f2cc,
        SUB=0xff536766, FAINT=0xffe7eeea, WHITE=0xffffffff, RED=0xffa53b22;
    static final int FULL=-1, WRAP=-2;
    Box box;
    LinearLayout page,bar;
    ScrollView scroll;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        box=(Box)getApplication();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(Build.VERSION.SDK_INT>=31) getWindow().setHideOverlayWindows(true);
        LinearLayout root=column();
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        page=column(); page.setPadding(dp(18),dp(16),dp(18),dp(24));
        scroll.addView(page,new ScrollView.LayoutParams(FULL,WRAP));
        root.addView(scroll,new LinearLayout.LayoutParams(FULL,0,1));
        bar=row(); bar.setPadding(dp(10),dp(7),dp(10),dp(7)); bar.setBackgroundColor(INK);
        root.addView(bar,new LinearLayout.LayoutParams(FULL,WRAP)); bar.setVisibility(View.GONE);
        setContentView(root);
    }
    int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    LinearLayout column() { LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    LinearLayout row() { LinearLayout l=new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    GradientDrawable shape(int bg,int radius) {
        GradientDrawable d=new GradientDrawable(); d.setCornerRadius(dp(radius)); d.setColor(bg); return d;
    }
    void add(LinearLayout parent,View child,int top) {
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(FULL,WRAP);
        lp.topMargin=dp(top); parent.addView(child,lp);
    }
    void flex(LinearLayout row,View child,int left) {
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,WRAP,1);
        lp.leftMargin=dp(left); row.addView(child,lp);
    }
    LinearLayout card(int color) {
        LinearLayout l=column(); l.setBackground(shape(color,21));
        l.setPadding(dp(17),dp(16),dp(17),dp(17)); add(page,l,12); return l;
    }
    TextView label(String text,int size,int color,boolean bold) {
        TextView v=new TextView(this); v.setText(text); v.setTextColor(color); v.setTextSize(size);
        v.setLineSpacing(dp(2),1); v.setIncludeFontPadding(false);
        if(bold) v.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        return v;
    }
    TextView line(LinearLayout parent,String text,int size,int color,boolean bold,int top) {
        TextView v=label(text,size,color,bold); add(parent,v,top); return v;
    }
    Button button(String title,int bg,int fg,Runnable action) {
        Button b=new Button(this); b.setAllCaps(false); b.setStateListAnimator(null);
        b.setText(title); b.setTextSize(14); b.setTextColor(fg); b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x27000000),shape(bg,14),null));
        b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(dp(48)); b.setMinimumHeight(dp(48));
        b.setPadding(dp(10),dp(9),dp(10),dp(9)); b.setFilterTouchesWhenObscured(true);
        b.setOnClickListener(v->action.run()); return b;
    }
    void action(LinearLayout parent,String name,Runnable click) {
        add(parent,button(name,GREEN,WHITE,click),12);
    }
    void heading(String text) {
        LinearLayout head=row(); add(page,head,3);
        ImageView icon=new ImageView(this); icon.setImageResource(R.drawable.ic_box);
        head.addView(icon,new LinearLayout.LayoutParams(dp(36),dp(36)));
        flex(head,label(text,23,INK,true),10);
        TextView tag=label("α  0.1",12,GREEN,true); tag.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
        head.addView(tag);
    }
    void message(String text) { Toast.makeText(this,text,Toast.LENGTH_SHORT).show(); }
    void confirm(String title,String text,String yes,Runnable task) {
        AlertDialog d=new AlertDialog.Builder(this).setTitle(title).setMessage(text)
            .setPositiveButton(yes,(x,y)->task.run()).setNegativeButton("取消",null).show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
    }
    void input(String title,String hint,String preset,boolean password,boolean multi,Consumer<String> done) {
        EditText entry=new EditText(this);
        entry.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        entry.setHint(hint); entry.setText(preset); entry.setTextSize(16);
        entry.setInputType(InputType.TYPE_CLASS_TEXT|(password?InputType.TYPE_TEXT_VARIATION_PASSWORD:
                multi?InputType.TYPE_TEXT_FLAG_MULTI_LINE:InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        entry.setMinLines(multi?4:1); entry.setMaxLines(8);
        entry.setFilters(new InputFilter[]{new InputFilter.LengthFilter(multi?12000:512)});
        LinearLayout wrap=column(); wrap.setPadding(dp(18),dp(10),dp(18),dp(4)); add(wrap,entry,0);
        AlertDialog d=new AlertDialog.Builder(this).setTitle(title).setView(wrap)
            .setPositiveButton(multi?"預覽":"確定",(x,y)->{
                String s=entry.getText().toString().trim(); entry.getText().clear(); done.accept(s);
            }).setNegativeButton("取消",null).create();
        d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
    }
}
