package au.signaid.pilot;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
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

/** The preview, recording and review screens share no persistent state. */
public final class Capture extends ComponentActivity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final List<float[]> frames=new ArrayList<>(), examples=new ArrayList<>();
    private ProcessCameraProvider provider;
    private Vision vision; // worker thread only
    private Engine engine;
    private Catalogue catalogue;
    private long session;
    private boolean personal, teaching, awaitingPermission, granted, front=true, approved;
    private String label="", prefix="";
    private volatile int generation;
    private boolean armed;
    private long begin, last;
    private int invalid;
    private TextView help;
    private Button record;

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        session=getIntent().getLongExtra("session",0);
        teaching=session==0 && getIntent().getBooleanExtra("teach",false);
        personal=session==0 && getIntent().getBooleanExtra("personal",false);
        if(state!=null || (session!=0 && !Pass.shared.capturing(session,now()))){finish();return;}
        if(personal){
            try{engine=Library.personal(this);}
            catch(IOException ex){Ui.note(this,"Shortcuts unavailable.");finish();return;}
            if(teaching)edit("");
            else consent();
        }else{
            screen("Loading vocabulary…");
            int g=generation;
            worker.execute(()->{
                try{
                    Catalogue ready=Library.catalogue(getApplicationContext());
                    ui.post(()->{if(g==generation && !isFinishing()){catalogue=ready;consent();}});
                }catch(IOException ex){
                    ui.post(()->{if(g==generation){Ui.note(this,"Vocabulary unavailable. No capture started.");finish();}});
                }
            });
        }
    }
    private static long now(){return SystemClock.elapsedRealtime();}
    private LinearLayout screen(String title){
        LinearLayout p=Ui.page(this);
        Ui.tag(p,teaching?"TEACH    /    ON THIS PHONE":personal?"PERSONAL    /    SHORTCUTS":"PILOT    /    ISOLATED SIGNS");
        Ui.title(p,title);
        return p;
    }
    private void consent(){
        LinearLayout p=screen(teaching?"Teach “"+label+"”":"Before the camera opens");
        Ui.body(p,"Everyone in view must agree. Adults only. Frame one person, with their face, shoulders and both hands visible. Choose a well-lit spot.");
        Ui.body(p,"The camera runs on this phone. No video is saved or sent. Sign once, then lower your hands. Allow two seconds to get ready and four to sign.");
        if(teaching){
            Ui.body(p,"Three motion examples and this label will be saved here until you delete them or uninstall. Saving replaces the same label. Use only your own signing.");
        }else{
            Ui.body(p,"Suggestions may be inaccurate. Only use for low-risk tests. Check every word before sending. Google may store or process shared English.");
            if(personal)Ui.body(Ui.card(p,Ui.WHITE),String.join("  ·  ",engine.words.keySet()));
            else Ui.body(Ui.card(p,Ui.WHITE),"3,215 sign labels. Try one sign at a time. The English label may have several meanings. Check the wording before sharing.");
            if(session!=0)try{
                Engine own=Library.personal(this);
                if(own.words.size()>=2)Ui.other(p,personal?"Switch to pilot vocabulary":"Use my own shortcuts",()->{
                    engine=own;personal=!personal;consent();
                });
            }catch(IOException ignored){}
        }
        Ui.primary(p,teaching?"I agree to save my examples":"Everyone agrees · Open camera",this::ask);
        if(!teaching)Ui.other(p,"Type instead",()->edit(prefix));
        Ui.other(p,"Cancel",this::finish);
    }
    private void ask(){
        if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED){granted=true;preview();return;}
        awaitingPermission=true;
        requestPermissions(new String[]{Manifest.permission.CAMERA},51);
    }
    @Override public void onRequestPermissionsResult(int id,String[] perms,int[] results){
        super.onRequestPermissionsResult(id,perms,results);
        if(id!=51)return;
        awaitingPermission=false;
        if(results.length==0 || results[0]!=PackageManager.PERMISSION_GRANTED){
            Ui.note(this,"Camera access declined. Nothing was captured.");finish();return;
        }
        granted=true;
        preview();
    }
    private void preview(){
        release();
        if(!granted || checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){consent();return;}
        int g=generation;
        LinearLayout p=Ui.page(this);
        Ui.tag(p,teaching?"EXAMPLE "+(examples.size()+1)+" OF 3    /    "+label:"ONE SIGN    /    CAMERA ON");
        help=Ui.text(p,"Opening camera…",18,Ui.INK,true,8);
        help.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        PreviewView view=new PreviewView(this);
        view.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        view.setScaleType(PreviewView.ScaleType.FIT_CENTER);
        view.setBackgroundColor(Ui.INK);
        view.setContentDescription("Live camera preview");
        Ui.add(p,view,10).getLayoutParams().height=Math.min(Ui.dp(this,380),getResources().getDisplayMetrics().heightPixels*44/100);
        record=Ui.primary(p,"Loading camera…",()->{
            if(!armed){
                armed=true;begin=now()+2000;last=0;invalid=0;
                frames.clear();countdown(g);
            }else if(now()<begin)preview();
            else complete(false);
        });
        record.setEnabled(false);
        Ui.other(p,front?"Use rear camera":"Use front camera",()->{front=!front;preview();});
        Ui.other(p,"Cancel and close",this::finish);
        Ui.body(p,"Keep your face, upper body and hands in view. Lower your hands after signing.");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        var future=ProcessCameraProvider.getInstance(this);
        future.addListener(()->{
            if(generation!=g || isFinishing())return;
            try{
                provider=future.get();
                Preview preview=new Preview.Builder().build();
                preview.setSurfaceProvider(view.getSurfaceProvider());
                ImageAnalysis analyzer=new ImageAnalysis.Builder().setTargetResolution(new Size(640,480))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
                analyzer.setAnalyzer(worker,img->analyze(img,g));
                provider.bindToLifecycle(this,front?CameraSelector.DEFAULT_FRONT_CAMERA:CameraSelector.DEFAULT_BACK_CAMERA,preview,analyzer);
            }catch(Exception e){fail("This camera could not open. Check access or switch cameras.");}
        },getMainExecutor());
        ui.postDelayed(()->{if(generation==g && !record.isEnabled())fail("Camera or motion tracker unavailable.");},15000);
    }
    private void analyze(ImageProxy img,int g){
        long time=now();
        try{
            if(g!=generation)return;
            if(vision==null)vision=new Vision(getApplicationContext());
            Vision.Frame f=vision.scan(img,personal);
            ui.post(()->{
                if(g!=generation || isFinishing())return;
                if(!armed){
                    if(!record.isEnabled()){record.setEnabled(true);record.setText(R.string.start);}
                    if(!f.advice.contentEquals(help.getText()))help.setText(f.advice);
                    return;
                }
                if(time<begin)return;
                if(f.crowded){fail(f.advice);return;}
                if(f.features==null){invalid++;help.setText(f.advice);return;}
                if(last>0 && time-last>850){fail("Tracking was interrupted. Keep your hands in the frame.");return;}
                frames.add(f.features);last=time;
                help.setText(R.string.signing);
            });
        }catch(RuntimeException|LinkageError ex){
            ui.post(()->{if(g==generation)fail("Motion tracker unavailable on this device.");});
        }finally{img.close();}
    }
    private void countdown(int g){
        if(g!=generation || !armed)return;
        long elapsed=now()-begin;
        if(elapsed>=4000){complete(true);return;}
        if(elapsed<0){
            help.setText(getString(R.string.ready,(-elapsed+999)/1000));
            record.setText(R.string.cancel_countdown);
        }else{
            if(frames.isEmpty() && invalid==0)help.setText(R.string.now);
            record.setText(getString(R.string.stop,(4999-elapsed)/1000));
        }
        ui.postDelayed(()->countdown(g),100);
    }
    private void complete(boolean timed){
        long elapsed=now()-begin;
        float[] sample=elapsed<400 || frames.size()<6 || (last-begin<300) || elapsed>4800
            || (timed && last>begin+3800 && frames.size()>1 && raised(frames.get(frames.size()-1)))
            ?null:personal?Engine.sequence(frames):catalogue.sequence(frames);
        release();
        if(sample==null){fail("I couldn’t read that. Try again or type. Sign once, then lower your hands.");return;}
        if(teaching){
            examples.add(sample);
            if(examples.size()<3){
                LinearLayout p=screen("Example "+examples.size()+" saved in memory");
                Ui.body(p,"Repeat “"+label+"” with the same meaning. Nothing is saved to storage until all three examples are confirmed.");
                Ui.primary(p,"Take next example",this::preview);
                Ui.other(p,"Cancel teaching",this::finish);
            }else{
                LinearLayout p=screen("Save “"+label+"”?");
                Ui.body(p,"Three examples will stay on this device. An existing shortcut with this label will be replaced.");
                Ui.primary(p,"Save shortcut",()->{
                    try{Library.teach(this,label,examples);Ui.note(this,"Shortcut saved.");finish();}
                    catch(IOException ex){Ui.note(this,"Could not save. Check storage and the 20-label limit.");}
                });
                Ui.other(p,"Discard examples",this::finish);
            }
            return;
        }
        int g=generation;
        LinearLayout p=screen("Checking the sign…");
        Ui.other(p,"Discard and close",this::finish);
        worker.execute(()->{
            String word;
            if(personal){
                Engine.Guess guess=engine.predict(sample);
                word=guess.accepted()?guess.word:null;
            }else{
                Catalogue.Result result=catalogue.rank(catalogue.scores(sample));
                word=result.accepted?catalogue.labels[result.rank[0]]:null;
            }
            ui.post(()->{
                if(g!=generation || isFinishing())return;
                if(word==null){fail("I couldn’t read that. Try again or type.");return;}
                review(prefix.isEmpty()?word:prefix+" "+word,true);
            });
        });
    }
    private boolean raised(float[] f){
        return f[1]<.78 || f[(personal?Engine.SIDE:Pose.SIDE)+1]<.78;
    }
    private void fail(String message){
        release();
        LinearLayout p=screen("No match");
        Ui.body(p,message);
        Ui.primary(p,"Try again",this::preview);
        Ui.other(p,"Switch camera and retry",()->{front=!front;preview();});
        if(!teaching)Ui.other(p,"Type instead",()->edit(prefix));
        Ui.other(p,"Discard and close",this::finish);
    }
    private void edit(String initial){
        LinearLayout p=screen(teaching?"Name this shortcut":"Your English wording");
        new TouchEditor(p,initial,teaching?100:200,value->{
            if(teaching){label=value;consent();}
            else review(value,false);
        });
        Ui.other(p,"Discard and close",this::finish);
    }
    private void review(String value,boolean predicted){
        LinearLayout p=screen(predicted?"Is this what you meant?":"Check your wording");
        LinearLayout card=Ui.card(p,Ui.MINT);
        Ui.tag(card,predicted?"SUGGESTION    /    UNVERIFIED":"MANUALLY ENTERED");
        Ui.text(card,value,26,Ui.INK,true,10);
        if(!prefix.isEmpty())Ui.body(p,"Words are joined in the order you chose. Edit the English before sharing.");
        Ui.body(p,"Check every word. Google may process or save English you send. Set English as the source in Google Translate.");
        if(value.length()<=200){
            Ui.primary(p,session==0?"Share English with Google Translate":"Approve and return to keyboard",()->send(value));
            if(granted && value.length()<99)Ui.other(p,"Keep wording and add a sign",()->{prefix=value;preview();});
        }
        Ui.other(p,"Edit wording",()->edit(value));
        if(granted)Ui.other(p,"Retry last sign",this::preview);
        Ui.other(p,"Discard and close",this::finish);
    }
    private void send(String value){
        if(approved || isFinishing())return;
        if(session!=0){
            approved=Pass.shared.approve(session,value,now());
            if(approved){
                long id=session;
                new Handler(Looper.getMainLooper()).postDelayed(()->Pass.shared.cancel(id),60000);
            }
            if(!approved)Ui.note(this,"This field expired. Start again from Translate.");
            finish();return;
        }
        Intent intent=new Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(Pass.HOST)
            .putExtra(Intent.EXTRA_TEXT,value);
        try{startActivity(intent);finish();}
        catch(ActivityNotFoundException|SecurityException ex){Ui.note(this,"This version of Translate cannot receive shared text. Try the Sign Aid keyboard.");}
    }
    private void release(){
        generation++;armed=false;frames.clear();ui.removeCallbacksAndMessages(null);
        if(provider!=null){provider.unbindAll();provider=null;}
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if(!worker.isShutdown())worker.execute(()->{if(vision!=null){vision.close();vision=null;}});
    }
    @Override protected void onPause(){
        if(!awaitingPermission){
            release();examples.clear();label="";prefix="";
            if(!approved && session!=0)Pass.shared.cancel(session);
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
