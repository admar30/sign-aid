package au.signaid.pilot;

import java.util.*;

/** Runs on the single vision worker. A preview is never used to finish a turn. */
final class LiveTurns {
    static class Frame {
        float[] features,connected;
        boolean faceVisible,handsPresent,crowded;
        String advice="Frame one face and shoulders";
    }
    interface Reader {
        String read(List<float[]> hands,List<float[]> connected);
    }
    static final long EXIT_MS=500, PREVIEW_MS=420;
    private final Reader reader;
    private final List<float[]> hands=new ArrayList<>(), connected=new ArrayList<>();
    private long first,last,away=-1,preview;
    private String tentative="";
    private boolean lost;

    LiveTurns(Reader reader){this.reader=reader;}

    static final class Update {
        final String status,text;
        final boolean completed;
        Update(String status,String text,boolean completed){
            this.status=status; this.text=text; this.completed=completed;
        }
        boolean missed(){return completed && text.isEmpty();}
    }
    private Update end(String status,String text){
        hands.clear();connected.clear();tentative="";away=-1;lost=false;
        return new Update(status,text,true);
    }
    Update finish(){
        if(connected.isEmpty())return new Update("Ready","",false);
        if(lost)return end("Lost sight of your face or hands.","");
        String value=connected.size()>=4?reader.read(hands,connected):null;
        if(value==null || value.trim().isEmpty())return end("I missed that turn.","");
        return end("Added to draft. Sign again when ready.",value.trim());
    }
    Update frame(Frame frame,long now){
        boolean active=!connected.isEmpty();
        if(frame.crowded)return end("More than one person in view.","");
        if(active && now-last>1200)return end("Tracking was interrupted.","");
        if(frame.faceVisible && !frame.handsPresent){
            if(!active)return new Update("Ready. Bring your hands into view.","",false);
            if(away<0)away=now;
            if(now-away>=EXIT_MS)return finish();
            return new Update("Finishing…",tentative,false);
        }
        away=-1;
        if(!frame.faceVisible || frame.connected==null || frame.features==null){
            lost=active && !frame.faceVisible;
            if(active && now-last>=EXIT_MS)return end("Lost sight of your face or hands.","");
            return new Update(frame.advice,"",false);
        }
        lost=false;
        if(!active){first=preview=now;}
        if(now-first>9000 || connected.size()>=240)return end("Try a shorter turn.","");
        hands.add(frame.features); connected.add(frame.connected);last=now;
        if(connected.size()>=5 && now-preview>=PREVIEW_MS){
            preview=now;
            String value=reader.read(hands,connected);
            tentative=value==null?"":value;
        }
        return new Update(tentative.isEmpty()?"Signing…":"Preview · Move hands out to finish",tentative,false);
    }
}
