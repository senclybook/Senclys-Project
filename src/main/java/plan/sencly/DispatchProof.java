package plan.sencly;

import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/** The outer list requires all clauses. A clause accepts any of its alternatives. */
public record DispatchProof(List<List<String>> clauses){
    private static final Pattern KEY=Pattern.compile("(?:tech[.])?[a-z][a-z0-9_]{0,95}");
    public DispatchProof {
        clauses=clauses.stream().map(List::copyOf).toList();
    }
    public static DispatchProof read(String source){
        if(source.isBlank()||source.length()>256)return new DispatchProof(List.of());
        var result=new ArrayList<List<String>>();
        for(var clause:source.split("[+]",-1)){
            var choices=List.of(clause.split("[|]",-1));
            if(!choices.stream().allMatch(k->KEY.matcher(k).matches()))return new DispatchProof(List.of());
            result.add(choices);
        }
        return new DispatchProof(result);
    }
    public boolean complete(Predicate<String> events,Predicate<String> known){
        for(var clause:clauses){
            boolean ok=false;
            for(var key:clause){
                if(key.startsWith("tech.")?known.test(key.substring(5)):events.test(key)){ok=true;break;}
            }
            if(!ok)return false;
        }
        return !clauses.isEmpty();
    }
}
