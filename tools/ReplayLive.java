package au.signaid.pilot;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Score presegmented turns with frozen routing and the actual app models. */
public class ReplayLive {
    static final class Turn {
        final int group;
        final String expected;
        final List<float[]> poses=new ArrayList<>(),frames=new ArrayList<>();
        Turn(DataInputStream in)throws IOException{
            group=in.readInt();
            expected=in.readUTF();
            for(int t=0;t<48;t++){
                float[] x=new float[106];
                for(int j=0;j<x.length;j++)x[j]=in.readFloat();
                frames.add(x);
            }
            int n=in.readInt();
            float[] xy=new float[98];
            for(int i=0;i<n;i++){
                for(int j=0;j<xy.length;j++)xy[j]=in.readFloat();
                float[] pose=Pose.frame(xy);
                if(pose!=null)poses.add(pose);
            }
        }
    }
    static Connected model(String name)throws IOException{
        try(InputStream f=new FileInputStream("app/src/main/assets/"+name+".bin")){
            return new Connected(f,false);
        }
    }
    public static void main(String[] args)throws Exception{
        Catalogue signs;
        try(InputStream f=new FileInputStream("app/src/main/assets/catalogue.san")){
            signs=new Catalogue(f);
        }
        Connected route=model("live");
        LiveReader reader=new LiveReader(route,signs,model("phrases"),model("lexicon"));
        ForkJoinPool pool=new ForkJoinPool(6);
        int[][] stats=new int[3][6];
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(".local/turns/complete.raw")))){
            while(in.available()>0){
                List<Turn> batch=new ArrayList<>();
                while(in.available()>0 && batch.size()<192)batch.add(new Turn(in));
                pool.submit(()->batch.parallelStream().forEach(t->{
                    Connected.Result mode=route.predict(t.frames,false);
                    boolean unknown=t.poses.isEmpty() && mode.score>=route.cutoff && "sign".equals(mode.text);
                    String prediction=unknown?null:reader.resolve(mode,t.poses,t.frames);
                    int[] row=stats[t.group];
                    synchronized(row){
                        row[0]++;
                        if(!t.expected.isEmpty())row[1]++;
                        if(unknown)row[5]++;
                        else if(prediction==null)row[4]++;
                        else if(t.group==1?prediction.equalsIgnoreCase(t.expected):prediction.equals(t.expected))row[2]++;
                        else row[3]++;
                    }
                })).get();
            }
        }finally{pool.shutdown();}
        System.out.println("Total / listed / correct / incorrect / declined / missing isolated poses");
        for(int i=0;i<3;i++)System.out.println(new String[]{"Connected","Individual","Spelling"}[i]+" "+Arrays.toString(stats[i]));
    }
}
