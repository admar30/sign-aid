package au.signaid.pilot;

import java.util.*;

/** Committed turns only. Preview text belongs to the camera screen. */
final class LiveDraft {
    static final int LIMIT=200;
    private final List<String> parts=new ArrayList<>();
    String text(){return String.join(" ",parts);}
    boolean empty(){return parts.isEmpty();}
    String combined(String next){
        return (text()+" "+next).trim();
    }
    boolean append(String turn){
        if(turn.trim().isEmpty() || combined(turn).length()>LIMIT)return false;
        parts.add(turn.trim());
        return true;
    }
    boolean replace(String text){
        if(text.trim().length()>LIMIT)return false;
        parts.clear();
        if(!text.trim().isEmpty())parts.add(text.trim());
        return true;
    }
    void undo(){if(!empty())parts.remove(parts.size()-1);}
    String suggestion(){return Wording.suggest(parts);}
    String formatted(String punctuation){
        String s=text().replaceFirst("[.?!]+$","");
        if(s.isEmpty() || s.length()>=LIMIT)return "";
        return s.substring(0,1).toUpperCase(Locale.ENGLISH)+s.substring(1)+punctuation;
    }
}
