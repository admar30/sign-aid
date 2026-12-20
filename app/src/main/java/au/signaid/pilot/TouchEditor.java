package au.signaid.pilot;

import android.view.*;
import android.widget.*;
import android.content.Context;
import java.util.function.Consumer;

/** An in-process English editor. The keyboard handoff never changes input connections to type a correction. */
final class TouchEditor {
    private boolean caps;
    private final StringBuilder draft;
    private final TextView text;
    private final LinearLayout keys;
    private final int limit;

    TouchEditor(LinearLayout page,String initial,int max,Consumer<String> done){
        draft=new StringBuilder(initial);
        limit=max;
        caps=initial.isEmpty();
        text=Ui.text(Ui.card(page,Ui.WHITE),initial,21,Ui.INK,true,0);
        text.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        keys=Ui.add(page,Ui.stack(page.getContext()),14);
        paint();
        Ui.primary(page,"Review wording",()->{
            if(draft.toString().trim().isEmpty())Ui.note(page.getContext(),"Enter a word or phrase.");
            else done.accept(draft.toString().trim());
        });
    }
    private void paint(){
        keys.removeAllViews();
        for(String s:new String[]{"1234567890","qwertyuiop","asdfghjkl","zxcvbnm","'.,?!-"}){
            LinearLayout row=Ui.add(keys,new LinearLayout(keys.getContext()),3);
            for(char c:s.toCharArray()){
                String key=String.valueOf(caps?Character.toUpperCase(c):c);
                add(row,key,()->{append(key);if(caps){caps=false;paint();}});
            }
        }
        LinearLayout bottom=Ui.add(keys,new LinearLayout(keys.getContext()),3);
        add(bottom,"Shift",()->{caps=!caps;paint();});
        add(bottom,"Space",()->append(" "));
        add(bottom,"Delete",()->{
            if(draft.length()>0)draft.setLength(draft.length()-1);
            text.setText(draft);
        });
    }
    private void append(String s){
        if(draft.length()<limit)draft.append(s);
        text.setText(draft);
    }
    private void add(LinearLayout row,String key,Runnable fn){
        Context c=row.getContext();
        Button b=new Button(c);
        b.setAllCaps(false);b.setText(key);b.setTextSize(16);
        b.setTextColor(Ui.INK);b.setMinWidth(0);b.setMinimumWidth(0);
        Ui.pad(b,0,0);b.setBackground(Ui.round(c,Ui.WHITE,8));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);
        p.setMargins(2,1,2,1);row.addView(b,p);
        b.setOnClickListener(v->fn.run());
    }
}
