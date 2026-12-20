package au.signaid.pilot;

import java.util.*;

/** Paced signing. A sustained return to rest separates signs, including repeated ones. */
final class Segments {
    static final int LIMIT=10;
    private static final long REST=360;
    private List<float[]> active=new ArrayList<>();
    private long last=-1;
    private int count;

    List<float[]> add(float[] f,long at){
        boolean high=false;
        if(f!=null)for(int b=0;b<Pose.D;b+=Pose.SIDE)
            high|=f[b+56]>0 && Pose.raised(f,b);
        List<float[]> ended=null;
        if(last>=0 && at-last>=REST)ended=finish();
        if(high){
            if(count==LIMIT)throw new IllegalStateException("Too many signs");
            active.add(f);
            last=at;
        }
        return ended;
    }

    boolean active(){return last>=0;}
    List<float[]> finish(){
        if(!active())return null;
        List<float[]> part=active;
        active=new ArrayList<>();
        last=-1;
        count++;
        return part;
    }

    static String recognise(Catalogue model,List<float[]> part,boolean letters){
        if(part.size()<5)return null;
        Catalogue.Result result=model.rank(model.scores(model.sequence(part)));
        if(result.rank[0]<0)return null;
        String label=model.labels[result.rank[0]];
        if(letters)return label.matches("[A-Z]") && result.score>=.60f && result.margin>=.08f?label:null;
        return result.accepted?label:null;
    }

    static Engine extraLetters(Engine personal){
        Engine subset=new Engine();
        for(Map.Entry<String,List<float[]>> entry:personal.words.entrySet()){
            String key=entry.getKey().toUpperCase(Locale.ROOT);
            if((key.equals("O") || key.equals("Q")) && entry.getValue().size()==3){
                if(subset.words.containsKey(key))return null;
                subset.words.put(key,entry.getValue());
            }
        }
        return subset.words.size()==2?subset:null;
    }

    static String supplement(Engine extra,List<float[]> frames){
        if(extra==null || frames.size()<5 || frames.contains(null))return null;
        Engine.Guess guess=extra.predict(Engine.sequence(frames));
        if(!guess.accepted() || guess.distance>.08f)return null;
        return "O".equals(guess.word) || "Q".equals(guess.word)?guess.word:null;
    }
}
