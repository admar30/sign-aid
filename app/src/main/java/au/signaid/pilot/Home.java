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
        Ui.title(page,"Try one sign at a time");
        Ui.body(page,"Test 20 isolated Auslan signs. You decide what the English should say. Suggestions can be wrong or missing.");
        LinearLayout first=Ui.card(page,Ui.MINT);
        Ui.tag(first,"01    CAMERA REVIEW");
        Ui.text(first,"Try a sign",24,Ui.INK,true,8);
        Ui.body(first,"No keyboard setup needed. Try a listed sign, then one outside the list. Record the first suggestion on your invitation page.");
        Ui.primary(first,"Start a review",()->launch(false,false));
        try{
            List<String> words=new ArrayList<>(Library.read(this,false).words.keySet());
            Collections.sort(words);
            Ui.body(first,String.join("   ·   ",words));
        }catch(IOException ex){Ui.body(first,"Pilot model unavailable. Reinstall from your invitation.");}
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
        Ui.body(local,"Teach your own shortcuts with three examples each. Use at least two different labels. These stay separate from pilot results.");
        try{
            Engine e=Library.read(this,true);
            Ui.body(local,e.words.size()+" of 20 saved"+(e.words.isEmpty()?"":"  ·  "+String.join("  ·  ",e.words.keySet())));
            if(e.words.size()>=2)Ui.primary(local,"Try my own signs",()->launch(false,true));
            Ui.other(local,"Teach or replace a shortcut",()->launch(true,true));
        }catch(IOException ex){Ui.body(local,"Could not read the saved shortcuts. Clear them to start again.");}
        Ui.other(local,"Delete my shortcuts",()->new AlertDialog.Builder(this).setTitle("Delete all personal examples?")
            .setMessage("This removes saved motion data and labels on this phone. It cannot be undone.")
            .setPositiveButton("Delete all",(d,w)->{Library.clear(this);recreate();}).setNegativeButton("Keep",null).show());
        Ui.body(page,"Independent research pilot  ·  "+BuildConfig.VERSION_NAME+"\nFor low-risk testing only. Keep using a qualified interpreter when needed.");
        Ui.other(page,"Data and credits",()->new AlertDialog.Builder(this).setTitle("How this works")
            .setMessage("Video is processed in memory on this phone. No microphone, analytics or automatic uploads. Only teaching saves local motion examples and labels. Review feedback is separate.\n\nThe experimental model adapts 200 MM-WLAuslan motion samples by Shen et al. (2024), using reduced landmarks and temporal resampling. Model under CC BY-NC-SA 4.0.\nhttps://uq-cvlab.github.io/MM-WLAuslan-Dataset/\nhttps://creativecommons.org/licenses/by-nc-sa/4.0/\n\nCameraX and MediaPipe by Google and contributors. Independent of Google.")
            .setPositiveButton("Close",null).show());
    }
    private void launch(boolean teach,boolean personal) {
        startActivity(new Intent(this,Capture.class).putExtra("teach",teach).putExtra("personal",personal));
    }
    private void open(Intent i){
        if(i!=null)try{startActivity(i);return;}catch(ActivityNotFoundException ignored){}
        Ui.note(this,"Could not open this app. Check that Google Translate is installed.");
    }
}
