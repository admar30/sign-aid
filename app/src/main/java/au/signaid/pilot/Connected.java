package au.signaid.pilot;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;

/** Temporal classifiers with an optional independent check for an unconfirmed result. */
final class Connected {
    static final int D=106, T=48, H=96;
    private static final int[] RATES={1,1,2,4,8};
    final boolean spelling;
    final String[] labels;
    final float cutoff;
    private final float[] mean, scale, head, bias, cutoffs, reviewLimits;
    private final Connected second;
    private final float[][] kernels=new float[5][], offsets=new float[5][];

    static final class Result {
        final String text;
        final float score;
        final boolean accepted, possible;
        Result(String text,float score,float cutoff) {
            this(text,score,!text.isEmpty() && score>=cutoff && text.length()<=80,false);
        }
        private Result(String text,float score,boolean accepted,boolean possible){
            this.text=text;
            this.score=score;
            this.accepted=accepted;
            this.possible=possible;
        }
    }

    Connected(InputStream source,boolean spell) throws IOException {
        this(new DataInputStream(new BufferedInputStream(source)),spell,true);
    }

    private Connected(DataInputStream in,boolean spell,boolean allowPair) throws IOException {
        int format=in.readInt();
        boolean pair=format==0x534c5403;
        if(pair && !allowPair)throw new IOException("Nested models");
        boolean perLabel=pair || format==0x534c5402;
        if((format!=0x534c5401 && !perLabel) || (spell && perLabel) || in.readInt()!=(spell?1:0))
            throw new IOException("Unexpected sequence model");
        spelling=spell;
        int count=in.readInt();
        if((spell && count!=27) || count<2 || count>200 || in.readInt()!=H)
            throw new IOException("Unexpected model shape");
        cutoff=in.readFloat();
        if(!(cutoff>0 && cutoff<=1))throw new IOException("Invalid confidence threshold");
        labels=new String[count];
        for(int i=0;i<count;i++){
            String label=in.readUTF();
            if((i==0)!=label.isEmpty() || label.length()>80 ||
               (spell && i>0 && !label.equals(String.valueOf((char)('A'+i-1)))))
                throw new IOException("Unexpected output labels");
            labels[i]=label;
        }
        mean=read(in,D);
        scale=read(in,D);
        for(int i=0;i<RATES.length;i++){
            kernels[i]=read(in,i==0?D*H:H*H*3);
            offsets[i]=read(in,H);
        }
        head=read(in,count*(spell?H:2*H));
        bias=read(in,count);
        if(perLabel){
            cutoffs=read(in,count);
            if(cutoffs[0]!=cutoff)throw new IOException("Mismatched default threshold");
            for(float c:cutoffs)if(!(c>0 && c<=1))throw new IOException("Invalid label threshold");
        }else{
            cutoffs=new float[count];
            Arrays.fill(cutoffs,cutoff);
        }
        if(pair){
            reviewLimits=read(in,count);
            for(float c:reviewLimits)if(c<.8f || c>1)throw new IOException("Invalid review threshold");
            second=new Connected(in,false,false);
            if(!Arrays.equals(labels,second.labels))throw new IOException("Mismatched vocabularies");
        }else{
            second=null;
            reviewLimits=null;
        }
        if(allowPair && in.read()!=-1)throw new IOException("Extra model data");
    }

    boolean paired(){return second!=null;}

    static Result compare(Result original,Result alternate,float limit){
        if(original.accepted || original.text.isEmpty() || !original.text.equals(alternate.text))return original;
        float mean=(original.score+alternate.score)*.5f;
        // Agreement can offer a separate review action. It never approves wording.
        return mean>=limit?new Result(original.text,mean,false,true):original;
    }

    float threshold(String label){
        int index=Arrays.asList(labels).indexOf(label);
        return index<0?cutoff:cutoffs[index];
    }

    private static float[] read(DataInputStream in,int size)throws IOException{
        byte[] data=new byte[4*size];
        in.readFully(data);
        float[] out=new float[size];
        ByteBuffer.wrap(data).asFloatBuffer().get(out);
        for(float v:out)if(!Float.isFinite(v) || Math.abs(v)>10000)throw new IOException("Invalid model value");
        return out;
    }

    private static float distance(float[] xy,int a,int b){
        return (float)Math.hypot(xy[a]-xy[b],xy[a+1]-xy[b+1]);
    }

