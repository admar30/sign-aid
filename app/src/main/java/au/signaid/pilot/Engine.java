package au.signaid.pilot;

import java.io.*;
import java.util.*;

/** A short, isolated sign in shoulder-relative coordinates. No raw images or tracked identities. */
public final class Engine {
    static final int STEPS = 12, SIDE = 20, DIM = SIDE * 2 + 2, SIZE = STEPS * DIM;
    static final int FORMAT = 0x53414903;
    public static final int[] HAND = {0,4,5,8,9,12,16,17,20};
    static final float LIMIT = 0.26f, MARGIN = 0.36f;
    public final Map<String,List<float[]>> words = new LinkedHashMap<>();

    public static final class Guess {
        public final String word;
        public final float distance, margin;
        Guess(String word, float distance, float margin) {
            this.word = word;
            this.distance = distance;
            this.margin = margin;
        }
        public boolean accepted() { return word != null && distance < LIMIT && margin >= MARGIN; }
    }

    // 25 (x,y) pairs in unmirrored pixels, using the same correspondence on Android and in training.
    // Nose, two shoulders, elbows and wrists, then nine sparse points on each hand.
    public static float[] frame(float[] xy) {
        if (xy == null || xy.length != 50) return null;
        for (float x : xy) if (!Float.isFinite(x)) return null;
        float scale = (float)Math.hypot(xy[2]-xy[4],xy[3]-xy[5]);
        if (scale < 20) return null;
        float cx = (xy[2]+xy[4])/2, cy = (xy[3]+xy[5])/2;
        float[] f = new float[DIM];
        for (int side = 0; side < 2; side++) {
            int h = 14 + side*18, w = 10 + side*2, e = w-4, off = side*SIDE;
            boolean hand = Math.hypot(xy[h]-xy[w],xy[h+1]-xy[w+1]) < scale*.48
                    && Math.hypot(xy[h]-xy[h+8],xy[h+1]-xy[h+9]) > scale*.055;
            float wx = hand ? xy[h] : xy[w], wy = hand ? xy[h+1] : xy[w+1];
            f[off] = (wx-cx)/scale;
            f[off+1] = (wy-cy)/scale;
            f[off+2] = (xy[e]-cx)/scale;
            f[off+3] = (xy[e+1]-cy)/scale;
            for (int j = 0; j < 16; j++) {
                float delta = xy[h+2+j] - xy[h+j%2];
                f[off+4+j] = hand ? Math.max(-.6f, Math.min(.6f, delta/scale)) : 0f;
            }
        }
        f[40] = (xy[0]-cx)/scale;
        f[41] = (xy[1]-cy)/scale;
        return f;
    }

    private static boolean active(float[] f, int offset) {
        return f[offset+1] < .91 && f[offset+1] > -1.6 && Math.abs(f[offset]) < 1.8;
    }

    public static float[] sequence(List<float[]> frames) {
        int first = -1, last = -1, count = 0;
        for (int i=0; i<frames.size(); i++) {
            float[] f = frames.get(i);
            if (active(f,0) || active(f,SIDE)) {
                if (first<0) first=i;
                last=i;
                count++;
            }
        }
        if (count<5 || count*2 < last-first+1) return null;
        first=Math.max(0,first-1);
        last=Math.min(frames.size()-1,last+1);
        float[] out = new float[SIZE];
        for (int t=0; t<STEPS; t++) {
            int i = first+Math.round((last-first)*t/(float)(STEPS-1));
            int l=Math.max(first,i-1), r=Math.min(last,i+1);
            for (int d=0; d<DIM; d++) {
                float v = (frames.get(l)[d]+2*frames.get(i)[d]+frames.get(r)[d])*.25f;
                out[t*DIM+d] = Math.max(-1.8f,Math.min(1.8f,v));
            }
        }
        return out;
    }

    static float[] mirror(float[] a) {
        float[] b = new float[SIZE];
        for(int i=0;i<SIZE;i++) {
            int d=i%DIM;
            b[i] = (i%2==0 ? -1 : 1) * a[d<SIDE ? i+SIDE : d<2*SIDE ? i-SIDE : i];
        }
        return b;
    }

