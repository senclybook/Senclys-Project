import java.nio.file.*;
import java.util.*;
import dev.ftb.mods.ftblibrary.snbt.SNBT;
import net.minecraft.nbt.*;
import plan.sencly.DispatchProof;
import plan.sencly.research.ResearchTree;

/** Parse both copies with the same SNBT parser as FTB. Registry resolution is done at server start. */
public final class QuestAudit {
    private final Set<String> ids=new HashSet<>(),groups=new HashSet<>(),optional=new HashSet<>();
    private final Map<String,Set<String>> parents=new HashMap<>(),rewards=new HashMap<>();
    private final Map<String,String> tasks=new HashMap<>();
    private final Set<String> words=new TreeSet<>();
    private static void check(boolean b,String what){if(!b)throw new AssertionError(what);}
    private String unique(CompoundTag entry){
        String key=entry.getString("id");
        check(key.matches("[0-7][0-9A-F]{15}")&&ids.add(key),"duplicate or invalid id "+key);
        return key;
    }
    private static CompoundTag load(Path file)throws java.io.IOException{
        var doc=SNBT.tryRead(file);
        check(doc!=null&&!doc.isEmpty(),"empty "+file);
        return doc;
    }
    private void chapter(Path f)throws java.io.IOException{
        var c=load(f);
        String id=unique(c);
        check(groups.contains(c.getString("group")),"group "+f);
        check(f.getFileName().toString().equals(c.getString("filename")+".snbt"),"chapter path "+f);
        words.add("chapter."+id+".title");words.add("chapter."+id+".chapter_subtitle");
        var all=c.getList("quests",Tag.TAG_COMPOUND);
        check(!all.isEmpty(),"empty chapter "+f);
        for(var tag:all){
            var q=(CompoundTag)tag;
            String k=unique(q);
            for(String suffix:List.of(".title",".quest_subtitle",".quest_desc"))words.add("quest."+k+suffix);
            if(q.getBoolean("optional"))optional.add(k);
            var incoming=new HashSet<String>();
            for(var p:q.getList("dependencies",Tag.TAG_STRING))
                check(incoming.add(p.getAsString()),"repeated edge "+k);
            parents.put(k,incoming);
            var list=q.getList("tasks",Tag.TAG_COMPOUND);
            check(list.size()==1,"expect a single dispatch or optional item "+k);
            var task=list.getCompound(0);
            tasks.put(k,unique(task));
            String type=task.getString("type");
            if("sencly:dispatch".equals(type)){
                var proof=DispatchProof.read(task.getString("proof"));
                check(!proof.clauses().isEmpty()&&!task.getString("focus").isBlank(),"empty receipt "+k);
                for(var group:proof.clauses())for(var key:group)
                    if(key.startsWith("tech."))check(ResearchTree.NODES.containsKey(key.substring(5)),"tech "+key);
            }else{
                check("item".equals(type)&&optional.contains(k)&&!task.getBoolean("consume_items")
                    &&!task.getCompound("item").getString("id").isBlank(),"inventory gate "+k);
            }
            Set<String> gifts=new HashSet<>();
            for(var item:q.getList("rewards",Tag.TAG_COMPOUND)){
                var award=(CompoundTag)item;
                gifts.add(unique(award));
                check("item".equals(award.getString("type"))&&!award.getCompound("item").getString("id").isBlank()
                    &&(!award.contains("count")||award.getInt("count")>0),"empty reward "+k);
            }
            rewards.put(k,gifts);
        }
    }
    private void language(Path path)throws java.io.IOException{
        var loc=load(path);
        for(var key:words) {
            if(key.endsWith(".quest_desc")){
                var lines=loc.getList(key,Tag.TAG_STRING);
                check(!lines.isEmpty()&&lines.stream().noneMatch(s->s.getAsString().isBlank()),path+" "+key);
            }else check(!loc.getString(key).isBlank(),path+" "+key);
        }
        var extra=new HashSet<>(loc.getAllKeys());extra.removeAll(words);
        check(extra.isEmpty(),"orphan translations "+extra.stream().limit(4).toList());
    }
    private void continuity(Path legacy) throws Exception {
        for(String line:Files.readAllLines(legacy).stream().skip(1).toList()){
            if(line.isBlank())continue;
            String[] a=line.split(",",-1);
            check(a[1].equals(tasks.get(a[0])),"task changed ownership "+a[0]);
            String old=a[a.length-1].strip();
            if(!old.isEmpty())for(String id:old.split(" "))
                check(rewards.get(a[0]).contains(id),"reward changed ownership "+id);
        }
    }
    private void walk(String k,Set<String> done,Set<String> visiting){
        if(done.contains(k))return;
        check(parents.containsKey(k)&&visiting.add(k),"cycle or missing dependency "+k);
        for(String p:parents.get(k)){
            check(optional.contains(k)||!optional.contains(p),"mandatory route contains optional task "+p);
            walk(p,done,visiting);
        }
        visiting.remove(k);done.add(k);
    }
    private void inspect(Path root,Path legacy)throws Exception{
        var settings=load(root.resolve("data.snbt"));
        check(!settings.getBoolean("default_consume_items")&&"linear".equals(settings.getString("progression_mode")),
              "FTB defaults");
        for(var g:load(root.resolve("chapter_groups.snbt")).getList("chapter_groups",Tag.TAG_COMPOUND)){
            String id=unique((CompoundTag)g);groups.add(id);words.add("chapter_group."+id+".title");
        }
        try(var files=Files.list(root.resolve("chapters"))){
            for(Path file:files.filter(f->f.toString().endsWith(".snbt")).sorted().toList())chapter(file);
        }
        for(String lang:List.of("zh_cn","en_us"))language(root.resolve("lang/"+lang+".snbt"));
        var done=new HashSet<String>();
        for(String k:parents.keySet())walk(k,done,new HashSet<>());
        continuity(legacy);
        System.out.printf("%s  %d quests  %d required  %d localized keys per language%n",root,tasks.size(),
                tasks.size()-optional.size(),words.size());
    }
    public static void main(String[] args)throws Exception{
        for(String root:args)new QuestAudit().inspect(Path.of(root),Path.of("docs/data/quests-9640e10.csv"));
    }
}
