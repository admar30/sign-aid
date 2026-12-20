package au.signaid.pilot;

import java.util.List;

/** Identical feature extraction for archived landmarks, phone inference and JVM evaluation. */
public final class Pose {
    static final int POINTS=98, T=16, SIDE=64, D=2*SIDE, SIZE=T*D;
    private static final int[] FROM={0,0,0,0,0,4,4,4,4,8,12,16};
    private static final int[] TO={4,8,12,16,20,8,12,16,20,12,16,20};

    private static float norm(float x,float y){return (float)Math.sqrt(x*x+y*y);}
    private static float clip(float v,float bound){return Math.max(-bound,Math.min(bound,v));}

    // Pixel inputs in anatomical order, independent of any display mirroring.
    // Nose, shoulders, elbows, wrists, then both sets of 21 hand landmarks.
    static float[] frame(float[] xy){
        if(xy==null || xy.length!=POINTS)return null;
        for(float v:xy)if(!Float.isFinite(v))return null;
        float s=norm(xy[2]-xy[4],xy[3]-xy[5]);
        if(s<20)return null;
        float cx=(xy[2]+xy[4])*.5f,cy=(xy[3]+xy[5])*.5f;
        float[] out=new float[D];
        for(int side=0;side<2;side++){
            int base=side*SIDE,w=10+side*2,h=14+side*42;
            float palm=norm(xy[h]-xy[h+18],xy[h+1]-xy[h+19])/s;
            boolean valid=palm>.045f && palm<.54f && norm(xy[h]-xy[w],xy[h+1]-xy[w+1])<.45f*s;
            float x=valid?xy[h]:xy[w], y=valid?xy[h+1]:xy[w+1];
            out[base]=clip((x-cx)/s,1.8f);
            out[base+1]=clip((y-cy)/s,1.5f);
            out[base+2]=clip((xy[w-4]-cx)/s,1.5f);
            out[base+3]=clip((xy[w-3]-cy)/s,1.5f);
            out[base+61]=clip((x-xy[0])/s,1.6f);
            out[base+62]=clip((y-xy[1])/s,1.8f);
            if(!valid || out[base+1]>1.48f)continue;
            // A blend of shoulder and palm scale is less noisy when fingers point at the lens.
            float multiplier=1f/((.125f+.40f*palm)*s);
            for(int i=0;i<40;i++)
                out[base+4+i]=clip((xy[h+2+i]-xy[h+i%2])*multiplier,2.7f);
            for(int i=0;i<FROM.length;i++){
                int a=h+2*FROM[i],b=h+2*TO[i];
                out[base+44+i]=Math.min(2.7f,norm(xy[a]-xy[b],xy[a+1]-xy[b+1])*multiplier);
            }
            out[base+56]=1;
        }
        return out;
    }

    // Keep the previous personal shortcut format intact on an app update.
    static float[] sparse(float[] xy){
        float[] result=new float[50];
        System.arraycopy(xy,0,result,0,14);
        int n=14;
        for(int h:new int[]{14,56})for(int i:Engine.HAND){
            result[n++]=xy[h+2*i];result[n++]=xy[h+2*i+1];
        }
        return Engine.frame(result);
    }

    static boolean raised(float[] f,int b){
        return f[b+1]<.93f && f[b+1]>-1.48f && Math.abs(f[b])<1.7f;
    }

    static float[] sequence(List<float[]> frames){
        return sequence(frames,false);
    }

