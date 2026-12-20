package au.signaid.pilot;

import android.view.*;
import android.widget.*;
import android.content.Context;
import java.util.function.Consumer;

/** An in-process English editor. The keyboard handoff never changes input connections to type a correction. */
final class TouchEditor {
    private boolean caps;
    private int cursor;
    private final boolean live;
    private final StringBuilder draft;
    private final TextView text;
    private final LinearLayout keys,completions;
    private String[] words=new String[0];
    private final int limit;

    TouchEditor(LinearLayout page,String initial,int max,Consumer<String> done){
        this(page,initial,max,done,null);
    }
    TouchEditor(LinearLayout page,String initial,int max,Consumer<String> done,Consumer<String> sign){
        live=sign!=null;
        draft=new StringBuilder(initial);
        cursor=draft.length();
        limit=max;
        caps=initial.isEmpty();
        text=Ui.text(Ui.card(page,Ui.WHITE),initial,21,Ui.INK,true,0);
        text.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        completions=live?Ui.add(page,new LinearLayout(page.getContext()),6):null;
        keys=Ui.add(page,Ui.stack(page.getContext()),8);
        paint();
        if(live){
            redraw();
            Ui.primary(page,"Sign-to-text",()->sign.accept(draft.toString().trim()));
        }
        Ui.primary(page,live?"✓ Done":"Review wording",()->{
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
            if(cursor>0)draft.deleteCharAt(--cursor);
            redraw();
        });
        if(live){
            LinearLayout nav=Ui.add(keys,new LinearLayout(keys.getContext()),3);
            add(nav,"Left",()->{if(cursor>0)cursor--;redraw();});
            add(nav,"Right",()->{if(cursor<draft.length())cursor++;redraw();});
            add(nav,"Clear",()->{draft.setLength(0);cursor=0;caps=true;paint();redraw();});
        }
    }
    private void append(String s){
        if(draft.length()<limit)draft.insert(cursor++,s);
        redraw();
    }
    void vocabulary(String[] labels){
        words=labels;
        redraw();
    }
    private void redraw(){
        text.setText(live?draft.substring(0,cursor)+"│"+draft.substring(cursor):draft.toString());
        if(!live)return;
        completions.removeAllViews();
        if(cursor<draft.length() && Character.isLetter(draft.charAt(cursor)))return;
        int from=cursor;
        while(from>0 && Character.isLetter(draft.charAt(from-1)))from--;
        final int start=from;
        String prefix=draft.substring(start,cursor);
        if(prefix.length()<2)return;
        for(String word:words){
            if(word.length()<=prefix.length() || word.length()>limit-draft.length()+prefix.length()
                    || !word.regionMatches(true,0,prefix,0,prefix.length()))continue;
            String choice=prefix+word.substring(prefix.length());
            add(completions,choice,()->{
                draft.replace(start,cursor,choice);
                cursor=start+choice.length();
                redraw();
            });
            if(completions.getChildCount()>=3)break;
        }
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
