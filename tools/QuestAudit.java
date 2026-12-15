import java.nio.file.*;
import java.util.*;
import dev.ftb.mods.ftblibrary.snbt.SNBT;
import net.minecraft.nbt.*;
public class QuestAudit {
 static Set<String> ids=new HashSet<>();
 static Map<String,Set<String>> deps=new HashMap<>();
 static Map<String,CompoundTag> tasksById=new HashMap<>();
 static Map<String,Set<String>> requiredItems=new HashMap<>();
 static String id(int number){return "5200000000000"+String.format(Locale.ROOT,"%03d",number);}
 static String taskId(int number){return "5300000000000"+String.format(Locale.ROOT,"%03d",number);}
 static void item(int number,String expected,long count){
  var task=tasksById.get(taskId(number));
  must(task!=null&&task.getString("type").equals("item")&&task.getCompound("item").getString("id").equals(expected)
    &&task.getLong("count")==count&&!task.getBoolean("consume_items"),"wrong inventory gate "+taskId(number));
 }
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
  Path mirror=Path.of("config/ftbquests/quests");
  try(var files=Files.walk(base)){
   for(Path file:files.filter(Files::isRegularFile).toList()){
    Path duplicate=mirror.resolve(base.relativize(file));
    must(Files.isRegularFile(duplicate)&&Files.mismatch(file,duplicate)==-1,"quest mirror differs: "+file);
   }
  }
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
    var items=new HashSet<String>();
    requiredItems.put(id,items);
    for(Tag v:q.getList("tasks",10)){
     var t=(CompoundTag)v;tasksById.put(add(t),t);tasks++;
     if(t.getString("type").equals("item")) items.add(t.getCompound("item").getString("id"));
    }
    for(Tag v:q.getList("rewards",10)) add((CompoundTag)v);
   }
  }
  for(String id:deps.keySet())visit(id,new HashSet<>());
  var required=new HashSet<String>();
  var pending=new ArrayDeque<String>();
  pending.add("5200000000000605");
  while(!pending.isEmpty()){
   var id=pending.remove();
   if(required.add(id))pending.addAll(deps.get(id));
  }
  must(Collections.disjoint(required,Set.of(id(6),id(404),id(606))),"peaceful launch requires defense or warper");
  must(required.containsAll(Set.of(id(204),id(206),id(207),id(208),id(209),id(306),id(307),id(304),id(402),id(403),id(602),id(603),id(604))),"first-flight supply chain bypass");
  for(String quest:required) for(String item:requiredItems.get(quest)){
   if(item.startsWith("create:"))must(Set.of(id(4),id(11)).contains(quest),"late Create inventory gate: "+quest+" "+item);
   must(!item.contains("titanium")&&!item.contains("space_warper")&&!item.contains("star_core")
    &&!item.contains("blaze")&&!item.contains("nether")&&!item.contains("end_stone")&&!item.contains("ender"),"off-world/defense inventory gate: "+quest+" "+item);
  }
  item(204,"oritech:basic_generator_block",1);
  item(206,"oritech:electrum_ingot",4);
  item(207,"oritech:steel_ingot",4);
  item(208,"oritech:energy_pipe",6);
  item(209,"oritech:foundry_block",1);
  item(306,"oritech:pulverizer_block",1);
  item(307,"oritech:assembler_block",1);
  item(304,"oritech:small_copper_dust",3);
  item(402,"sencly:motor",8);
  item(403,"sencly:machine_frame",12);
  item(602,"sencly:circuit",8);
  item(603,"sencly:copper_wire",32);
  item(604,"sencly:processor",4);
  must(chapters==7&&eras==4&&deps.size()==76&&tasks==76,"counts");
  for(int[] edge:new int[][]{{105,1},{101,105},{19,3},{206,204},{207,204},{208,206},{304,306},{404,403},{601,403},{603,602},{604,603},{205,201},{305,302},{405,402},{508,507},{606,604}}) {
   var id="5200000000000"+String.format("%03d",edge[0]);
   must(deps.get(id).equals(Set.of("5200000000000"+String.format("%03d",edge[1]))),id);
  }
  must(deps.get(id(209)).equals(Set.of(id(206),id(207))),"foundry deps");
  must(deps.get(id(306)).equals(Set.of(id(208),id(209),id(303))),"pulverizer deps");
  must(deps.get(id(307)).equals(Set.of(id(208),id(209))),"electric assembler deps");
  must(deps.get(id(602)).equals(Set.of(id(601),id(307))),"era4 circuit deps");
  must(deps.get("6200000000000007").equals(Set.of("6200000000000002","6200000000000006",id(307))),"powered electronics gate");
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
  must(deps.get(id(605)).equals(Set.of(id(604))),"flight supplies must not require the reserved warper milestone");
  must(tasksById.get(taskId(606)).getString("type").equals("custom"),"warper milestone must stay unavailable until implemented");
  System.out.println("FTB Library OK: "+ids.size()+" unique IDs, "+chapters+" chapters, "+eras+" eras, "+tasks+" tasks; translations, quantities, positions and acyclic links OK");
 }
}
