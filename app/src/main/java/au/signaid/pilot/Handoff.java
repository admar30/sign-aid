package au.signaid.pilot;

import android.app.Activity;
import android.content.*;
import android.os.*;

/** Shared final approval boundary for guided and live capture. */
final class Handoff {
    static boolean send(Activity host,long session,String value){
        if(host.isFinishing() || value==null || value.trim().isEmpty() || value.length()>200)return false;
        if(session!=0){
            boolean ok=Pass.shared.approve(session,value,SystemClock.elapsedRealtime());
            if(ok)new Handler(Looper.getMainLooper()).postDelayed(()->Pass.shared.cancel(session),60000);
            else Ui.note(host,"This field expired. Start again from Translate.");
            host.finish();
            return ok;
        }
        Intent intent=new Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(Pass.HOST)
            .putExtra(Intent.EXTRA_TEXT,value);
        try{host.startActivity(intent);host.finish();return true;}
        catch(ActivityNotFoundException|SecurityException ex){
            Ui.note(host,"This version of Translate cannot receive shared text. Try the Sign Aid keyboard.");
            return false;
        }
    }
}
