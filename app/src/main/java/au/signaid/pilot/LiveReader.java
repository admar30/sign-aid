package au.signaid.pilot;

import java.io.IOException;
import java.util.*;

/** Choose a recogniser without changing that recogniser's acceptance criteria. */
final class LiveReader implements LiveTurns.Reader {
    private final Connected route,phrases,spelling;
    private final Catalogue signs;
    LiveReader(Connected route,Catalogue signs,Connected phrases,Connected spelling)throws IOException{
        if(!Arrays.equals(new String[]{"","sign","spell"},route.labels))throw new IOException("Unknown routes");
        this.route=route;this.signs=signs;this.phrases=phrases;this.spelling=spelling;
    }

    public String read(List<float[]> hands,List<float[]> connected){
        return resolve(route.predict(connected,false),hands,connected);
    }
    String resolve(Connected.Result mode,List<float[]> hands,List<float[]> connected){
        if(!(mode.score>=route.cutoff))return null;
        if("sign".equals(mode.text))return Segments.recognise(signs,hands,false);
        // The first class in a Connected file has an empty label. Here it means a phrase.
        Connected.Result result=(mode.text.isEmpty()?phrases:spelling).predict(connected,false);
        return result.accepted?result.text:null;
    }
}
