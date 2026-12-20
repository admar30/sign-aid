package au.signaid.pilot;

import java.io.*;
import java.util.*;

/** Check Java inference against reserved clips and reference probabilities from train_live.py. */
public class CheckLive {
    public static void main(String[] args)throws Exception{
        try(InputStream raw=new FileInputStream(args[0]);
            DataInputStream data=new DataInputStream(new BufferedInputStream(new FileInputStream(args[1])))){
            Connected model=new Connected(raw,false);
            String[] labels={"","sign","spell"};
            if(!Arrays.equals(labels,model.labels))throw new AssertionError("Unexpected routes");
            float max=0;
            for(int n=0;n<512;n++){
                List<float[]> frames=new ArrayList<>();
                for(int t=0;t<Connected.T;t++){
                    float[] f=new float[Connected.D];
                    for(int i=0;i<f.length;i++)f[i]=data.readFloat();
                    frames.add(f);
                }
                Connected.Result result=model.predict(frames,false);
                int win=-1;
                float peak=-1;
                for(int i=0;i<labels.length;i++){
                    float p=data.readFloat();
                    if(p>peak){win=i;peak=p;}
                }
                max=Math.max(max,Math.abs(peak-result.score));
                if(!labels[win].equals(result.text) || !Float.isFinite(max) || max>.0001f ||
                        (result.score>=model.cutoff)!=(peak>=model.cutoff))throw new AssertionError("Mismatch at "+n+" got "+result.text+" "+result.score+" expected "+labels[win]+" "+peak);
            }
            if(data.read()!=-1)throw new IOException("Unexpected samples");
            System.out.println("512 routes and cutoffs agree. Max probability difference "+max);
        }
    }
}
