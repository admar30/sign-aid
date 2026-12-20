package au.signaid.pilot;

import java.nio.file.*;
import java.util.*;
import java.io.*;

/** Pack a noncommercial nearest-neighbour model and check it on excluded clips. */
public final class Fit {
    static final String[] LABELS = {"WHALE","TURN ON (START)","DOORBELL (FLASHING LIGHT)","FORGET",
        "TRAFFIC LIGHTS","STATION (RAILWAY)","ORANGE","ORANGE JUICE","BEAUTIFUL","DINING ROOM",
        "TEN","TAP AND PAY","FLOUR","FOUNTAIN","TEACHING","BINOCULARS","AUSLAN",
        "FINGERSPELLING","REPAIR","INTERPRETATION"};
    static final String[] ENGLISH = {"Whale","Turn on","Doorbell","Forget","Traffic lights","Railway station",
        "Orange","Orange juice","Beautiful","Dining room","Ten","Tap and pay","Flour","Fountain",
        "Teaching","Binoculars","Auslan","Fingerspelling","Repair","Interpretation"};
    public static void main(String[] args)throws Exception{
        Engine engine=new Engine();
        Map<String,Integer> seen=new HashMap<>();
        List<float[]> held=new ArrayList<>(), unknown=new ArrayList<>();
        List<String> truth=new ArrayList<>();
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(args[0]))))){
            while(in.available()>0){
                in.readInt();
                int n=in.readInt();
                String gloss=in.readUTF();
                int k=Arrays.asList(LABELS).indexOf(gloss);
                List<float[]> frames=new ArrayList<>();
                for(int i=0;i<n;i++){
                    float[] points=new float[50];
                    for(int j=0;j<50;j++)points[j]=in.readFloat();
                    float[] f=Engine.frame(points);
                    if(f!=null)frames.add(f);
                }
                float[] q=Engine.sequence(frames);
                if(k<0){unknown.add(q);continue;}
                int index=seen.merge(gloss,1,Integer::sum);
                if(index<=10){if(q!=null)engine.add(ENGLISH[k],q);}
                else {held.add(q);truth.add(ENGLISH[k]);}
            }
        }
        if(!seen.keySet().containsAll(Arrays.asList(LABELS)) || held.size()!=40 ||
            engine.words.size()!=20 || engine.words.values().stream().anyMatch(l->l.size()<3))
            throw new IOException("Incomplete input: "+seen);
        Path path=Path.of(args[1]);
        try(OutputStream os=Files.newOutputStream(path)){engine.save(os);}
        try(InputStream is=Files.newInputStream(path)){engine=Engine.load(is);}
        System.out.printf("Classes %d. Reference examples %d.%n",engine.words.size(),
            engine.words.values().stream().mapToInt(List::size).sum());
        int right=0,wrong=0,miss=0,bad=0;
        for(int i=0;i<held.size();i++){
            Engine.Guess p=engine.predict(held.get(i));
            String y=truth.get(i);
            if(!p.accepted())miss++;else if(y.equals(p.word))right++;else wrong++;
            System.out.printf(Locale.ROOT,"%-18s -> %-18s %.3f %.3f %s%n",y,p.word,p.distance,p.margin,p.accepted()?"shown":"rejected");
        }
        int fresh=0;
        for(int j=0;j<unknown.size();j++) if(engine.predict(unknown.get(j)).accepted()){
            if(j<660)bad++;else fresh++;
        }
        System.out.printf("Correct %d. Wrong %d. Rejected %d. Unrelated accepted %d/660. Fresh %d/%d.%n",right,wrong,miss,bad,fresh,unknown.size()-660);
    }
}
