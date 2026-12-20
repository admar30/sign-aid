package au.signaid.pilot;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

final class Ui {
    static final int BG=0xfff4f6f2, INK=0xff103d3a, GREEN=0xff006f64, MINT=0xffc1f4db,
            GRAY=0xff465d58, WHITE=0xffffffff, RUST=0xff9b3d21;
    static int dp(Context c,int n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    static void pad(View v,int x,int y) {
        int a=dp(v.getContext(),x), b=dp(v.getContext(),y);v.setPadding(a,b,a,b);
    }
    static GradientDrawable round(Context c,int color,int radius) {
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));return d;
    }
    static LinearLayout stack(Context c) {
        LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);return l;
    }
    static LinearLayout page(Activity a) {
        ScrollView s=new ScrollView(a);s.setFillViewport(true);s.setBackgroundColor(BG);
        LinearLayout l=stack(a);pad(l,22,22);s.addView(l);
        if(android.os.Build.VERSION.SDK_INT>=35) s.setOnApplyWindowInsetsListener((v,i)->{
            android.graphics.Insets b=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(b.left,b.top,b.right,b.bottom);return i;
        });
        a.setContentView(s);return l;
    }
    static <T extends View> T add(LinearLayout l,T v,int top) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(l.getContext(),top);
        l.addView(v,p);return v;
    }
    static LinearLayout card(LinearLayout l,int color){
        LinearLayout box=stack(l.getContext());pad(box,18,18);box.setBackground(round(l.getContext(),color,22));return add(l,box,16);
    }
    static TextView text(LinearLayout l,String s,int sp,int color,boolean bold,int top){
        TextView t=new TextView(l.getContext());t.setText(s);t.setTextColor(color);t.setTextSize(sp);
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        t.setLineSpacing(0,1.08f);return add(l,t,top);
    }
    static void tag(LinearLayout l,String s){
        TextView t=text(l,s,12,GREEN,true,4);t.setLetterSpacing(.12f);
    }
    static void body(LinearLayout l,String s){text(l,s,16,GRAY,false,9);}
    static void title(LinearLayout l,String s){text(l,s,28,INK,true,10);}
    static Button button(LinearLayout l,String label,int bg,int fg,Runnable action){
        Context c=l.getContext();Button b=new Button(c);b.setText(label);b.setTextSize(16);b.setAllCaps(false);
        b.setTextColor(fg);b.setMinHeight(dp(c,52));pad(b,16,12);
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22000000),round(c,bg,16),null));
        b.setOnClickListener(v->action.run());b.setStateListAnimator(null);return add(l,b,12);
    }
    static Button primary(LinearLayout l,String s,Runnable r){return button(l,s,GREEN,WHITE,r);}
    static Button other(LinearLayout l,String s,Runnable r){return button(l,s,0xffe0ebe5,INK,r);}
    static void note(Context c,String s){Toast.makeText(c,s,Toast.LENGTH_LONG).show();}
    static void switcher(Context c){c.getSystemService(android.view.inputmethod.InputMethodManager.class).showInputMethodPicker();}
}
