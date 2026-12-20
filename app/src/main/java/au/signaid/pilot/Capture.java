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
    enum Mode {
        SINGLE("One sign",4000), PACED("Paced sentence",20000),
        PHRASE("Connected phrase",8000), LETTERS("Letter by letter",20000), SPELL("Continuous fingerspelling",6000);
        final String title;
        final int duration;
        Mode(String title,int duration){this.title=title;this.duration=duration;}
    }
    private Mode mode=Mode.SINGLE;
    private Connected sequenceModel;
    private Segments segments;
    private Engine extra;
    private final Map<float[],float[]> sparseFrames=new IdentityHashMap<>();
    private List<String> words;
    private long lastPreview,faceMissing;
    private TextView partial;
    private boolean paced(){return mode==Mode.PACED || mode==Mode.LETTERS;}
    private boolean connected(){return mode==Mode.PHRASE || mode==Mode.SPELL;}

    private void choose(Mode selection){
        mode=selection;
        personal=false;
        extra=null;
        sequenceModel=null;
        if(!connected()){consent();return;}
        int g=++generation;
        LinearLayout p=screen("Checking model…");
        Ui.other(p,"Cancel",this::finish);
        worker.execute(()->{
            try{
                Connected candidate=Library.connected(getApplicationContext(),selection==Mode.SPELL);
                ui.post(()->{
                    if(g!=generation || isFinishing())return;
                    sequenceModel=candidate;
                    consent();
                });
            }catch(IOException e){
                ui.post(()->{
                    if(g!=generation || isFinishing())return;
                    mode=Mode.SINGLE;
                    consent();
                    Ui.note(this,"The experimental model could not be verified. One sign is available.");
                });
            }
        });
    }

    private String instructions(){
        switch(mode){
            case PACED:return "Sign up to ten words in 20 seconds. Lower both hands for half a second between signs. Tap Stop after the last sign. Check any suggested English against your original words.";
            case LETTERS:return "Sign one letter at a time. Lower hands for half a second between letters, including repeats. Up to ten per turn. The base model lacks O and Q. Type corrections or teach both letters in My own signs.";
            case PHRASE:return "Sign one listed expression naturally in up to eight seconds. Keep hands, face and upper body visible. Tap Stop when done. Only the listed expressions are supported.";
            case SPELL:return "Fingerspell one listed word at a steady pace. Tap Stop immediately afterwards. Only these 88 whole words are candidates. For other words try Letter by letter.";
            default:return "Sign once, then lower your hands. You have four seconds.";
        }
    }

    private void modes(LinearLayout p){
        if(!prefix.isEmpty())Ui.text(Ui.card(p,Ui.MINT),prefix,20,Ui.INK,true,4);
        Ui.body(p,"You have two seconds to get ready. "+instructions());
        if(mode==Mode.SINGLE)Ui.body(p,"3,215 individual sign labels. A label can have several meanings.");
        else Ui.body(p,"Experimental. The draft may miss words or change the meaning. Keep using an interpreter when needed.");
        if(mode==Mode.LETTERS)try{
            Engine available=Segments.extraLetters(Library.personal(this));
            if(available!=null){
                if(extra!=null)extra=available;
                Ui.other(p,extra==null?"Use my O and Q for this draft":"Stop using my O and Q",()->{
                    extra=extra==null?available:null;
                    consent();
                });
            }else extra=null;
        }catch(IOException error){extra=null;Ui.body(p,"Personal letters unavailable. You can type corrections.");}
        if(connected()){
            Ui.body(p,mode==Mode.SPELL?"Research preview. Only words on the spelling list can be recognised. Check every letter. For other names, try Letter by letter.":"Research preview. Sign one listed phrase. Other phrases can be missed or mistaken for a listed one. Check the meaning before sharing.");
            Ui.other(p,mode==Mode.SPELL?"See spelling list":"See phrase list",()->new android.app.AlertDialog.Builder(this)
                    .setTitle(mode.title).setMessage(String.join("  ·  ",Arrays.copyOfRange(sequenceModel.labels,1,sequenceModel.labels.length)))
                    .setPositiveButton("Close",null).show());
        }
        Ui.primary(p,"Everyone agrees · Open camera",this::ask);
        Ui.other(p,"Type instead",()->edit(prefix));
        Ui.tag(p,"CHANGE INPUT");
        for(Mode m:Mode.values())if(m!=mode)Ui.other(p,m.title,()->choose(m));
    }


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
        Ui.tag(p,teaching?"TEACH    /    ON THIS PHONE":personal?"PERSONAL    /    SHORTCUTS":"PILOT    /    "+mode.title.toUpperCase(Locale.ROOT));
        Ui.title(p,title);
        return p;
    }
    private void consent(){
        LinearLayout p=screen(teaching?"Teach “"+label+"”":personal?"Before the camera opens":mode.title);
        Ui.body(p,"Everyone in view must agree. Adults only. Frame one person, with their face, shoulders and both hands visible. Choose a well-lit spot.");
        Ui.body(p,"Video and movement stay on this phone. No video is saved or sent.");
        if(personal)Ui.body(p,"Allow two seconds to get ready. Sign once in four seconds, then lower your hands.");
        if(teaching){
            Ui.body(p,"Three motion examples and this label will be saved here until you delete them or uninstall. Saving replaces the same label. Use only your own signing.");
        }else{
            Ui.body(p,"Suggestions may be inaccurate. Only use for low-risk tests. Check every word before sending. Google may store or process shared English.");
            if(personal)Ui.body(Ui.card(p,Ui.WHITE),String.join("  ·  ",engine.words.keySet()));
            else modes(p);
            if(session!=0 && mode==Mode.SINGLE)try{
                Engine own=Library.personal(this);
                if(own.words.size()>=2)Ui.other(p,personal?"Switch to pilot vocabulary":"Use my own shortcuts",()->{
                    engine=own;personal=!personal;consent();
                });
            }catch(IOException ignored){}
        }
        if(personal)Ui.primary(p,teaching?"I agree to save my examples":"Everyone agrees · Open camera",this::ask);
        if(personal && !teaching)Ui.other(p,"Type instead",()->edit(prefix));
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
        Ui.tag(p,teaching?"EXAMPLE "+(examples.size()+1)+" OF 3    /    "+label:mode.title.toUpperCase(Locale.ROOT)+"    /    CAMERA ON");
        help=Ui.text(p,"Opening camera…",18,Ui.INK,true,8);
        help.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        PreviewView view=new PreviewView(this);
        view.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        view.setScaleType(PreviewView.ScaleType.FIT_CENTER);
        view.setBackgroundColor(Ui.INK);
        view.setContentDescription("Live camera preview");
        Ui.add(p,view,10).getLayoutParams().height=Math.min(Ui.dp(this,380),getResources().getDisplayMetrics().heightPixels*44/100);
        if(mode!=Mode.SINGLE)partial=Ui.text(p,"Draft stays on this phone",18,Ui.INK,true,6);
        record=Ui.primary(p,"Loading camera…",()->{
            if(!armed){
                armed=true;begin=now()+2000;last=0;invalid=0;
                segments=new Segments();words=new ArrayList<>();lastPreview=0;faceMissing=0;
                frames.clear();countdown(g);
            }else if(now()<begin)preview();
            else complete(false);
        });
        record.setEnabled(false);
        Ui.other(p,front?"Use rear camera":"Use front camera",()->{front=!front;preview();});
        Ui.other(p,"Cancel and close",this::finish);
        Ui.body(p,instructions());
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
            Vision.Frame f=vision.scan(img,personal,connected(),extra!=null);
            ui.post(()->{
                if(g!=generation || isFinishing())return;
                if(!armed){
                    if(!record.isEnabled()){record.setEnabled(true);record.setText(R.string.start);}
                    if(!f.advice.contentEquals(help.getText()))help.setText(f.advice);
                    return;
                }
                if(time<begin)return;
                if(f.crowded){fail(f.advice);return;}
                if(mode!=Mode.SINGLE){stream(f,time,g);return;}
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
        if(elapsed>=mode.duration){complete(true);return;}
        if(elapsed<0){
            help.setText(getString(R.string.ready,(-elapsed+999)/1000));
            record.setText(R.string.cancel_countdown);
        }else{
            if(!paced() && frames.isEmpty() && invalid==0)help.setText(R.string.now);
            record.setText(getString(R.string.stop,(mode.duration+999-elapsed)/1000));
        }
        ui.postDelayed(()->countdown(g),100);
    }
    private void queuePart(List<float[]> part,int g){
        if(part==null)return;
        List<String> current=words;
        boolean letters=mode==Mode.LETTERS;
        Engine supplemental=letters?extra:null;
        List<float[]> sparse=new ArrayList<>();
        if(supplemental!=null)for(float[] frame:part)sparse.add(sparseFrames.remove(frame));
        worker.execute(()->{
            String label=Segments.recognise(catalogue,part,letters);
            if(label==null && supplemental!=null)label=Segments.supplement(supplemental,sparse);
            current.add(label==null?"[…]":label);
            String line=String.join(letters?"":"  ",current);
            ui.post(()->{if(g==generation && armed)partial.setText(line);});
        });
    }

    private void stream(Vision.Frame f,long time,int g){
        if(!f.faceVisible){
            if(faceMissing==0)faceMissing=time;
            if(time-faceMissing>=600)fail("Face tracking interrupted. Please start the turn again.");
            else help.setText(f.advice);
            return;
        }
        faceMissing=0;
        if(paced()){
            if(extra!=null && f.features!=null)sparseFrames.put(f.features,f.sparse);
            try{queuePart(segments.add(f.features,time),g);}
            catch(IllegalStateException ex){fail("Keep each turn to ten signs or fewer.");return;}
            help.setText(segments.active()?"Signing · Lower hands between signs":"Next sign or Stop");
            return;
        }
        if(f.connected==null){
            help.setText(f.advice);
            return;
        }
        if(last>0 && time-last>700){
            fail("Hand tracking interrupted. Try the whole turn again.");
            return;
        }
        last=time;
        frames.add(f.connected);
        help.setText(R.string.turn_signing);
        if(frames.size()>=6 && time-lastPreview>=700){
            lastPreview=time;
            List<float[]> snapshot=new ArrayList<>(frames);
            Connected model=sequenceModel;
            worker.execute(()->{
                Connected.Result r=model.predict(snapshot,false);
                ui.post(()->{
                    if(g==generation && armed)partial.setText(r.accepted?"Draft · "+r.text:"Reading movement…");
                });
            });
        }
    }

    private void completeTurn(boolean timed){
        if(faceMissing!=0 || (timed && (paced()?segments.active():last>now()-300))){
            fail("The turn may have been cut off. Try a shorter turn and tap Stop.");
            return;
        }
        if(paced())queuePart(segments.finish(),generation);
        else if(frames.size()<5 || last-begin<200){
            fail("Too few frames. Keep your face and hands visible.");
            return;
        }
        List<float[]> snapshot=new ArrayList<>(frames);
        List<String> parts=words;
        Connected model=sequenceModel;
        release();
        int g=generation;
        LinearLayout p=screen("Reviewing your turn…");
        Ui.other(p,"Discard and close",this::finish);
        // This executor serialises the final decode after all queued paced signs.
        worker.execute(()->{
            Connected.Result result=model==null?null:model.predict(snapshot);
            ui.post(()->{
                if(g!=generation || isFinishing())return;
                if(result==null){
                    if(parts.isEmpty()){fail("No signs found. Lift your hands and pause between signs.");return;}
                    reviewParts(parts);
                }else reviewConnected(result);
            });
        });
    }

    private String join(String text){return prefix.isEmpty()?text:prefix+" "+text;}

    void reviewConnected(Connected.Result result){
        if(result.accepted){
            review(join(mode==Mode.SPELL?result.text:Wording.sentence(result.text)),true);
            return;
        }
        LinearLayout p=screen("No confident match");
        Ui.body(p,"Nothing has been added. Try again or enter your own wording.");
        Ui.primary(p,"Try again",this::preview);
        if(result.possible){
            Ui.other(p,"Check a possible match",()->{
                LinearLayout check=screen("Possible match");
                String text=mode==Mode.SPELL?result.text:Wording.sentence(result.text);
                Ui.body(check,"Both models suggested this wording, but it may be wrong. Check it before adding it to your draft.");
                Ui.text(Ui.card(check,Ui.MINT),text,25,Ui.INK,true,8);
                Ui.primary(check,"Use this wording for review",()->review(join(text),true));
                Ui.other(check,"Back without adding",()->reviewConnected(result));
                Ui.other(check,"Discard and close",this::finish);
            });
        }
        Ui.other(p,"Type instead",()->edit(prefix));
        Ui.other(p,"Choose manually from the full list",()->{
            LinearLayout list=screen("Choose your own text");
            Ui.body(list,"All entries in alphabetical order. The camera did not identify your wording.");
            Ui.other(list,"Try again",this::preview);
            Ui.other(list,"Discard and close",this::finish);
            for(int i=1;i<sequenceModel.labels.length;i++){
                String t=sequenceModel.labels[i];
                String text=mode==Mode.SPELL?t:Wording.sentence(t);
                Ui.other(list,text,()->review(join(text),false));
            }
        });
        Ui.other(p,"Discard and close",this::finish);
    }

    void reviewParts(List<String> parts){
        boolean spelling=mode==Mode.LETTERS;
        LinearLayout p=screen(spelling?"Check your spelling":"Check each sign");
        if(spelling)Ui.text(Ui.card(p,Ui.MINT),String.join("",parts),23,Ui.INK,true,4);
        Ui.body(p,spelling?"Choose a letter to correct it, or type the whole word below.":"Choose a word to correct it. Fill every gap before reviewing English.");
        for(int i=0;i<parts.size();i++){
            int index=i;
            String token=parts.get(index);
            boolean missing=token.equals("[…]");
            Ui.other(p,(index+1)+"    "+(missing?"Missed sign · Type wording":token),()->{
                LinearLayout editor=screen("Correct sign "+(index+1));
                new TouchEditor(editor,missing?"":token,spelling?1:60,text->{
                    if(spelling && !text.matches("[A-Za-z]")){Ui.note(this,"Choose a letter from A to Z.");return;}
                    parts.set(index,spelling?text.toUpperCase(Locale.ROOT):text);reviewParts(parts);
                });
                Ui.other(editor,"Back to signs",()->reviewParts(parts));
            });
        }
        if(!parts.contains("[…]")){
            String original=join(String.join(spelling?"":" ",parts));
            String suggestion=spelling?null:Wording.suggest(parts);
            if(suggestion!=null){
                String english=join(suggestion);
                Ui.tag(p,"OPTIONAL ENGLISH WORDING");
                Ui.text(Ui.card(p,Ui.MINT),english,21,Ui.INK,true,6);
                Ui.primary(p,"Review suggested English",()->review(english,true));
            }
            if(original.length()<=200)Ui.other(p,spelling?"Review spelling":"Review words in signed order",()->review(original,true));
            else Ui.body(p,"Shorten this draft to 200 characters before sending.");
        }
        if(spelling)Ui.other(p,"Edit entire spelling",()->edit(join(String.join("",parts).replace("[…]",""))));
        Ui.other(p,"Type the whole message",()->edit(prefix));
        Ui.other(p,"Try again",this::preview);
        Ui.other(p,"Discard and close",this::finish);
    }

    private void complete(boolean timed){
        if(mode!=Mode.SINGLE){completeTurn(timed);return;}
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
        if(!prefix.isEmpty())Ui.body(p,"Check the order and spelling before sharing.");
        if(mode!=Mode.SINGLE && predicted)Ui.body(p,"Experimental result. Check missing words, names and negation.");
        Ui.body(p,"Check every word. Google may process or save English you send. Set English as the source in Google Translate.");
        if(value.length()<=200){
            Ui.primary(p,session==0?"Share English with Google Translate":"Approve and return to keyboard",()->send(value));
            if(!personal && value.length()<99)Ui.other(p,"Keep wording and add more",()->{prefix=value;consent();});
            if(personal && granted && value.length()<99)Ui.other(p,"Keep wording and add more",()->{prefix=value;preview();});
        }
        else Ui.body(p,"Shorten the draft to 200 characters to send it.");
        Ui.other(p,"Edit wording",()->edit(value));
        if(granted)Ui.other(p,"Retry last turn",this::preview);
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
        generation++;armed=false;frames.clear();sparseFrames.clear();segments=null;words=null;partial=null;ui.removeCallbacksAndMessages(null);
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
