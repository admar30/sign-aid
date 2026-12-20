package au.signaid.pilot;

import java.io.*;
import java.util.*;

/** Replay the locked model exports through Android's inference implementation. */
public final class ValidateConnected {
    public static void main(String[] args)throws Exception{
        try(DataInputStream probe=new DataInputStream(new BufferedInputStream(
                new FileInputStream(".local/face-probe.raw")))){
            for(int row=0;row<96;row++){
                float[] xy=new float[98],face=new float[20];
                for(int j=0;j<xy.length;j++)xy[j]=probe.readFloat();
                for(int j=0;j<face.length;j++)face[j]=probe.readFloat();
                float[] features=Connected.frame(xy,face);
                for(int j=0;j<features.length;j++)if(Math.abs(features[j]-probe.readFloat())>.00001f)
                    throw new IOException("Feature mismatch at "+row+" column "+j);
            }
            System.out.println("96 synthetic landmark comparisons passed");
        }
        File dir=new File(args.length==0?".local":args[0]);
        String[] splits=args.length<2?new String[]{"dev","test"}:Arrays.copyOfRange(args,1,args.length);
        for(String name:new String[]{"phrases","lexicon","spell"}){
            Connected model;
            try(InputStream in=new FileInputStream(new File(dir,name+".bin"))){
                model=new Connected(in,name.equals("spell"));
            }
            for(String split:splits){
                int n=0,hit=0,bad=0,falsePositive=0,supported=0;
                float max=0;
                try(DataInputStream in=new DataInputStream(new BufferedInputStream(
                        new FileInputStream(new File(dir,name+"-"+split+".raw"))))){
                    while(in.available()>0){
                        float[] x=new float[Connected.T*Connected.D];
                        for(int i=0;i<x.length;i++)x[i]=in.readFloat();
                        String target=line(in),expected=line(in);
                        float score=in.readFloat();
                        Connected.Result result=model.infer(x);
                        n++;
                        if(!target.isEmpty())supported++;
                        if(result.accepted){
                            if(result.text.equals(target))hit++;
                            else bad++;
                            if(target.isEmpty())falsePositive++;
                        }
                        max=Math.max(max,Math.abs(score-result.score));
                        if(!result.text.equals(expected) || result.accepted!=(!expected.isEmpty() && score>=model.threshold(expected)))
                            throw new IOException("Output disagreement on "+name+" "+split+" row "+n);
                    }
                }
                if(max>.001f || n==0)throw new IOException("Invalid score comparison");
                System.out.printf(Locale.ROOT,"%s %s total=%d supported=%d correct=%d wrong=%d false=%d declined=%d maxDelta=%.8f%n",
                        name,split,n,supported,hit,bad,falsePositive,n-hit-bad,max);
            }
        }
    }
    private static String line(DataInputStream in)throws IOException{
        StringBuilder value=new StringBuilder();
        for(int c;(c=in.readUnsignedByte())!=10;)value.append((char)c);
        return value.toString();
    }
}
