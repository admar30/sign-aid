package au.signaid.pilot;

import java.util.*;

/** Optional English for complete, recognised patterns. Unsupported strings stay literal. */
final class Wording {
    private static final Set<String> PEOPLE=words("i","me","we","you","they","it");
    private static final Set<String> STATES=words("tired","sick","early","late","busy","sad","ready","cold","hot","here","home");
    private static final Set<String> PLACES=words("home","school","work","airport","cafe","bank","restaurant","shop","station","station (railway)");
    private static final Set<String> VERBS=words("go","go to","need","like","love","learn","help","meet","play","see","pay","find","work","start","finish");
    private static final Set<String> MASS=words("tea","milk","bread","orange juice","lunch","auslan","sign language","help","work");
    private static final Set<String> OBJECTS=words("book","ticket","newspaper","taxi","doctor","nurse","friend","child","mother","father");
    private static final Map<String,String> PAST=mapping("go","went","go to","went","see","saw","meet","met","pay","paid","find","found");

    private static Set<String> words(String... values){return new HashSet<>(Arrays.asList(values));}
    private static Map<String,String> mapping(String... entries){
        Map<String,String> map=new HashMap<>();
        for(int i=0;i<entries.length;i+=2)map.put(entries[i],entries[i+1]);
        return map;
    }

    static String sentence(String value){
        if(value.isEmpty())return "";
        String s=Character.toUpperCase(value.charAt(0))+value.substring(1);
        if(s.equals("What") || s.equals("What is it"))return s+"?";
        return s+".";
    }

    private static String place(String x){
        if(x.equals("station (railway)"))return "the railway station";
        return words("home","school","work").contains(x)?x:"the "+x;
    }
    private static String object(String s){
        if(s.equals("auslan"))return "Auslan";
        if(MASS.contains(s))return s;
        if(OBJECTS.contains(s))return "a "+s;
        if(words("me","you","it").contains(s))return s;
        return null;
    }

    static String suggest(List<String> inputs){
        List<String> seq=new ArrayList<>();
        for(String s:inputs)seq.add(s.toLowerCase(Locale.ROOT));
        if(seq.size()<2)return null;
        if(seq.size()==2 && seq.contains("whereabouts")){
            String noun=seq.get(0).equals("whereabouts")?seq.get(1):seq.get(0);
            if(PLACES.contains(noun) && !noun.equals("work"))return "Where is "+place(noun)+"?";
        }
        String time="";
        if(words("tomorrow","now","past","later").contains(seq.get(0)))time=seq.remove(0);
        boolean question=!seq.isEmpty() && (seq.get(0).equals("when") || seq.get(seq.size()-1).equals("when"));
        if(question)seq.remove("when");
        if(seq.isEmpty() || !PEOPLE.contains(seq.get(0)))return null;
        String subject=seq.remove(0);
        if(subject.equals("me") || subject.equals("i"))subject="I";
        boolean neg=!seq.isEmpty() && seq.get(0).equals("not");
        if(neg)seq.remove(0);
        if(seq.isEmpty() || seq.size()>2 || (question && !time.isEmpty()))return null;
        String v=seq.remove(0);
        if(v.equals("like (not like)") || v.equals("want (not want)")){
            if(neg)return null;
            neg=true;v=v.split(" ")[0];
        }
        boolean past=time.equals("past"),future=time.equals("tomorrow"),third=subject.equals("it");
        String tail=past || time.isEmpty()?"":" "+time;
        if(STATES.contains(v) && seq.isEmpty() && !question){
            String be=third?"is":subject.equals("I")?"am":"are";
            if(past)be=third || subject.equals("I")?"was":"were";
            if(future)be=neg?"will not be":"will be";
            else if(neg)be+=" not";
            return sentence(subject+" "+be+" "+v+tail);
        }
        if(!VERBS.contains(v) && !v.equals("want"))return null;
        String target="";
        if(!seq.isEmpty()){
            String noun=seq.get(0);
            if(v.equals("go") || v.equals("go to")){
                if(!PLACES.contains(noun))return null;
                target=(noun.equals("home")?" ":" to ")+place(noun);
            }else{
                if(!words("need","like","love","want","help","meet","learn","see","find","play","pay").contains(v))return null;
                String o=object(noun);
                if(o==null)return null;
                target=" "+o;
            }
        }else if(words("go to","like","love","want","find","meet").contains(v))return null;
        if(v.equals("go to"))v="go";
        if(question)return neg?null:"When "+(third?"does":"do")+" "+subject+" "+v+target+"?";
        if(future)v=(neg?"will not ":"will ")+v;
        else if(neg)v=(past?"did":third?"does":"do")+" not "+v;
        else if(past)v=PAST.getOrDefault(v,v+(v.endsWith("e")?"d":"ed"));
        else if(third)v+=words("go","finish").contains(v)?"es":"s";
        return sentence(subject+" "+v+target+tail);
    }
}
