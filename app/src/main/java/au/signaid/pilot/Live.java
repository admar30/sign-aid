package au.signaid.pilot;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Matrix;
import android.os.*;
import android.speech.tts.*;
import android.text.*;
import android.text.style.ForegroundColorSpan;
import android.util.Size;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

/** Private front-camera keyboard surface. Only the review screen can approve text. */
public final class Live extends ComponentActivity {
    private final LiveDraft draft=new LiveDraft();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile int generation;
    private volatile boolean ending;
    private boolean awaiting,consented,approved,started;
    private long session;
    private ProcessCameraProvider provider;
    private Vision vision;
    private LiveTurns turns;
    private TextView field,status;
    private boolean wasPreview;
    private LinearLayout strip;
    private TextToSpeech speech;

    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        session=getIntent().getLongExtra("session",0);
        if(saved!=null || (session!=0 && !Pass.shared.capturing(session,SystemClock.elapsedRealtime()))){
            finish();return;
        }
        setup();
    }
    private LinearLayout page(){
        LinearLayout p=Ui.page(this);
        Ui.tag(p,"AUSLAN    →    ENGLISH");
        return p;
    }
    private void setup(){
        LinearLayout p=page();
        Ui.title(p,"Sign-to-text");
        Ui.body(p,"Place your phone upright. Fit your face, shoulders and both hands in the front camera.");
        LinearLayout box=Ui.card(p,Ui.MINT);
        Ui.text(box,"Start signing when ready",20,Ui.INK,true,0);
        Ui.body(box,"Sign one short turn. Move your hands out of view for half a second to finish. Repeat for the next turn.");
        Ui.body(box,"Tap Sign-to-text to type instead. Tap ✓ Done to check your message.");
        Ui.body(p,"Limited phrase recognition. This pilot can miss signs and choose wrong words. Use only for low-risk practice.");
        Ui.body(p,"Next opens the camera. Continue only if everyone in view agrees. Video and landmarks stay in memory on this phone. Nothing goes to Translate without approval.");
        Ui.primary(p,"Next",this::requestCamera);
        Ui.other(p,"Type instead",this::edit);
        Ui.other(p,"Cancel",this::finish);
    }
    private void requestCamera(){
        if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED){
            consented=true;camera();return;
        }
        awaiting=true;
        requestPermissions(new String[]{Manifest.permission.CAMERA},73);
    }
    @Override public void onRequestPermissionsResult(int code,String[] list,int[] results){
        super.onRequestPermissionsResult(code,list,results);
        if(code!=73 || !awaiting || isFinishing())return;
        awaiting=false;
        if(results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED){
            consented=true;camera();
        }else failure("Camera access was declined. You can still type your message.");
    }
    private void resumeCamera(){
        if(consented && checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)camera();
        else setup();
    }

    private Button chip(LinearLayout row,String title,boolean primary,Runnable action){
        Button b=new Button(this);
        b.setText(title);b.setTextSize(14);b.setAllCaps(false);
        b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(Ui.dp(this,48));
        Ui.pad(b,9,6);
        b.setTextColor(primary?Ui.WHITE:Ui.INK);
        b.setBackground(Ui.round(this,primary?Ui.GREEN:0xffe0ebe5,14));
        b.setOnClickListener(v->action.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);
        lp.setMarginEnd(Ui.dp(this,5));
        row.addView(b,lp);
        return b;
    }
    private LinearLayout bar(LinearLayout page){
        HorizontalScrollView scroll=Ui.add(page,new HorizontalScrollView(this),8);
        LinearLayout row=new LinearLayout(this);scroll.addView(row);
        return row;
    }
    Landmarks renderCamera(){
        release();
        started=false;ending=false;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout p=page();
        Ui.pad(p,12,8);
        field=Ui.text(p,"",21,Ui.INK,true,8);
        field.setMinLines(2);field.setHint("Your words will appear here");
        field.setHintTextColor(Ui.GRAY);
        field.setBackground(Ui.round(this,Ui.WHITE,16));Ui.pad(field,14,12);
        field.setOnClickListener(v->complete(this::edit));
        strip=bar(p);
        showDraft("");suggestions();
        status=Ui.text(p,"Opening front camera…",15,Ui.GREEN,true,8);
        FrameLayout frame=new FrameLayout(this);
        int height=Math.max(Ui.dp(this,190),Math.round(getResources().getDisplayMetrics().heightPixels*.43f));
        Ui.add(p,frame,8).getLayoutParams().height=height;
        frame.setBackground(Ui.round(this,0xff112c2b,16));frame.setClipToOutline(true);
        Landmarks overlay=new Landmarks(this);
        PreviewView preview=overlay.preview;
        preview.setScaleType(PreviewView.ScaleType.FIT_CENTER);
        preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        preview.setContentDescription("Mirrored front camera with face, arm and hand landmarks");
        frame.addView(preview,-1,-1);
        frame.addView(overlay,-1,-1);
        LinearLayout toolbar=bar(p);
        chip(toolbar,"Sign-to-text",true,()->complete(this::edit))
            .setContentDescription("Sign-to-text · Switch to typing");
        chip(toolbar,"✓ Done",true,()->complete(this::review));
        Button size=chip(toolbar,"Minimize",false,()->{});
        size.setOnClickListener(v->{
            boolean small=frame.getLayoutParams().height==height;
            frame.getLayoutParams().height=small?Ui.dp(this,112):height;
            frame.requestLayout();size.setText(small?"Expand":"Minimize");
        });
        Ui.text(p,"Limited phrase recognition · Move hands out to finish each turn.",13,Ui.GRAY,false,8);
        Ui.other(p,"Discard and close",this::finish);
        return overlay;
    }
    private void camera(){
        Landmarks overlay=renderCamera();
        int g=generation;
        try{
            var future=ProcessCameraProvider.getInstance(this);
            future.addListener(()->{
                if(!active(g) || ending)return;
                try{
                    provider=future.get();
                    Preview feed=new Preview.Builder().build();
                    feed.setSurfaceProvider(overlay.preview.getSurfaceProvider());
                    ImageAnalysis analysis=new ImageAnalysis.Builder().setTargetResolution(new Size(640,480))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
                    analysis.setAnalyzer(worker,img->analyze(img,overlay,g));
                    provider.bindToLifecycle(this,CameraSelector.DEFAULT_FRONT_CAMERA,feed,analysis);
                }catch(Exception e){failure("Front camera unavailable. Check camera access or type instead.");}
            },getMainExecutor());
        }catch(RuntimeException e){failure("The camera could not open.");return;}
        ui.postDelayed(()->{if(active(g) && !started && !ending)failure("The front camera did not start.");},18000);
    }

    private boolean active(int g){return generation==g && !isFinishing();}
    private void analyze(ImageProxy image,Landmarks overlay,int g){
        try{
            if(g!=generation || ending)return;
            if(vision==null)vision=new Vision(getApplicationContext());
            if(turns==null)turns=new LiveTurns(Library.reader(getApplicationContext()));
            Vision.Frame frame=vision.scan(image,false,true,false);
            Matrix mapping=Landmarks.toSensor(image,frame);
            LiveTurns.Update update=turns.frame(frame,image.getImageInfo().getTimestamp()/1000000);
            ui.post(()->{
                if(!active(g))return;
                started=true;
                overlay.show(frame.marks,mapping);
                display(update);
            });
        }catch(IOException|RuntimeException|LinkageError ex){
            ui.post(()->{if(active(g))failure("The tracker or recognition models could not start.");});
        }finally{image.close();}
    }
    private void showDraft(String preview){
        SpannableString s=new SpannableString(draft.combined(preview));
        if(!preview.isEmpty())s.setSpan(new ForegroundColorSpan(Ui.GREEN),draft.text().length(),s.length(),0);
        boolean provisional=!preview.isEmpty();
        if(!s.toString().contentEquals(field.getText()) || wasPreview!=provisional)field.setText(s);
        wasPreview=provisional;
    }
    void display(LiveTurns.Update update){
        if(update.completed){
            if(update.missed()){failure(update.status);return;}
            if(!draft.append(update.text)){failure("That turn exceeds the 200 character limit.");return;}
            suggestions();
        }
        showDraft(update.completed?"":update.text);
        if(!update.status.contentEquals(status.getText()))status.setText(update.status);
    }
    // Finish on the same serial worker as frame analysis. Earlier UI posts run before the transition.
    private void complete(Runnable next){
        if(ending)return;
        ending=true;
        int g=generation;
        status.setText(R.string.finishing);
        worker.execute(()->{
            try{
                LiveTurns.Update finalTurn=turns==null?null:turns.finish();
                ui.post(()->{
                    if(!active(g))return;
                    if(finalTurn!=null)display(finalTurn);
                    if(!active(g))return;
                    release();
                    next.run();
                });
            }catch(RuntimeException e){ui.post(()->{if(active(g))failure("Could not finish the turn.");});}
        });
    }
    private void suggestions(){
        strip.removeAllViews();
        chip(strip,"Keyboard",false,()->complete(this::edit));
        if(draft.empty())return;
        chip(strip,"Re-sign",false,()->{
            if(!ending){draft.undo();showDraft("");suggestions();}
        });
        for(String option:new String[]{draft.suggestion(),draft.formatted("."),draft.formatted("?")}){
            if(option==null || option.isEmpty() || option.equals(draft.text()) || option.length()>LiveDraft.LIMIT)continue;
            chip(strip,option,false,()->{
                if(!ending){draft.replace(option);showDraft("");suggestions();}
            });
        }
    }
    private void failure(String message){
        release();
        LinearLayout p=page();
        Ui.title(p,message);
        if(!draft.empty()){
            Ui.body(p,"Earlier turns are still here. This turn was left out.");
            Ui.text(Ui.card(p,Ui.WHITE),draft.text(),20,Ui.INK,true,0);
        }
        Ui.primary(p,"Re-sign",this::resumeCamera);
        Ui.other(p,"Type instead",this::edit);
        if(!draft.empty())Ui.other(p,"Skip this turn and review",this::review);
        Ui.other(p,"Discard and close",this::finish);
    }
    private void edit(){
        stopSpeech();
        LinearLayout p=page();
        Ui.title(p,"Edit message");
        TouchEditor editor=new TouchEditor(p,draft.text(),LiveDraft.LIMIT,
            value->{draft.replace(value);review();},
            value->{draft.replace(value);resumeCamera();});
        int g=generation;
        worker.execute(()->{
            try{
                String[] labels=Library.catalogue(getApplicationContext()).labels.clone();
                Arrays.sort(labels,Comparator.comparingInt(String::length).thenComparing(String.CASE_INSENSITIVE_ORDER));
                ui.post(()->{if(active(g) && p.isAttachedToWindow())editor.vocabulary(labels);});
            }catch(IOException ignored){ /* Typing works without completions. */ }
        });
        Ui.other(p,"Cancel edits",()->{if(draft.empty())resumeCamera();else review();});
        Ui.other(p,"Discard and close",this::finish);
    }
    private void review(){
        if(draft.empty()){edit();return;}
        stopSpeech();
        LinearLayout p=page();
        Ui.title(p,"Check your message");
        String value=draft.text();
        TextView message=Ui.text(Ui.card(p,Ui.WHITE),value,25,Ui.INK,true,0);
        message.setOnClickListener(v->expanded());
        Ui.body(p,"Tap the message to show it full screen or read it aloud.");
        Ui.other(p,"Edit wording",this::edit);
        Ui.other(p,"Keep signing",this::resumeCamera);
        Ui.other(p,"Re-sign message",()->{draft.replace("");resumeCamera();});
        Ui.body(p,"Check every word. Google may process or save the text you send.");
        Ui.primary(p,session==0?"Share English with Google Translate":"Approve and return to keyboard",()->{
            if(!approved && value.equals(draft.text()))approved=Handoff.send(this,session,value);
        });
        Ui.other(p,"Discard and close",this::finish);
    }
    private void expanded(){
        LinearLayout p=page();
        Ui.text(Ui.card(p,Ui.WHITE),draft.text(),34,Ui.INK,true,0);
        Ui.body(p,"Read aloud gives this text to your phone’s speech engine. An installed offline English voice is required.");
        Ui.primary(p,"Read aloud",this::speak);
        Ui.other(p,"Stop reading",this::stopSpeech);
        Ui.other(p,"Back to review",this::review);
    }
    private void speak(){
        stopSpeech();
        int g=generation;
        try{
            TextToSpeech[] instance=new TextToSpeech[1];
            speech=instance[0]=new TextToSpeech(this,code->ui.post(()->{
                if(!active(g) || speech==null || speech!=instance[0])return;
                try{
                    if(code==TextToSpeech.SUCCESS && speech.getVoices()!=null){
                        for(Voice voice:speech.getVoices()){
                            if(!voice.isNetworkConnectionRequired() && "en".equals(voice.getLocale().getLanguage())
                                && !voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
                                && speech.setVoice(voice)==TextToSpeech.SUCCESS
                                && speech.speak(draft.text(),TextToSpeech.QUEUE_FLUSH,null,"message")==TextToSpeech.SUCCESS)return;
                        }
                    }
                }catch(RuntimeException ignored){}
                stopSpeech();Ui.note(this,"Install an offline English voice to read aloud.");
            }));
        }catch(RuntimeException e){Ui.note(this,"Speech service unavailable.");}
    }
    private void stopSpeech(){
        if(speech!=null){speech.stop();speech.shutdown();speech=null;}
    }
    private void release(){
        generation++;ending=true;
        ui.removeCallbacksAndMessages(null);
        if(provider!=null){provider.unbindAll();provider=null;}
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if(!worker.isShutdown())worker.execute(()->{
            turns=null;
            if(vision!=null){vision.close();vision=null;}
        });
        stopSpeech();
    }
    @Override protected void onPause(){
        if(!awaiting){
            release();draft.replace("");
            if(session!=0 && !approved)Pass.shared.cancel(session);
            if(!isFinishing())finish();
        }
        super.onPause();
    }
    @Override protected void onDestroy(){
        release();worker.shutdown();
        if(session!=0 && !approved)Pass.shared.cancel(session);
        super.onDestroy();
    }
}