    private static float cost(float[] a,int i,float[] b,int j) {
        float sum=0;
        for (int s=0;s<=SIDE;s+=SIDE) {
            int u=i+s,v=j+s;
            boolean on = activeAt(a,u), other=activeAt(b,v);
            if (!on && !other) continue;
            if (on!=other) { sum += .55f; continue; }
            for(int k=0;k<SIDE;k++) {
                float delta=a[u+k]-b[v+k];
                float weight = k<2 ? 1.5f : k<4 ? .3f : .44f;
                sum+=weight*delta*delta;
            }
        }
        for(int k=40;k<DIM;k++) {
            float delta=a[i+k]-b[j+k];
            sum+=.25f*delta*delta;
        }
        return sum;
    }
    private static boolean activeAt(float[] a,int start) {
        return a[start+1]<1.04 && a[start+1]>-1.6 && Math.abs(a[start])<1.8;
    }

    // Banded dynamic time warping allows differences in speed without losing movement order.
    static float distance(float[] a,float[] b) {
        float[] prev=new float[STEPS+1], cur=new float[STEPS+1];
        Arrays.fill(prev, Float.POSITIVE_INFINITY);
        prev[0]=0;
        for(int i=1;i<=STEPS;i++) {
            Arrays.fill(cur,Float.POSITIVE_INFINITY);
            for(int j=Math.max(1,i-3);j<=Math.min(STEPS,i+3);j++)
                cur[j]=cost(a,(i-1)*DIM,b,(j-1)*DIM)+
                        Math.min(prev[j-1],Math.min(prev[j],cur[j-1])+.015f);
            float[] tmp=prev;prev=cur;cur=tmp;
        }
        return prev[STEPS]/STEPS;
    }

    public Guess predict(float[] q) {
        if (q==null || q.length!=SIZE) return new Guess(null,1,0);
        float[] flipped = mirror(q);
        float first=Float.MAX_VALUE, second=Float.MAX_VALUE;
        String name=null;
        int eligible=0;
        for (Map.Entry<String,List<float[]>> entry: words.entrySet()) {
            if(entry.getValue().size()<3) continue;
            eligible++;
            float x=Float.MAX_VALUE,y=Float.MAX_VALUE;
            for(float[] sample:entry.getValue()) {
                float d=Math.min(distance(q,sample),distance(flipped,sample));
                if(d<x){y=x;x=d;}else if(d<y)y=d;
            }
            float score=.65f*x+.35f*y;
            if(score<first){second=first;first=score;name=entry.getKey();}
            else if(score<second)second=score;
        }
        return new Guess(name,first,eligible<2 ? 0 : (second-first)/Math.max(.0001f,second));
    }

    public void add(String word,float[] value) {
        if(word.trim().isEmpty() || word.length()>100 || value==null || value.length!=SIZE)
            throw new IllegalArgumentException("Invalid sample");
        words.computeIfAbsent(word,k->new ArrayList<>()).add(value);
    }
    public void save(OutputStream dest) throws IOException {
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(dest));
        out.writeInt(FORMAT);
        out.writeInt(words.size());
        for(Map.Entry<String,List<float[]>> entry:words.entrySet()){
            out.writeUTF(entry.getKey());
            out.writeInt(entry.getValue().size());
            for(float[] sample:entry.getValue())
                for(float n:sample)out.writeShort(Math.round(10000*n));
        }
        out.flush();
    }
    public static Engine load(InputStream src) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(src));
        Engine engine=new Engine();
        if(in.readInt()!=FORMAT)throw new IOException("Unknown feature version");
        int classes=in.readInt();
        if(classes<0 || classes>64) throw new IOException("Bad class count");
        for(int i=0;i<classes;i++) {
            String word=in.readUTF();
            int examples=in.readInt();
            if(examples<1 || examples>48 || word.trim().isEmpty() || word.length()>100 || engine.words.containsKey(word))
                throw new IOException("Invalid vocabulary");
            for(int j=0;j<examples;j++){
                float[] example=new float[SIZE];
                for(int k=0;k<SIZE;k++) {
                    example[k]=in.readShort()/10000f;
                    if(Math.abs(example[k])>1.81)throw new IOException("Bad coordinate");
                }
                engine.add(word,example);
            }
        }
        if(in.read()!=-1)throw new IOException("Trailing content");
        return engine;
    }
}
