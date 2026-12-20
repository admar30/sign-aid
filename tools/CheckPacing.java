package au.signaid.pilot;

import java.io.*;
import java.util.*;

/** Feed archived single signs with synthetic hands-down gaps through the paced path.
 * This tests segmentation and classification, not natural continuous communication. */
public final class CheckPacing {
    public static void main(String[] args)throws Exception{
        Catalogue model;
        try(InputStream in=new FileInputStream("app/src/main/assets/catalogue.san")){
            model=new Catalogue(in);
        }
        for(String split:Arrays.asList("valid","studio","itw")){
            int total=0,correct=0,err=0,letter=0,hit=0,bad=0,other=0,extra=0;
            long now=0;
            try(DataInputStream in=new DataInputStream(new BufferedInputStream(
                    new FileInputStream(".local/new/"+split+".raw")))){
                Segments segments=new Segments();
                while(in.available()>0){
                    in.readInt();
                    int n=in.readInt();
                    String label=in.readUTF();
                    List<List<float[]>> parts=new ArrayList<>();
                    for(int i=0;i<n;i++){
                        float[] xy=new float[Pose.POINTS];
                        for(int j=0;j<xy.length;j++)xy[j]=in.readFloat();
                        List<float[]> part=segments.add(Pose.frame(xy),now+=40);
                        if(part!=null)parts.add(part);
                    }
                    List<float[]> end=segments.add(null,now+=500);
                    if(end!=null)parts.add(end);
                    if(++total%3==0)segments=new Segments();
                    boolean alpha=label.matches("[A-Z]");
                    if(alpha)letter++;
                    if(parts.size()!=1){
                        if(parts.size()>1)extra++;
                        continue;
                    }
                    String word=Segments.recognise(model,parts.get(0),false);
                    if(label.equalsIgnoreCase(word))correct++;
                    else if(word!=null)err++;
                    String ch=Segments.recognise(model,parts.get(0),true);
                    if(label.equals(ch))hit++;
                    else if(ch!=null){if(alpha)bad++;else other++;}
                }
            }
            System.out.printf("%s words=%d right=%d errors=%d multiple=%d letters=%d right=%d wrong=%d nonletterAccepted=%d%n",
                    split,total,correct,err,extra,letter,hit,bad,other);
        }
    }
}
