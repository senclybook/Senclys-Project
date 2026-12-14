import java.nio.file.*;
import java.util.*;
import dev.ftb.mods.ftblibrary.snbt.SNBT;
import net.minecraft.nbt.*;
public class QuestAudit {
 static Set<String> ids=new HashSet<>();
 static Map<String,Set<String>> deps=new HashMap<>();
 static void must(boolean b,String msg){if(!b)throw new IllegalStateException(msg);}
 static String add(CompoundTag tag){
  String id=tag.getString("id");must(id.matches("[0-9A-F]{16}") && ids.add(id),"duplicate or invalid "+id);return id;
 }
 static void visit(String key,Set<String> path) {
  must(deps.containsKey(key)&&path.add(key),"invalid link "+key);
  for(String next:deps.get(key))visit(next,path);
  path.remove(key);
 }
 public static void main(String[] args)throws Exception{
  Path base=Path.of("pack/config/ftbquests/quests");
  var lang=SNBT.tryRead(base.resolve("lang/zh_cn.snbt"));
  var group=SNBT.tryRead(base.resolve("chapter_groups.snbt")).getList("chapter_groups",10).getCompound(0).getString("id");
  int chapters=0,eras=0,tasks=0;
  for(Path f:Files.list(base.resolve("chapters")).toList()){
   var chapter=SNBT.tryRead(f);
   String cid=add(chapter); chapters++;
   must(lang.contains("chapter."+cid+".title"),cid);
   if(!chapter.getString("group").isEmpty()){must(chapter.getString("group").equals(group),cid);eras++;}
   var positions=new HashSet<String>();
   for(Tag raw:chapter.getList("quests",10)){
    var q=(CompoundTag)raw;String id=add(q);
    must(positions.add(q.getDouble("x")+","+q.getDouble("y")),"overlap "+id);
    for(String s:List.of("title","quest_subtitle","quest_desc"))must(lang.contains("quest."+id+"."+s),id+s);
    Set<String> req=new HashSet<>();
    for(Tag v:q.getList("dependencies",8))req.add(v.getAsString());
    deps.put(id,req);
    for(Tag v:q.getList("tasks",10)){
     var t=(CompoundTag)v;add(t);tasks++;
     if(id.startsWith("52000000000006")) {
      int n=Integer.parseInt(id.substring(14));
      if(n>=2&&n<=4) must(t.getLong("count")== (n==2?8:128)&&!t.getBoolean("consume_items"),id);
     }
    }
    for(Tag v:q.getList("rewards",10)) add((CompoundTag)v);
   }
  }
  for(String id:deps.keySet())visit(id,new HashSet<>());
  must(chapters==7&&eras==4&&deps.size()==70&&tasks==70,"counts");
  for(int[] edge:new int[][]{{105,1},{101,105},{19,3},{601,404},{602,601},{603,602},{604,603},{205,201},{305,302},{405,402},{508,507},{606,604}}) {
   var id="5200000000000"+String.format("%03d",edge[0]);
   must(deps.get(id).equals(Set.of("5200000000000"+String.format("%03d",edge[1]))),id);
  }
  must(deps.get("6200000000000014").equals(Set.of("6200000000000002","6200000000000007")),"micro crystal deps");
  must(deps.get("6200000000000015").equals(Set.of("6200000000000014","6200000000000007")),"processor deps");
  must(deps.get("6200000000000016").equals(Set.of("6200000000000005","6200000000000003")),"turbine deps");
  must(deps.get("6200000000000017").equals(Set.of("6200000000000016","6200000000000004","6200000000000001")),"container deps");
  must(deps.get("5200000000000201").equals(Set.of("5200000000000012","5200000000000015","5200000000000017","5200000000000018")),"era1 gate");
  must(lang.getString("chapter.5100000000000005.title").equals("序章 · 落地第一课"),"prologue title");
  must(lang.contains("chapter.5100000000000005.chapter_subtitle"),"prologue subtitle");
  must(lang.getString("quest.5200000000000105.title").equals("第一张工作台"),"workbench title");
  must(lang.getString("quest.5200000000000019.title").equals("精炼站 Mk.I"),"refiner quest title");
  must(lang.getString("quest.6200000000000014.title").equals("微晶元件"),"micro crystal title");
  must(lang.getString("quest.6200000000000015.title").equals("处理器"),"processor title");
  must(lang.getString("quest.6200000000000016.title").equals("电磁涡轮"),"turbine title");
  must(lang.getString("quest.6200000000000017.title").equals("粒子容器"),"container title");
  must(lang.getString("quest.5200000000000606.title").equals("空间翘曲器"),"warper title");
  must(deps.get("5200000000000605").equals(Set.of("5200000000000604","5200000000000606")),"warper joins final gate");
  System.out.println("FTB Library OK: "+ids.size()+" unique IDs, "+chapters+" chapters, "+eras+" eras, "+tasks+" tasks; translations, quantities, positions and acyclic links OK");
 }
}
