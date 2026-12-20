package au.signaid.pilot;

import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.security.*;
import java.util.*;

/** Only explicit teaching sessions can update the personal vocabulary. */
final class Library {
    private static AtomicFile file(Context c) { return new AtomicFile(new File(c.getNoBackupFilesDir(),"personal-v3.bin")); }

    static Engine personal(Context c)throws IOException {
        AtomicFile f=file(c);
        if(!f.getBaseFile().exists())return new Engine();
        try(InputStream s=f.openRead()){return Engine.load(s);}
    }
    private static Catalogue shared;
    private static final Connected[] connected=new Connected[3];

    static synchronized Connected connected(Context c,boolean spelling)throws IOException{
        int id=spelling?1:0;
        return read(c,id,spelling?"lexicon.bin":"phrases.bin",
            spelling?BuildConfig.SPELL_MODEL:BuildConfig.PHRASE_MODEL);
    }
    static LiveReader reader(Context c)throws IOException{
        return new LiveReader(live(c),catalogue(c),connected(c,false),connected(c,true));
    }
    static synchronized Connected live(Context c)throws IOException{
        return read(c,2,"live.bin",BuildConfig.LIVE_MODEL);
    }
    private static Connected read(Context c,int id,String asset,String expected)throws IOException{
        if(connected[id]!=null)return connected[id];
        try(InputStream s=c.getAssets().open(asset)){
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            Connected model=new Connected(new DigestInputStream(s,md),false);
            StringBuilder hash=new StringBuilder();
            for(byte b:md.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));
            if(!expected.equals(hash.toString()))throw new IOException("Unverified "+asset);
            connected[id]=model;
            return model;
        }catch(NoSuchAlgorithmException e){throw new IOException(e);}
    }
    static synchronized Catalogue catalogue(Context c)throws IOException {
        if(shared!=null)return shared;
        try(InputStream s=c.getAssets().open("catalogue.san")){
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            Catalogue e=new Catalogue(new DigestInputStream(s,md));
            StringBuilder h=new StringBuilder();
            for(byte b:md.digest())h.append(String.format(Locale.ROOT,"%02x",b&255));
            if(e.labels.length!=3215 || !h.toString().equals(BuildConfig.SIGN_MODEL))throw new IOException("Unverified model");
            shared=e;
            return e;
        }catch(NoSuchAlgorithmException ex){throw new IOException(ex);}
    }
    static synchronized void teach(Context c,String word,List<float[]> examples)throws IOException {
        if(examples.size()!=3) throw new IOException("Three examples needed");
        Engine e=personal(c);
        if(e.words.size()>=20 && !e.words.containsKey(word))throw new IOException("Full");
        e.words.remove(word);
        for(float[] f:examples)e.add(word,f);
        AtomicFile a=file(c);
        FileOutputStream stream=a.startWrite();
        try{e.save(stream);a.finishWrite(stream);}
        catch(IOException ex){a.failWrite(stream);throw ex;}
    }
    static synchronized void clear(Context c){file(c).delete();}
}