    // Match daily.features. Eyes, brows, nose, mouth corners, lips and chin are in pixel space.
    static float[] frame(float[] xy,float[] face){
        if(xy==null || xy.length!=98 || face==null || face.length!=20)return null;
        for(float x:xy)if(!Float.isFinite(x))return null;
        for(float x:face)if(!Float.isFinite(x))return null;
        float s=distance(xy,2,4);
        if(s<20)return null;
        float[] out=new float[D];
        float mx=(xy[2]+xy[4])*.5f,my=(xy[3]+xy[5])*.5f;
        for(int side=0;side<2;side++){
            int h=14+42*side,w=10+2*side,b=side*49;
            float palm=distance(xy,h,h+18)/s;
            boolean valid=palm>.045f && palm<.54f && distance(xy,h,w)<s*.45f;
            int pos=valid?h:w;
            out[b]=(xy[pos]-mx)/s;out[b+1]=(xy[pos+1]-my)/s;
            out[b+2]=(xy[w-4]-mx)/s;out[b+3]=(xy[w-3]-my)/s;
            if(!valid)continue;
            for(int j=0;j<40;j++)out[b+4+j]=(xy[h+2+j]-xy[h+j%2])/(s*(.125f+.4f*palm));
            for(int j=0;j<5;j++)out[b+44+j]=distance(xy,h+8+8*j,14+42*(1-side)+16)*4/s;
        }
        float span=distance(face,0,2);
        if(span>=4 && span<=s){
            out[98]=distance(face,0,4)/span;out[99]=distance(face,2,6)/span;
            out[100]=(face[8]-(face[0]+face[2])*.5f)/span;
            out[101]=(face[9]-(face[1]+face[3])*.5f)/span;
            out[102]=distance(face,10,12)/span;out[103]=distance(face,14,16)/span;
            out[104]=distance(face,18,8)/span;out[105]=(face[1]-face[3])/span;
        }
        for(int i=0;i<D;i++)out[i]=Math.max(-3,Math.min(3,out[i]));
        return out;
    }

    Result predict(List<float[]> frames){
        return predict(frames,true);
    }

    Result predict(List<float[]> frames,boolean check){
        if(frames.size()<4)return new Result("",0,cutoff);
        float[] seq=new float[T*D];
        for(int t=0;t<T;t++){
            double at=t*(frames.size()-1.0)/(T-1);
            int a=(int)at;
            float w=(float)(at-a);
            float[] left=frames.get(a),right=frames.get(Math.min(a+1,frames.size()-1));
            for(int j=0;j<D;j++)seq[t*D+j]=left[j]+w*(right[j]-left[j]);
        }
        return check?infer(seq):primary(seq);
    }

    Result infer(float[] seq){
        Result draft=primary(seq);
        if(second==null || draft.accepted || draft.text.isEmpty())return draft;
        int i=Arrays.asList(labels).indexOf(draft.text);
        if((draft.score+1)*.5f<reviewLimits[i])return draft;
        return compare(draft,second.primary(seq),reviewLimits[i]);
    }

    private Result primary(float[] seq){
        float[] x=new float[T*D];
        for(int i=0;i<x.length;i++)x[i]=(seq[i]-mean[i%D])*scale[i%D];
        for(int l=0;l<RATES.length;l++){
            int width=l==0?D:H, radius=l==0?0:1, step=RATES[l];
            float[] y=new float[T*H],k=kernels[l];
            for(int t=0;t<T;t++){
                for(int row=0;row<H;row++){
                    float sum=offsets[l][row];
                    for(int q=-radius;q<=radius;q++){
                        int pos=t+step*q;
                        if(pos<0 || pos>=T)continue;
                        int start=pos*width,base=(row*(radius*2+1)+q+radius)*width;
                        for(int j=0;j<width;j++)sum+=x[start+j]*k[base+j];
                    }
                    y[t*H+row]=Math.max(0,sum);
                }
            }
            x=y;
        }
        if(!spelling){
            float[] pooled=new float[2*H];
            for(int t=0;t<T;t++)for(int i=0;i<H;i++){
                float v=x[t*H+i];
                pooled[i]+=v/T;
                pooled[i+H]=Math.max(pooled[i+H],v);
            }
            x=pooled;
        }
        int previous=0,width=spelling?H:2*H;
        float[] scores=new float[labels.length];
        float weakest=1,peak=0;
        StringBuilder word=new StringBuilder();
        for(int t=0;t<(spelling?T:1);t++){
            int best=0;
            for(int r=0;r<scores.length;r++){
                float val=bias[r];
                for(int j=0;j<width;j++)val+=x[t*width+j]*head[r*width+j];
                scores[r]=val;
                if(val>scores[best])best=r;
            }
            float den=0;
            for(float v:scores)den+=Math.exp(v-scores[best]);
            float confidence=1/den;
            if(!spelling)return new Result(labels[best],confidence,cutoffs[best]);
            // CTC collapses consecutive repeats. A blank separates doubled letters.
            if(best!=previous){
                if(previous!=0)weakest=Math.min(weakest,peak);
                if(best!=0)word.append(labels[best]);
                peak=confidence;
                previous=best;
            }else peak=Math.max(peak,confidence);
        }
        if(previous!=0)weakest=Math.min(weakest,peak);
        return new Result(word.toString(),word.length()==0?0:weakest,cutoff);
    }
}