    static float[] sequence(List<float[]> frames,boolean recoverLowCycles){
        int start=-1, end=-1, used=0, visible=0;
        for(int i=0;i<frames.size();i++){
            float[] f=frames.get(i);
            if(!raised(f,0) && !raised(f,SIDE))continue;
            if(f[56]+f[SIDE+56]>0)visible++;
            if(start<0)start=i;
            end=i;used++;
        }
        boolean cycles=used>=5 && visible>=3 && used*2<end-start+1;
        if(cycles && recoverLowCycles){
            // A repeated low stroke may be tracked clearly throughout the interval, even
            // though the wrist only briefly crosses the usual shoulder-relative cut.
            int tracked=0;
            float displacement=0;
            for(int i=start;i<=end;i++){
                float[] f=frames.get(i);
                if(f[56]+f[SIDE+56]>0)tracked++;
                for(int b=0;b<D;b+=SIDE)if(f[b+56]>0 && frames.get(start)[b+56]>0)
                    displacement=Math.max(displacement,norm(f[b]-frames.get(start)[b],
                                                            f[b+1]-frames.get(start)[b+1]));
            }
            if(tracked*5>=4*(end-start+1) && displacement>=.22f)used=tracked;
        }
        if(used<5 || visible<3){
            // Some signs are formed at the waist or legs. A low hand must actually move.
            start=-1;end=-1;used=0;visible=0;
            float travel=0;
            for(int b=0;b<D;b+=SIDE){
                int first=-1;
                for(int i=0;i<frames.size();i++){
                    float[] f=frames.get(i);
                    if(f[b+56]==0 || f[b+1]>1.45f || Math.abs(f[b])>=1.7f)continue;
                    if(first<0)first=i;
                    float[] origin=frames.get(first);
                    travel=Math.max(travel,norm(f[b]-origin[b],f[b+1]-origin[b+1]));
                    if(start<0 || i<start)start=i;
                    end=Math.max(end,i);used++;visible++;
                }
            }
            if(travel<.17f || end-start<4 || visible<5)return null;
        }
        if(used*2<end-start+1)return null;
        float[] out=new float[SIZE];
        for(int t=0;t<T;t++){
            float time=start+(end-start)*t/(float)(T-1);
            int a=(int)time,b=Math.min(a+1,end);
            float mix=time-a;
            float[] prev=frames.get(Math.max(a-1,start)), left=frames.get(a);
            float[] right=frames.get(b), next=frames.get(Math.min(end,b+1));
            for(int d=0;d<D;d++){
                float lo=.2f*prev[d]+.6f*left[d]+.2f*right[d];
                float hi=.2f*left[d]+.6f*right[d]+.2f*next[d];
                out[t*D+d]=lo+(hi-lo)*mix;
            }
        }
        for(int t=0;t<T;t++)for(int b=0;b<D;b+=SIDE){
            int n=t*D+b, left=Math.max(0,t-1)*D+b, right=Math.min(T-1,t+1)*D+b;
            for(int a=0;a<2;a++){
                float dv=out[right+a]-out[left+a];
                float tip=out[right+18+a]-out[left+18+a];
                out[n+57+a]=clip(dv*4,3);
                out[n+59+a]=clip(dv*3+tip*.6f,3);
            }
            out[n+63]=clip((.95f-out[n+1])*4,1);
        }
        return out;
    }

    /** Finger joints, cross-wrist offset and tip motion for the complementary model. */
    static float[] articulation(float[] src){
        float[] dst=src.clone();
        for(int t=0;t<T;t++)for(int b=0;b<D;b+=SIDE){
            int n=t*D+b,other=t*D+SIDE-b;
            for(int finger=0;finger<5;finger++){
                int j=n+4+finger*8;
                for(int k=2;k<6;k++)dst[j+k]=src[j+k]-src[j+k-2];
            }
            for(int a=0;a<2;a++){
                dst[n+2+a]=src[n+a]-src[other+a];
                dst[n+59+a]=t==0 || t==T-1 ? 0 :
                    clip(src[n+D+18+a]-src[n-D+18+a],2);
            }
        }
        return dst;
    }

    static float[] mirror(float[] src){
        float[] out=new float[SIZE];
        for(int i=0;i<SIZE;i++){
            int j=i%SIDE;
            boolean x=(j<44 && j%2==0) || j==57 || j==59 || j==61;
            out[i]=src[i^SIDE]*(x?-1:1);
        }
        return out;
    }
}
