package au.signaid.pilot;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.util.*;
import java.security.MessageDigest;

public class PilotTest {
    private static float[] sample(float x){
        float[] a=new float[Engine.SIZE];
        for(int i=0;i<a.length;i+=Engine.DIM){
            a[i]=x;a[i+1]=-.2f;
            a[i+Engine.SIDE+1]=1.2f;
        }
        return a;
    }
    private static void teach(Engine e,String name,float x){
        for(int i=0;i<3;i++)e.add(name,sample(x));
    }
    @Test public void malformedAndIdleFramesRejected(){
        assertNull(Engine.frame(null));
        assertNull(Engine.frame(new float[50]));
        float[] bad=new float[50];bad[2]=60;bad[10]=Float.NaN;
        assertNull(Engine.frame(bad));
        float[] f=new float[Engine.DIM];f[1]=1.3f;f[21]=1.3f;
        assertNull(Engine.sequence(Collections.nCopies(16,f)));
        assertNull(Engine.sequence(Collections.nCopies(4,new float[Engine.DIM])));
    }
    @Test public void normalizedPositionInvariant(){
        float[] a=new float[50];a[2]=32;a[10]=-7;a[20]=25;
        float[] b=a.clone();
        for(int i=0;i<b.length;i++)b[i]=b[i]*3+200;
        assertArrayEquals(Engine.frame(a),Engine.frame(b),.0001f);
    }
    @Test public void requiresCompetitionAndRejectsAmbiguity(){
        Engine e=new Engine();teach(e,"one",.4f);
        assertFalse(e.predict(sample(.4f)).accepted());
        teach(e,"two",.4f);
        assertFalse(e.predict(sample(.4f)).accepted());
        assertFalse(e.predict(null).accepted());
    }
    @Test public void matchesEitherSideAndRejectsFarAway(){
        Engine e=new Engine();teach(e,"one",-.5f);teach(e,"two",.5f);
        assertTrue(e.predict(sample(.51f)).accepted());
        Engine.Guess g=e.predict(Engine.mirror(sample(.5f)));
        assertTrue(g.accepted());assertEquals("two",g.word);
        assertFalse(e.predict(sample(-1.7f)).accepted());
    }
    @Test public void modelFileIsPinnedAndReadable()throws Exception{
        byte[] bytes=java.nio.file.Files.readAllBytes(new File("src/main/assets/catalogue.san").toPath());
        byte[] sum=MessageDigest.getInstance("SHA-256").digest(bytes);
        assertEquals(BuildConfig.SIGN_MODEL,java.util.HexFormat.of().formatHex(sum));
        Catalogue e=new Catalogue(new ByteArrayInputStream(bytes));
        assertTrue(e.dual());
        assertEquals(3215,new HashSet<>(Arrays.asList(e.labels)).size());
        assertTrue(Arrays.asList(e.labels).containsAll(Arrays.asList("Auslan","Animal","Bedframe")));
        assertThrows(IOException.class,()->new Catalogue(new ByteArrayInputStream(bytes,0,bytes.length-1)));
        byte[] invalid=bytes.clone();
        java.util.Arrays.fill(invalid,invalid.length-4,invalid.length,(byte)0);
        assertThrows(IOException.class,()->new Catalogue(new ByteArrayInputStream(invalid)));
        bytes[0]^=1;
        assertThrows(IOException.class,()->new Catalogue(new ByteArrayInputStream(bytes)));
    }
    private static Catalogue model()throws Exception{
        try(InputStream f=new FileInputStream("src/main/assets/catalogue.san")){return new Catalogue(f);}
    }
    @Test public void rejectsEmptyAmbiguousAndLowConfidence()throws Exception{
        Catalogue c=model();
        assertFalse(c.rank(c.scores(null)).accepted);
        assertFalse(c.rank(c.scores(new float[Pose.SIZE])).accepted);
        assertFalse(c.rank(new float[]{.92f,.91f,.45f}).accepted);
        assertFalse(c.rank(new float[]{.20f,.01f,.02f}).accepted);
        Catalogue.Result r=c.rank(new float[]{.31f,.98f,.18f,.21f});
        assertTrue(r.accepted);
        assertArrayEquals(new int[]{1,0,3},r.rank);
    }
    @Test public void handednessIsSymmetric()throws Exception{
        float[] seq=new float[Pose.SIZE];
        for(int i=0;i<seq.length;i++)seq[i]=(float)Math.sin(i*.1);
        Catalogue c=model();
        assertArrayEquals(seq,Pose.mirror(Pose.mirror(seq)),0);
        assertArrayEquals(c.scores(seq),c.scores(Pose.mirror(seq)),.00001f);
        assertArrayEquals(Pose.mirror(Pose.articulation(seq)),Pose.articulation(Pose.mirror(seq)),.00001f);
    }
    @Test public void complementaryStreamUsesJointsAndRelativeWrists(){
        float[] seq=new float[Pose.SIZE];
        seq[0]=.75f;seq[64]=.25f;seq[4]=.1f;seq[6]=.6f;seq[8]=.8f;seq[10]=1.2f;
        float[] out=Pose.articulation(seq);
        assertEquals(.5f,out[2],.00001f);
        assertEquals(-.5f,out[66],.00001f);
        assertEquals(.5f,out[6],.00001f);
        assertEquals(.2f,out[8],.00001f);
        assertEquals(1.2f,out[10],.00001f);
        assertEquals(.6f,seq[6],.00001f);
    }
    @Test public void lowRepeatedStrokesNeedUninterruptedTracking(){
        List<float[]> frames=new ArrayList<>();
        for(int i=0;i<17;i++){
            float[] f=new float[Pose.D];
            f[1]=i%4==0?.80f:1.24f;
            f[65]=1.35f;f[56]=1;
            frames.add(f);
        }
        assertNull(Pose.sequence(frames,false));
        assertNotNull(Pose.sequence(frames,true));
        for(int i=1;i<17;i+=2)frames.get(i)[56]=0;
        assertNull(Pose.sequence(frames,true));
    }
    @Test public void stillLowHandsAndMissingTrackingAreRejected(){
        float[] f=new float[Pose.D];
        f[1]=f[65]=1.3f;
        f[56]=1;
        assertNull(Pose.sequence(Collections.nCopies(15,f)));
        List<float[]> moving=new ArrayList<>();
        for(int i=0;i<12;i++){float[] point=f.clone();point[0]=i*.025f;moving.add(point);}
        assertEquals(Pose.SIZE,Pose.sequence(moving).length);
        assertNull(Pose.sequence(Collections.nCopies(16,new float[Pose.D])));
        assertNull(Pose.frame(new float[Pose.POINTS]));
    }
    @Test public void personalRecordingsKeepTheirOriginalPointOrder(){
        float[] raw=new float[Pose.POINTS];
        for(int i=0;i<raw.length;i++)raw[i]=i;
        raw[2]=100;
        float[] sparse=new float[50];
        System.arraycopy(raw,0,sparse,0,14);
        int n=14;
        for(int offset:new int[]{14,56})for(int idx:new int[]{0,4,5,8,9,12,16,17,20}){
            sparse[n++]=raw[offset+idx*2];
            sparse[n++]=raw[offset+idx*2+1];
        }
        assertArrayEquals(Engine.frame(sparse),Pose.sparse(raw),0);
    }
    @Test public void approvalIsSingleUse(){
        Pass p=new Pass();
        long id=p.start("source",0);
        assertNull(p.peek("source",12));
        assertTrue(p.approve(id," Ten ",100));
        assertFalse(p.approve(id,"Orange",101));
        assertEquals("Ten",p.consume("source",103,"Ten"));
        assertNull(p.consume("source",104,"Ten"));
    }
    @Test public void changedSessionOrDestinationDiscards(){
        Pass p=new Pass();
        long id=p.start("source",0);
        p.cancel(id);
        assertFalse(p.approve(id,"Whale",1));
        assertTrue(p.approve(p.start("source",2),"Whale",3));
        assertNull(p.consume("other",4,"Whale"));
        assertNull(p.peek("source",5));
        assertTrue(p.approve(p.start("source",6),"Whale",7));
        assertNull(p.consume("source",8,"Ten"));
    }
    @Test public void sessionsAndDraftsExpire(){
        Pass p=new Pass();
        assertFalse(p.approve(p.start("a",0),"word",180000));
        long id=p.start("a",0);
        assertFalse(p.approve(id," ",1));
        assertTrue(p.approve(id,"word",1));
        assertNull(p.peek("a",60001));
        assertEquals(0,p.start(null,10));
        assertFalse(p.approve(0,"word",11));
    }
}
