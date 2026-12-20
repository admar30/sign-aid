package au.signaid.pilot;

import android.app.*;
import android.os.*;
import android.content.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.IOException;
import java.util.*;

public final class Home extends Activity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }
    @Override protected void onResume() {
        super.onResume();
        LinearLayout page=Ui.page(this);
        ImageView logo=new ImageView(this);
        logo.setImageResource(R.drawable.mark);
        logo.setAdjustViewBounds(true);
        logo.setMaxHeight(Ui.dp(this,54));
        logo.setScaleType(ImageView.ScaleType.FIT_START);
        Ui.add(page,logo,0).getLayoutParams().height=Ui.dp(this,54);
        Ui.tag(page,"SIGN AID    /    PRIVATE PILOT");
        Ui.title(page,"Sign a message");
        Ui.body(page,"Check the English before sharing. Sign Aid can miss signs or suggest the wrong words.");
        LinearLayout first=Ui.card(page,Ui.MINT);
        Ui.tag(first,"01    LIVE CAMERA");
        Ui.text(first,"Auslan to English",24,Ui.INK,true,8);
        Ui.body(first,"Sign one short turn at a time. Move your hands out of view to finish each turn. Check the draft before sharing.");
        Ui.primary(first,"Sign-to-text",()->startActivity(new Intent(this,Live.class)));
        first=Ui.card(page,Ui.WHITE);
        Ui.tag(first,"GUIDED REVIEW");
        Ui.text(first,"One sign or a short turn",24,Ui.INK,true,8);
        Ui.body(first,"Choose from 3,215 individual signs or try experimental phrases, paced sentences and fingerspelling. For the vocabulary study use one sign.");
        Ui.primary(first,"Start a review",()->launch(false,false));
        Ui.other(first,"Search all 3,215 labels",this::browse);
        LinearLayout google=Ui.card(page,Ui.WHITE);
        Ui.tag(google,"02    GOOGLE TRANSLATE");
        Ui.text(google,"Send only what you approve",21,Ui.INK,true,8);
        Ui.body(google,"After a review, you can share English with Translate. Or enable the optional Sign Aid keyboard to insert reviewed text from inside Translate.");
        Ui.body(google,"Android gives keyboards access to editable text. Sign Aid checks that a Translate field is empty. It has no internet permission. Google may process and save text you send.");
        Ui.other(google,"Enable keyboard in Android",()->open(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        Ui.body(google,"In Translate, set the source to English. Tap the empty source field and choose Sign Aid with Android’s keyboard switcher. To type normally, use Switch keyboard.");
        Ui.primary(google,"Open Google Translate",()->open(getPackageManager().getLaunchIntentForPackage(Pass.HOST)));
        Ui.other(google,"Switch keyboard",()->Ui.switcher(this));

        LinearLayout local=Ui.card(page,Ui.WHITE);
        Ui.tag(local,"03    OPTIONAL PRACTICE");
        Ui.text(local,"My own signs",21,Ui.INK,true,8);
        Ui.body(local,"Teach your own shortcuts with three examples each. Use at least two different labels. Teach O and Q to enable optional personal letters in Letter by letter. Keep personal results out of pilot scores.");
        try{
            Engine e=Library.personal(this);
            Ui.body(local,e.words.size()+" of 20 saved"+(e.words.isEmpty()?"":"  ·  "+String.join("  ·  ",e.words.keySet())));
            if(e.words.size()>=2)Ui.primary(local,"Try my own signs",()->launch(false,true));
            Ui.other(local,"Teach or replace a shortcut",()->launch(true,true));
        }catch(IOException ex){Ui.body(local,"Could not read the saved shortcuts. Clear them to start again.");}
        Ui.other(local,"Delete my shortcuts",()->new AlertDialog.Builder(this).setTitle("Delete all personal examples?")
            .setMessage("This removes saved motion data and labels on this phone. It cannot be undone.")
            .setPositiveButton("Delete all",(d,w)->{Library.clear(this);recreate();}).setNegativeButton("Keep",null).show());
        Ui.body(page,"Independent research pilot  ·  "+BuildConfig.VERSION_NAME+"\nFor low-risk testing only. Keep using a qualified interpreter when needed.");
        Ui.other(page,"Data and credits",()->new AlertDialog.Builder(this).setTitle("How this works")
            .setMessage("Video is processed in memory on this phone. No microphone, analytics or automatic uploads. Only teaching saves local motion examples and labels. Review feedback is separate.\n\nIndividual signs use MM-WLAuslan by Shen et al. (2024). Model under CC BY-NC-SA 4.0.\nhttps://uq-cvlab.github.io/MM-WLAuslan-Dataset/\nhttps://creativecommons.org/licenses/by-nc-sa/4.0/\n\nPhrase and spelling models use adapted Auslan-Daily Communication poses and labels by Shen et al. (2023).\nhttps://uq-cvlab.github.io/Auslan-Daily-Dataset/\nhttps://creativecommons.org/licenses/by/4.0/\n\nLive mode and additional phrase and spelling models use adapted BANZ-FS training clips by Shen et al. (2026), MM-WLAuslan and Auslan-Daily. Private research under CC BY-NC-SA 4.0.\nhttps://xins0909.github.io/BANZ-FS/\n\nCameraX and MediaPipe by Google and contributors. Independent of Google.")
            .setPositiveButton("Close",null).show());
    }
    private void browse(){
        LinearLayout p=Ui.stack(this);
        Ui.pad(p,18,10);
        Ui.body(p,"English labels may have several meanings. Search by any part of a label. Selecting a label only opens the camera.");
        EditText input=Ui.add(p,new EditText(this),10);
        input.setHint("Search for a sign");
        input.setSingleLine(true);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        TextView status=Ui.text(p,"Loading…",14,Ui.GRAY,false,6);
        ListView list=Ui.add(p,new ListView(this),6);
        list.getLayoutParams().height=getResources().getDisplayMetrics().heightPixels/3;
        AlertDialog alert=new AlertDialog.Builder(this).setTitle("Find a sign").setView(p)
                .setNegativeButton("Close",null).show();
        ArrayAdapter<String> results=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1);
        list.setAdapter(results);
        list.setOnItemClickListener((parent,view,pos,id)->{alert.dismiss();launch(false,false);});
        // Search is a reference only. No intended sign is passed to the classifier.
        new Thread(()->{
            try{
                String[] words=Library.catalogue(getApplicationContext()).labels.clone();
                Arrays.sort(words,String.CASE_INSENSITIVE_ORDER);
                runOnUiThread(()->{
                    if(!alert.isShowing())return;
                    Runnable update=()->{
                        String query=input.getText().toString().trim().toLowerCase(Locale.ROOT);
                        results.setNotifyOnChange(false);
                        results.clear();
                        for(String word:words)if(word.toLowerCase(Locale.ROOT).contains(query))results.add(word);
                        results.notifyDataSetChanged();
                        status.setText(getResources().getQuantityString(R.plurals.matches,results.getCount(),results.getCount()));
                        list.setSelection(0);
                    };
                    input.addTextChangedListener(new android.text.TextWatcher(){
                        public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                        public void onTextChanged(CharSequence s,int start,int before,int count){}
                        public void afterTextChanged(android.text.Editable e){update.run();}
                    });
                    update.run();
                });
            }catch(IOException ex){
                runOnUiThread(()->{alert.dismiss();Ui.note(this,"The pilot vocabulary could not be verified.");});
            }
        },"catalogue-reader").start();
    }
    private void launch(boolean teach,boolean personal) {
        startActivity(new Intent(this,Capture.class).putExtra("teach",teach).putExtra("personal",personal));
    }
    private void open(Intent i){
        if(i!=null)try{startActivity(i);return;}catch(ActivityNotFoundException ignored){}
        Ui.note(this,"Could not open this app. Check that Google Translate is installed.");
    }
}
