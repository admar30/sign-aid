package au.signaid.pilot;

import android.content.*;
import android.inputmethodservice.InputMethodService;
import android.os.*;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.Locale;

public final class SignKeyboard extends InputMethodService {
    private LinearLayout panel;
    private final Handler clock=new Handler(Looper.getMainLooper());
    private final Runnable expiry=()->{Pass.shared.clearPending();refresh();};

    @Override public boolean onEvaluateFullscreenMode(){return false;}
    @Override public View onCreateInputView(){
        panel=Ui.stack(this);Ui.pad(panel,18,12);panel.setBackgroundColor(Ui.BG);
        ScrollView scroll=new ScrollView(this);scroll.addView(panel);return scroll;
    }
    @Override public void onStartInput(EditorInfo info,boolean restarting){
        super.onStartInput(info,restarting);
        // A non-editable camera window may receive an empty input connection during the round trip.
        if(!Pass.HOST.equals(info.packageName) &&
            !(getPackageName().equals(info.packageName) && info.inputType==InputType.TYPE_NULL))Pass.shared.reset();
    }
    @Override public void onStartInputView(EditorInfo info,boolean restarting) {
        super.onStartInputView(info,restarting); refresh();
    }
    @Override public void onFinishInputView(boolean finishing){
        super.onFinishInputView(finishing);
        clock.removeCallbacks(expiry);
        Pass.shared.clearPending();
        if(panel!=null)panel.removeAllViews();
    }
    @Override public void onDestroy(){
        clock.removeCallbacksAndMessages(null);
        Pass.shared.reset();super.onDestroy();
    }
    private String field(){
        EditorInfo info=getCurrentInputEditorInfo();
        InputConnection input=getCurrentInputConnection();
        if(info==null || input==null || !Pass.HOST.equals(info.packageName))return null;
        int mode=info.inputType & (InputType.TYPE_MASK_CLASS|InputType.TYPE_MASK_VARIATION);
        if(mode!=InputType.TYPE_CLASS_TEXT && mode!=(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE)
           && mode!=(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE))return null;
        if((info.imeOptions & EditorInfo.IME_MASK_ACTION)==EditorInfo.IME_ACTION_SEARCH ||
           (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0)return null;
        String hint=String.valueOf(info.hintText).toLowerCase(Locale.ROOT);
        if(hint.contains("search") || hint.contains("password"))return null;
        try {
            ExtractedTextRequest req=new ExtractedTextRequest();
            req.hintMaxChars=1;
            ExtractedText txt=input.getExtractedText(req,0);
            if(txt==null || txt.startOffset!=0 || txt.text==null || txt.text.length()!=0 ||
                    txt.selectionStart!=0 || txt.selectionEnd!=0)return null;
        } catch(RuntimeException e){return null;}
        return info.packageName+"/"+info.fieldId+"/"+mode+"/"+info.imeOptions+"/"+hint;
    }
    private void refresh(){
        if(panel==null)return;
        clock.removeCallbacks(expiry);
        panel.removeAllViews();
        String key=field();
        String pending=Pass.shared.peek(key,SystemClock.elapsedRealtime());
        Ui.tag(panel,"SIGN AID    /    PRIVATE PILOT");
        if(key==null){
            Ui.body(panel,"Choose an empty English source field in Google Translate. For typing, switch keyboards.");
            Ui.other(panel,"Check field again",this::refresh);
        }else if(pending!=null){
            Ui.text(panel,pending,21,Ui.INK,true,6);
            Ui.body(panel,"Check that this is the English source field. Google may process or save inserted text.");
            Ui.primary(panel,"Insert into Google Translate",()->insert(pending));
            Ui.other(panel,"Discard draft",()->{Pass.shared.reset();refresh();});
            clock.postDelayed(expiry,60000);
        }else{
            Ui.body(panel,"Confirm this is the empty English source field. Other fields aren’t supported.");
            Ui.primary(panel,"Sign-to-text",()->openCamera(key,Live.class));
            Ui.other(panel,"Use camera for Auslan",()->openCamera(key,Capture.class));
        }
        Ui.other(panel,"Switch keyboard",()->{Pass.shared.reset();Ui.switcher(this);});
    }
    private void openCamera(String key,Class<?> activity){
        String fresh=field();
        if(!key.equals(fresh)){refresh();return;}
        long token=Pass.shared.start(key,SystemClock.elapsedRealtime());
        try{
            startActivity(new Intent(this,activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra("session",token));
        }catch(RuntimeException e){
            Pass.shared.reset();Ui.note(this,"Camera screen unavailable. Open Sign Aid from your apps.");
        }
    }
    private void insert(String shown) {
        String value=Pass.shared.consume(field(),SystemClock.elapsedRealtime(),shown);
        boolean ok=false;
        try{
            InputConnection c=getCurrentInputConnection();
            if(value!=null && c!=null)ok=c.commitText(value,1);
        }catch(RuntimeException ignored){}
        refresh();
        if(!ok)Ui.note(this,"Check the field. Nothing will be retried.");
        else requestHideSelf(0);
    }
}
