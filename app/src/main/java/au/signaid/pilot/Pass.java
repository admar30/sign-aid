package au.signaid.pilot;

/** A one-use, process-local grant. No clipboard, saved instance state or intent text. */
final class Pass {
    static final String HOST = "com.google.android.apps.translate";
    static final Pass shared = new Pass();
    private String field, draft;
    private long serial, expires;

    synchronized long start(String editor, long now) {
        reset();
        if (editor == null) return 0;
        field=editor;
        expires=now+180000;
        return serial;
    }
    synchronized boolean capturing(long id,long now) {
        return id==serial && field!=null && draft==null && now<expires;
    }
    synchronized boolean approve(long id,String text,long now) {
        if(!capturing(id,now) || text==null || text.trim().isEmpty() || text.length()>200) return false;
        draft=text.trim();
        expires=now+60000;
        return true;
    }
    synchronized String peek(String editor,long now) {
        if(field!=null && (now>=expires || !field.equals(editor))) reset();
        return draft;
    }
    synchronized String consume(String editor,long now,String expected) {
        String approved=peek(editor,now);
        reset();
        return approved!=null && approved.equals(expected) ? approved : null;
    }
    synchronized void cancel(long id) { if(id==serial) reset(); }
    synchronized void reset() { serial++; field=null; draft=null; expires=0; }
    synchronized void clearPending() { if(draft!=null) reset(); }
}
