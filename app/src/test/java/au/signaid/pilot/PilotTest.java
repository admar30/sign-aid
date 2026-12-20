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
        byte[] bytes=java.nio.file.Files.readAllBytes(new File("src/main/assets/auslan.said").toPath());
        byte[] sum=MessageDigest.getInstance("SHA-256").digest(bytes);
        assertEquals(BuildConfig.SIGN_MODEL,java.util.HexFormat.of().formatHex(sum));
        Engine e=Engine.load(new ByteArrayInputStream(bytes));
        assertEquals(20,e.words.size());
        assertTrue(e.words.containsKey("Auslan"));
        for(List<float[]> v:e.words.values())assertEquals(10,v.size());
        assertThrows(IOException.class,()->Engine.load(new ByteArrayInputStream(bytes,0,bytes.length-1)));
        bytes[0]^=1;
        assertThrows(IOException.class,()->Engine.load(new ByteArrayInputStream(bytes)));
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
