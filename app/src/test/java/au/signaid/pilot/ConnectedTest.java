package au.signaid.pilot;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.util.*;
import java.security.MessageDigest;

public class ConnectedTest {
    private static Connected model(String name,boolean spell,String expected)throws Exception{
        byte[] data=java.nio.file.Files.readAllBytes(new File("src/main/assets/"+name+".bin").toPath());
        StringBuilder h=new StringBuilder();
        for(byte b:MessageDigest.getInstance("SHA-256").digest(data))
            h.append(String.format(Locale.ROOT,"%02x",b&255));
        assertEquals(expected,h.toString());
        return new Connected(new ByteArrayInputStream(data),spell);
    }
    @Test public void modelsArePinnedAndRejectEmptyFrames()throws Exception{
        Connected p=model("phrases",false,BuildConfig.PHRASE_MODEL);
        Connected s=model("lexicon",false,BuildConfig.SPELL_MODEL);
        assertTrue(p.paired());
        assertTrue(s.paired());
        assertEquals(35,p.labels.length);
        assertTrue(Arrays.asList(p.labels).contains("see you next time"));
        assertEquals(.9947f,p.threshold("see you next time"),1e-6f);
        assertEquals(.93f,p.threshold("thanks for watching"),1e-6f);
        assertEquals(.93f,p.threshold("well our time is up"),1e-6f);
        assertEquals(.9303f,s.threshold("EGG"),1e-6f);
        assertEquals(89,s.labels.length);
        assertTrue(Arrays.asList(s.labels).contains("EGG"));
        assertFalse(s.predict(Collections.emptyList()).accepted);
        assertFalse(p.predict(Collections.emptyList()).accepted);
    }
    @Test public void secondOpinionOnlyOffersMatchingUnconfirmedText(){
        Connected.Result base=new Connected.Result("EGG",.8f,.93f);
        Connected.Result match=new Connected.Result("EGG",.9f,.8f);
        Connected.Result other=new Connected.Result("ICE",.99f,.8f);
        Connected.Result option=Connected.compare(base,match,.84f);
        assertTrue(option.possible);
        assertFalse(option.accepted);
        assertSame(base,Connected.compare(base,other,.8f));
        assertSame(base,Connected.compare(base,match,.86f));
        assertSame(match,Connected.compare(match,base,.8f));
        Connected.Result empty=new Connected.Result("",1,.8f);
        assertSame(empty,Connected.compare(empty,empty,.8f));
    }

    @Test public void damagedThresholdTableCannotLoad()throws Exception{
        byte[] data=java.nio.file.Files.readAllBytes(new File("src/main/assets/phrases.bin").toPath());
        assertThrows(IOException.class,()->new Connected(new ByteArrayInputStream(data,0,data.length-4),false));
        java.nio.ByteBuffer.wrap(data).putFloat(data.length-4,Float.NaN);
        assertThrows(IOException.class,()->new Connected(new ByteArrayInputStream(data),false));
    }

    @Test public void inputUsesFacialGeometryIndependentOfCameraScale(){
        float[] xy=new float[98];
        xy[2]=160;xy[4]=60;
        float[] face={80,60,120,60,80,48,120,48,100,72,90,85,110,85,100,80,100,92,100,108};
        float[] a=Connected.frame(xy,face);
        assertEquals(.30f,a[98],1e-5f);
        assertEquals(.30f,a[103],1e-5f);
        for(int i=0;i<face.length;i++)face[i]*=2;
        for(int i=0;i<xy.length;i++)xy[i]*=2;
        assertArrayEquals(a,Connected.frame(xy,face),1e-6f);
        face[15]+=16;
        assertEquals(.1f,Connected.frame(xy,face)[103],1e-5f);
        face[0]=Float.NaN;
        assertNull(Connected.frame(xy,face));
    }
    private static float[] high(){
        float[] f=new float[Pose.D];f[56]=1;f[1]=.5f;return f;
    }
    @Test public void restSplitsEvenRepeatedSignsAndBriefGapsStayInside(){
        Segments s=new Segments();
        assertNull(s.add(null,0));
        assertNull(s.add(high(),100));
        assertNull(s.add(null,200));
        assertNull(s.add(high(),300));
        assertNull(s.add(null,659));
        assertEquals(2,s.add(null,660).size());
        assertNull(s.add(high(),800));
        assertEquals(1,s.finish().size());
        assertNull(s.finish());
    }
    @Test public void wordingPreservesNegationTimeAndQuestions(){
        assertEquals("I will go to school tomorrow.",Wording.suggest(Arrays.asList("Tomorrow","Me","Go","School")));
        assertEquals("We did not go home.",Wording.suggest(Arrays.asList("Past","We","Not","Go","Home")));
        assertEquals("I do not like tea.",Wording.suggest(Arrays.asList("I","Like (not like)","Tea")));
        assertEquals("When do you work?",Wording.suggest(Arrays.asList("You","Work","When")));
        assertEquals("Where is the railway station?",Wording.suggest(Arrays.asList("Station (railway)","Whereabouts")));
        assertEquals("You are tired.",Wording.suggest(Arrays.asList("You","Tired")));
        assertNull(Wording.suggest(Arrays.asList("I","not","not","go")));
        assertNull(Wording.suggest(Arrays.asList("I","love","a strange gloss")));
        assertNull(Wording.suggest(Arrays.asList("Please","tomorrow")));
    }
    @Test public void maximumTurnLengthIsBounded(){
        Segments s=new Segments();
        for(int i=0;i<Segments.LIMIT;i++){
            s.add(high(),i*1000);
            s.add(null,i*1000+400);
        }
        assertThrows(IllegalStateException.class,()->s.add(high(),15000));
    }

    private static List<float[]> shortcut(float x){
        float[] f=new float[Engine.DIM];
        f[0]=x; f[1]=.25f; f[Engine.SIDE+1]=1.3f;
        return Collections.nCopies(12,f);
    }

    @Test public void personalisedLettersRequireBothClassesAndRejectUnrelatedMotion(){
        Engine saved=new Engine();
        for(int i=0;i<3;i++)saved.add("o",Engine.sequence(shortcut(.5f)));
        assertNull(Segments.extraLetters(saved));
        for(int i=0;i<3;i++){
            saved.add("Q",Engine.sequence(shortcut(-.5f)));
            saved.add("Never use this",Engine.sequence(shortcut(.1f)));
        }
        Engine subset=Segments.extraLetters(saved);
        assertEquals(2,subset.words.size());
        assertEquals("O",Segments.supplement(subset,shortcut(.5f)));
        assertEquals("Q",Segments.supplement(subset,shortcut(-.5f)));
        assertNull(Segments.supplement(subset,shortcut(0)));
        assertNull(Segments.supplement(null,shortcut(.5f)));
        assertNull(Segments.supplement(subset,Collections.emptyList()));
    }
}
