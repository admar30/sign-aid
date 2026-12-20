package au.signaid.pilot;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;

/** The phone implementation of the temporal classifier exported by tools/train.py. */
final class Catalogue {
    static final int VERSION=0x53414e01;
    static final int DUAL_VERSION=0x53414e02;
    private final Catalogue second;
    private final float[] leads;
    final String[] labels;
    final float cutoff, gap;
    private final float[] centre, scale, head;
    private final Layer[] blocks;
    private final int hidden, embed;

    static final class Result {
        final int[] rank;
        final float score, margin;
        final boolean accepted;
        Result(int[] rank,float score,float margin,boolean accepted){
            this.rank=rank;
            this.score=score;
            this.margin=margin;
            this.accepted=accepted;
        }
    }

    private static float[] read(DataInputStream in,int n)throws IOException {
        byte[] bytes=new byte[4*n];
        in.readFully(bytes);
        float[] w=new float[n];
        ByteBuffer.wrap(bytes).asFloatBuffer().get(w);
        for(float v:w)if(!Float.isFinite(v) || Math.abs(v)>10000)throw new IOException("Invalid weights");
        return w;
    }

    Catalogue(InputStream source)throws IOException {
        this(new DataInputStream(new BufferedInputStream(source)),false);
    }
    private Catalogue(DataInputStream in,boolean nested)throws IOException {
        int version=in.readInt();
        if(version!=VERSION && (version!=DUAL_VERSION || nested))throw new IOException("Unknown network format");
        int count=in.readInt();
        hidden=in.readInt();
        embed=in.readInt();
        cutoff=in.readFloat();
        gap=in.readFloat();
        if(count<5 || count>4000 || hidden<32 || hidden>256 || embed<32 || embed>512 ||
              !(cutoff>0 && cutoff<1 && gap>0 && gap<1))throw new IOException("Invalid model header");
        labels=new String[count];
        HashSet<String> seen=new HashSet<>();
        for(int i=0;i<count;i++){
            String s=in.readUTF();
            if(s.trim().isEmpty() || s.length()>80 || !seen.add(s))throw new IOException("Invalid vocabulary");
            labels[i]=s;
        }
        centre=read(in,Pose.D);
        scale=read(in,Pose.D);
        blocks=new Layer[]{new Layer(in,Pose.D,hidden,1),new Layer(in,hidden,hidden,3),
                            new Layer(in,hidden,hidden,3),new Layer(in,hidden*4,embed,1)};
        head=read(in,count*embed);
        second=version==DUAL_VERSION?new Catalogue(in,true):null;
        if(second!=null && !Arrays.equals(labels,second.labels))throw new IOException("Network label mismatch");
        leads=second==null?null:read(in,count);
        if(leads!=null)for(float lead:leads)
            if(lead<.055f || lead>.3f)throw new IOException("Invalid class threshold");
        if(!nested && in.read()!=-1)throw new IOException("Unexpected data at end of model");
    }

    boolean dual(){return second!=null;}

    float[] sequence(List<float[]> frames){return Pose.sequence(frames,dual());}

    private static final class Layer {
        final float[] weights,bias;
        final int cols,rows,window;
        Layer(DataInputStream in,int width,int height,int window)throws IOException {
            this.window=window;
            cols=width*window;rows=height;
            weights=read(in,cols*rows);
            bias=read(in,rows);
        }
        float[] run(float[] x,int times,boolean relu){
            if(window==3){
                float[] padded=new float[x.length+2*(cols/3)];
                System.arraycopy(x,0,padded,cols/3,x.length);
                x=padded;
            }
            float[] y=new float[times*rows];
            for(int t=0;t<times;t++){
                int start=t*(cols/window);
                for(int j=0;j<rows;j++){
                    float a=bias[j];
                    int w=j*cols;
                    for(int k=0;k<cols;k++)a+=weights[w+k]*x[start+k];
                    y[t*rows+j]=relu?Math.max(0,a):a;
                }
            }
            return y;
        }
    }

    private float[] embedding(float[] seq){
        float[] x=new float[seq.length];
        for(int i=0;i<x.length;i++)x[i]=(seq[i]-centre[i%Pose.D])*scale[i%Pose.D];
        for(int i=0;i<3;i++)x=blocks[i].run(x,Pose.T,true);
        float[] pooled=new float[hidden*4];
        for(int t=0;t<Pose.T;t++)for(int d=0;d<hidden;d++){
            float a=x[t*hidden+d];
            pooled[d]+=a/Pose.T;
            pooled[hidden+d]=Math.max(pooled[hidden+d],a);
            pooled[(t<Pose.T/2?2:3)*hidden+d]+=a/(Pose.T/2);
        }
        float[] value=blocks[3].run(pooled,1,false);
        float norm=0;
        for(float v:value)norm+=v*v;
        norm=Math.max(1e-12f,(float)Math.sqrt(norm));
        for(int i=0;i<embed;i++)value[i]/=norm;
        return value;
    }

    float[] scores(float[] seq){
        if(seq==null || seq.length!=Pose.SIZE)return null;
        float energy=0;
        for(float v:seq)energy+=Math.abs(v);
        if(!(energy>0 && Float.isFinite(energy)))return null;
        float[] result=single(seq);
        if(second!=null){
            float[] alt=second.single(Pose.articulation(seq));
            for(int i=0;i<result.length;i++)result[i]=(result[i]+alt[i])*.5f;
        }
        return result;
    }

    private float[] single(float[] seq){
        float[] a=embedding(seq),b=embedding(Pose.mirror(seq));
        for(int i=0;i<embed;i++)a[i]=(a[i]+b[i])*.5f;
        float[] logits=new float[labels.length];
        for(int row=0;row<labels.length;row++){
            float dot=0;
            int start=row*embed;
            for(int i=0;i<embed;i++)dot+=a[i]*head[start+i];
            logits[row]=dot;
        }
        return logits;
    }

    Result rank(float[] scores){
        int[] ids={-1,-1,-1};
        float[] best={-2,-2,-2};
        if(scores!=null)for(int i=0;i<scores.length;i++){
            for(int j=0;j<3;j++)if(scores[i]>best[j]){
                for(int k=2;k>j;k--){best[k]=best[k-1];ids[k]=ids[k-1];}
                best[j]=scores[i];ids[j]=i;break;
            }
        }
        float margin=best[0]-best[1];
        float required=leads==null || ids[0]<0 ? gap : leads[ids[0]];
        return new Result(ids,best[0],margin,ids[0]>=0 && best[0]>=cutoff && margin>=required);
    }
}
