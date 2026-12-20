package au.signaid.pilot;

import static org.junit.Assert.*;
import org.junit.Test;

public class LiveTurnsTest {
    private final LiveTurns turns=new LiveTurns((hands,body)->body.size()==5?"early":"finished");
    private Vision.Frame frame(boolean hand){
        Vision.Frame f=new Vision.Frame();
        f.faceVisible=true;
        f.handsPresent=hand;
        if(hand){
            f.features=new float[Pose.D];
            f.connected=new float[Connected.D];
        }
        return f;
    }
    private LiveTurns.Update sign(long start){
        for(int i=0;i<4;i++)assertFalse(turns.frame(frame(true),start+110*i).completed);
        return turns.frame(frame(true),start+440);
    }
    @Test public void movingHandsOutCommitsOnceAndResets(){
        LiveTurns.Update peek=sign(0);
        assertFalse(peek.completed);
        assertEquals("early",peek.text);
        turns.frame(frame(true),560);
        assertFalse(turns.frame(frame(false),600).completed);
        assertFalse(turns.frame(frame(false),1099).completed);
        assertEquals("finished",turns.frame(frame(false),1100).text);
        assertFalse(turns.frame(frame(false),1300).completed);
        assertFalse(turns.finish().completed);
        sign(1700);
        assertEquals("early",turns.finish().text);
    }
    @Test public void shortOcclusionDoesNotSplit(){
        sign(0);
        turns.frame(frame(false),510);
        turns.frame(frame(true),800);
        turns.frame(frame(false),910);
        assertFalse(turns.frame(frame(false),1011).completed);
        assertEquals("finished",turns.finish().text);
    }
    @Test public void noFinalGuessAfterLostFaceOrCrowdedCamera(){
        sign(0);
        assertFalse(turns.frame(new Vision.Frame(),470).completed);
        assertTrue(turns.frame(new Vision.Frame(),1000).missed());
        sign(1200);
        Vision.Frame f=frame(false);f.crowded=true;
        assertTrue(turns.frame(f,1700).missed());
        assertFalse(turns.finish().completed);
    }
    @Test public void manualCompletionCannotReuseLastPreviewAfterFaceLoss(){
        sign(0);
        turns.frame(new Vision.Frame(),490);
        assertTrue(turns.finish().missed());
    }
    @Test public void partialHandIsNotAHandsOutSignal(){
        sign(0);
        Vision.Frame bad=frame(true);bad.connected=null;
        assertFalse(turns.frame(bad,510).completed);
        assertTrue(turns.frame(bad,1010).missed());
    }
    @Test public void interruptedLongAndShortTurnsCannotAppend(){
        turns.frame(frame(true),0);
        assertTrue(turns.finish().missed());
        sign(100);
        assertTrue(turns.frame(frame(true),2000).missed());
        for(int i=0;i<19;i++)turns.frame(frame(true),3000+i*500);
        assertTrue(turns.frame(frame(true),12001).missed());
    }
    @Test public void rejectionDiscardsProvisionalText(){
        LiveTurns model=new LiveTurns((h,b)->h.size()==5?"guess":null);
        for(int i=0;i<5;i++)model.frame(frame(true),i*110);
        model.frame(frame(true),500);
        assertTrue(model.finish().missed());
    }
    @Test public void editsAndSuggestionsAreExplicitAndBounded(){
        LiveDraft d=new LiveDraft();
        d.append("me");d.append("need");d.append("help");
        assertEquals("I need help.",d.suggestion());
        assertEquals("me need help",d.text());
        d.undo();d.append("tea");
        assertEquals("Me need tea?",d.formatted("?"));
        assertFalse(d.append("x".repeat(200)));
        assertEquals("me need tea",d.text());
        assertTrue(d.replace("a".repeat(200)));
        assertFalse(d.append("b"));
    }
}
