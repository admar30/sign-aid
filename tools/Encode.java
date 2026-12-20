package au.signaid.pilot;

import java.io.*;
import java.nio.*;
import java.util.*;

/** Stream 49-point sequences from prepare.py through the phone's own Java preprocessor. */
public class Encode {
    public static void main(String[] args) throws Exception {
        DataInputStream in=new DataInputStream(new BufferedInputStream(System.in,1<<20));
        BufferedOutputStream out=new BufferedOutputStream(new FileOutputStream(args[0]),1<<20);
        byte[] input=new byte[1000*Pose.POINTS*4];
        ByteBuffer record=ByteBuffer.allocate(4+4*Pose.SIZE).order(ByteOrder.LITTLE_ENDIAN);
        int rejected=0,seen=0;
        while(true){
            int id=in.readInt();
            if(id<0)break;
            int frames=in.readInt();
            if(frames<5 || frames>1000)throw new IOException("Invalid frame count");
            in.readFully(input,0,frames*Pose.POINTS*4);
            FloatBuffer xy=ByteBuffer.wrap(input).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
            List<float[]> seq=new ArrayList<>();
            float[] raw=new float[Pose.POINTS];
            for(int i=0;i<frames;i++){
                xy.get(raw);
                float[] f=Pose.frame(raw);
                if(f!=null)seq.add(f);
            }
            float[] sample=Pose.sequence(seq);
            if(sample==null){sample=new float[Pose.SIZE];rejected++;}
            record.clear();record.putInt(id);record.asFloatBuffer().put(sample);
            out.write(record.array());
            if(++seen%600==0){out.flush();System.out.println(seen+" processed, "+rejected+" tracking rejections");}
        }
        out.close();
        System.out.println(seen+" final records, "+rejected+" rejected");
    }
}
