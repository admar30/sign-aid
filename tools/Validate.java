package au.signaid.pilot;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Evaluate a single or paired catalogue alongside the original 20-label baseline. */
public final class Validate {
    private static class Clip {
        int id,oldClass;
        String word;
        float[] seq,legacy;
        Catalogue.Result result;
        Engine.Guess original;
        float[] best=new float[3];
    }
    static final class Totals {
        int total,correct,wrong,miss,first,top3;
        void add(boolean hit,boolean near,boolean shown){
            total++;
            if(hit)first++;
            if(near)top3++;
            if(!shown)miss++;else if(hit)correct++;else wrong++;
        }
        public String toString(){
            return "n="+total+" rank1="+first+" top3="+top3+" correct="+correct+" wrong="+wrong+" declined="+miss;
        }
    }
    public static void main(String[] args)throws Exception{
        int stride=args.length==5?Integer.parseInt(args[4]):1;
        if(stride<1 || stride>8)throw new IllegalArgumentException("Unexpected frame stride");
        Catalogue model;
        Engine baseline;
        try(InputStream in=new FileInputStream(args[0])){model=new Catalogue(in);}
        try(InputStream in=new FileInputStream(args[2])){baseline=Engine.load(in);}
        List<Clip> clips=new ArrayList<>();
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(args[1])))){
            while(in.available()>0){
                Clip c=new Clip();
                c.id=in.readInt();
                int n=in.readInt();
                c.word=in.readUTF();
                c.oldClass=Arrays.asList(Fit.LABELS).indexOf(c.word);
                List<float[]> frames=new ArrayList<>(), old=new ArrayList<>();
                float[] xy=new float[Pose.POINTS];
                for(int frame=0;frame<n;frame++){
                    for(int j=0;j<xy.length;j++)xy[j]=in.readFloat();
                    if(frame%stride!=0)continue;
                    float[] f=Pose.frame(xy);
                    if(f!=null)frames.add(f);
                    if(c.oldClass>=0){
                        float[] s=Pose.sparse(xy);
                        if(s!=null)old.add(s);
                    }
                }
                c.seq=model.sequence(frames);
                c.legacy=Engine.sequence(old);
                clips.add(c);
            }
        }
        ForkJoinPool pool=new ForkJoinPool(6);
        pool.submit(()->clips.parallelStream().forEach(c->{
            float[] scores=model.scores(c.seq);
            c.result=model.rank(scores);
            for(int j=0;j<3;j++)c.best[j]=scores==null?-2:scores[c.result.rank[j]];
            if(c.oldClass>=0)c.original=baseline.predict(c.legacy);
        })).get();
        pool.shutdown();
        Totals old=new Totals(),subset=new Totals(),all=new Totals();
        int empty=0;
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(args[3])))){
            for(Clip c:clips){
                if(c.seq==null)empty++;
                boolean hit=false,near=false;
                out.writeInt(c.id);
                for(int j=0;j<3;j++){
                    int k=c.result.rank[j];
                    out.writeInt(k);
                    if(k>=0 && model.labels[k].equalsIgnoreCase(c.word)){
                        if(j==0)hit=true;
                        near=true;
                    }
                }
                for(float value:c.best)out.writeFloat(value);
                all.add(hit,near,c.result.accepted);
                if(c.oldClass>=0){
                    subset.add(hit,near,c.result.accepted);
                    boolean ok=Fit.ENGLISH[c.oldClass].equals(c.original.word);
                    old.add(ok,ok,c.original.accepted());
                }
            }
        }
        if(all.total!=6430 || old.total!=40)throw new IOException("Incomplete comparison");
        System.out.println("Old system, original 20 (top3 unavailable) "+old);
        System.out.println("New system, original 20 "+subset);
        System.out.println("New system, full set "+all+" tracking rejects="+empty);
    }
}
