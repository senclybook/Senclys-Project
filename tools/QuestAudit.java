import java.nio.file.*;
import java.util.*;
import dev.ftb.mods.ftblibrary.snbt.SNBT;
import net.minecraft.nbt.*;
public class QuestAudit {
 static Set<String> ids=new HashSet<>();
 static Map<String,Set<String>> deps=new HashMap<>();
 static Map<String,CompoundTag> tasksById=new HashMap<>();
 static Map<String,Set<String>> requiredItems=new HashMap<>();
 static Set<String> optional=new HashSet<>(),hexagons=new HashSet<>(),chapterIds=new HashSet<>();
 static Map<String,String> owners=new HashMap<>();
 static Map<String,Map<String,Integer>> gifts=new HashMap<>();
 static Map<String,Set<String>> ancestors=new HashMap<>();
 static String w(int n){return "6200000000000"+String.format(Locale.ROOT,"%03d",n);}
 static String id(int number){return "5200000000000"+String.format(Locale.ROOT,"%03d",number);}
 static String taskId(int number){return "5300000000000"+String.format(Locale.ROOT,"%03d",number);}
 static void item(int number,String expected,long count){
  var task=tasksById.get(taskId(number));
  must(task!=null&&task.getString("type").equals("item")&&task.getCompound("item").getString("id").equals(expected)
    &&(task.contains("count")?task.getLong("count"):1)==count&&!task.getBoolean("consume_items"),"wrong inventory gate "+taskId(number));
 }
 static void must(boolean b,String msg){if(!b)throw new IllegalStateException(msg);}
 static String add(CompoundTag tag){
  String id=tag.getString("id");must(id.matches("[0-9A-F]{16}") && ids.add(id),"duplicate or invalid "+id);return id;
 }
 static Set<String> visit(String key,Set<String> path) {
  if(ancestors.containsKey(key))return ancestors.get(key);
  must(deps.containsKey(key)&&path.add(key),"invalid link "+key);
  var result=new HashSet<String>();
  for(String next:deps.get(key)){result.add(next);result.addAll(visit(next,path));}
  path.remove(key);
  ancestors.put(key,result);
  return result;
 }
 static void legacy(){
  // 722de3b used matching suffixes except for three prologue rewards.
  // Quests may move between chapters, but completion and claim keys must not move.
  for(int n=1;n<=6;n++)must(chapterIds.contains("510000000000000"+n),"lost chapter "+n);
  must(chapterIds.contains("6100000000000001"),"lost workshop");
  var original=new ArrayList<String>();
  int[] lengths={19,5,5,5,5,8,6};
  for(int i=0;i<lengths.length;i++)for(int j=1;j<=lengths[i];j++)original.add(id(100*i+j));
  for(int n=1;n<=17;n++)original.add(w(n));
  for(String q:original){
   String task=q.charAt(0)+"3"+q.substring(2);
   must(deps.containsKey(q)&&tasksById.containsKey(task)&&q.equals(owners.get(task)),"lost task binding "+q);
   int n=Integer.parseInt(q.substring(2));
   if(q.startsWith("5")&&Set.of(1,2,5,7,8,9,11,101,105).contains(n))continue;
   String suffix=q.startsWith("5")&&n>=102&&n<=104?id(n-1).substring(2):q.substring(2);
   String reward=q.charAt(0)+"4"+suffix;
   must(q.equals(owners.get(reward))&&!tasksById.containsKey(reward),"lost reward binding "+reward);
  }
 }
 static void noFreeGoals(){
  for(var entry:tasksById.entrySet()){
   var t=entry.getValue();
   if(!t.getString("type").equals("item"))continue;
   var q=owners.get(entry.getKey());
   var item=t.getCompound("item").getString("id");
   long count=t.contains("count")?t.getLong("count"):1;
   must(count>0&&!item.isEmpty()&&!t.getBoolean("consume_items"),"invalid inventory task "+q);
   // Recovery chest and field kit; include them even for parallel side quests.
   long available=Map.of("minecraft:redstone",2,"minecraft:coal",4,"sencly:wrench",1,
      "minecraft:bread",6,"minecraft:stone_axe",1).getOrDefault(item,0);
   // Parallel branches are claimable too; only this quest and its descendants are excluded.
   for(var giver:gifts.entrySet())if(!giver.getKey().equals(q)&&!ancestors.get(giver.getKey()).contains(q))
    available+=giver.getValue().getOrDefault(item,0);
   must(available<count,"free objective "+q+" "+item+" "+available+"/"+count);
  }
 }
 static Set<Path> files(Path root)throws Exception{
  try(var stream=Files.walk(root)){
   var result=new HashSet<Path>();
   stream.filter(Files::isRegularFile).forEach(p->result.add(root.relativize(p)));
   return result;
  }
 }
 public static void main(String[] args)throws Exception{
  Path base=Path.of("pack/config/ftbquests/quests");
  Path mirror=Path.of("config/ftbquests/quests");
  var paths=files(base);
  must(paths.equals(files(mirror)),"quest mirror file set differs");
  for(Path file:paths)must(Files.mismatch(base.resolve(file),mirror.resolve(file))==-1,"quest mirror differs: "+file);
  var settings=SNBT.tryRead(base.resolve("data.snbt"));
  must(settings.getString("progression_mode").equals("linear")&&!settings.getBoolean("default_consume_items"),"unsafe defaults");
  var lang=SNBT.tryRead(base.resolve("lang/zh_cn.snbt"));
  var group=add(SNBT.tryRead(base.resolve("chapter_groups.snbt")).getList("chapter_groups",10).getCompound(0));
  must(group.equals("5900000000000001"),"lost chapter group");
  int chapters=0,eras=0,tasks=0;
  for(Path f:Files.list(base.resolve("chapters")).toList()){
   var chapter=SNBT.tryRead(f);
   String cid=add(chapter); chapterIds.add(cid); chapters++;
   must(chapter.getString("default_quest_shape").equals("circle"),"wrong side marker "+cid);
   for(String field:List.of("title","chapter_subtitle"))must(!lang.getString("chapter."+cid+"."+field).isBlank(),cid+field);
   if(!chapter.getString("group").isEmpty()){must(chapter.getString("group").equals(group),cid);eras++;}
   var positions=new HashSet<String>();
   for(Tag raw:chapter.getList("quests",10)){
    var q=(CompoundTag)raw;String id=add(q);
    if(q.getBoolean("optional"))optional.add(id);
    if(q.getString("shape").equals("hexagon"))hexagons.add(id);
    else must(!q.contains("shape")||q.getString("shape").equals("circle"),"unknown marker "+id);
    must(positions.add(q.getDouble("x")+","+q.getDouble("y")),"overlap "+id);
    for(String s:List.of("title","quest_subtitle"))must(!lang.getString("quest."+id+"."+s).isBlank(),id+s);
    must(!lang.getList("quest."+id+".quest_desc",8).isEmpty(),"empty description "+id);
    Set<String> req=new HashSet<>();
    for(Tag v:q.getList("dependencies",8))req.add(v.getAsString());
    must(!q.contains("dependencies")||!req.isEmpty(),"empty or malformed dependencies "+id);
    must(!q.contains("min_required_dependencies")&&!q.contains("dependency_requirement"),"nonstandard gate "+id);
    deps.put(id,req);
    var items=new HashSet<String>();
    requiredItems.put(id,items);
    must(q.getList("tasks",10).size()==1,"one task per milestone "+id);
    for(Tag v:q.getList("tasks",10)){
     var t=(CompoundTag)v;tasksById.put(add(t),t);owners.put(t.getString("id"),id);tasks++;
     if(t.getString("type").equals("item")) items.add(t.getCompound("item").getString("id"));
    }
    for(Tag v:q.getList("rewards",10)){
     var r=(CompoundTag)v;
     owners.put(add(r),id);
     if(r.getString("type").equals("item")){
      var stack=r.getCompound("item");
      String key=stack.getString("id");
      int count=r.contains("count")?r.getInt("count"):stack.getInt("count");
      must(count>0&&count<=64&&key.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"),"invalid gift "+id);
      gifts.computeIfAbsent(id,k->new HashMap<>()).merge(key,count,Math::addExact);
     }else must(r.getString("type").equals("xp")&&r.getInt("xp")>0,"unknown reward "+id);
    }
   }
  }
  for(String id:deps.keySet())visit(id,new HashSet<>());
  legacy();
  var required=new HashSet<>(ancestors.get(id(605)));
  required.add(id(605));
  required.addAll(ancestors.get(id(808)));
  required.add(id(808));
  must(Collections.disjoint(required,Set.of(id(6),id(404),id(606))),"peaceful launch requires defense or warper");
  must(ancestors.get(id(605)).containsAll(Set.of(id(204),id(304),id(402),id(403),id(602),id(603),id(604))),"first-flight supply chain bypass");
  for(String quest:required) for(String item:requiredItems.get(quest)){
   if(item.startsWith("create:"))must(Set.of(id(4),w(1)).contains(quest),"late Create inventory gate: "+quest+" "+item);
   must(!item.contains("titanium")&&!item.contains("space_warper")&&!item.contains("star_core")
    &&!item.contains("blaze")&&!item.contains("nether")&&!item.contains("end_stone")&&!item.contains("ender"),"off-world/defense inventory gate: "+quest+" "+item);
  }
  item(204,"oritech:basic_generator_block",1);
  item(304,"oritech:small_copper_dust",3);
  item(402,"sencly:motor",8);
  item(403,"sencly:machine_frame",12);
  item(602,"sencly:circuit",8);
  item(603,"sencly:copper_wire",32);
  item(604,"sencly:processor",4);
  must(chapters==8&&eras==4&&deps.size()==78&&tasks==78,"counts");
  must(chapterIds.contains("5100000000000008"),"missing research chapter");
  must(deps.get(id(1)).isEmpty()&&tasksById.get(taskId(1)).getString("advancement").equals("sencly:salvage"),"entry gate");
  var spine=List.of(id(1),id(105),id(101),id(103),id(2),id(3),id(10),id(4),w(1),w(2),w(3),w(5),
    id(204),id(801),w(4),id(802),id(803),id(804),w(7),id(805),w(14),w(15),id(806),id(807),id(808));
  must(hexagons.equals(Set.copyOf(spine)),"main route marker mismatch");
  for(String key:deps.keySet())must(optional.contains(key)!=spine.contains(key),"wrong optional flag "+key);
  for(int i=1;i<spine.size();i++)must(deps.get(spine.get(i)).equals(Set.of(spine.get(i-1))),"broken main route "+spine.get(i));
  var motor=tasksById.get("6300000000000005");
  must(motor.getString("type").equals("item")&&motor.getCompound("item").getString("id").equals("sencly:motor")
    &&motor.getLong("count")==3&&!motor.getBoolean("consume_items"),"first generator needs three motors");
  var redstone=tasksById.get("6300000000000006");
  must(redstone.getCompound("item").getString("id").equals("minecraft:redstone")&&redstone.getLong("count")==4,
    "redstone starter bypass");
  must(tasksById.get(taskId(502)).getString("type").equals("checkmark"),"wrench starter bypass");
  item(801,"oritech:foundry_block",1);
  item(802,"oritech:assembler_block",1);
  item(803,"sencly:matrix_lab",1);
  item(804,"sencly:matrix_blue",8);
  item(805,"sencly:matrix_red",8);
  item(806,"sencly:crystal_lattice",1);
  item(807,"sencly:matrix_yellow",8);
  item(808,"sencly:jam_alarm",1);
  for(int[] edge:new int[][]{{105,1},{101,105},{19,3},{404,403},{601,403},{602,601},{603,602},{604,603},{205,201},{305,302},{405,402},{508,507},{606,604}}) {
   var id="5200000000000"+String.format("%03d",edge[0]);
   must(deps.get(id).equals(Set.of("5200000000000"+String.format("%03d",edge[1]))),id);
  }
  must(deps.get("6200000000000016").equals(Set.of("6200000000000005","6200000000000003")),"turbine deps");
  must(deps.get("6200000000000017").equals(Set.of("6200000000000016","6200000000000004","6200000000000001")),"container deps");
  must(deps.get(id(201)).equals(Set.of(id(204))),"era1 gate");
  noFreeGoals();
  must(gifts.size()==72&&ids.size()==241,"reward coverage");
  // Reject pre-station instructions even if both translation mirrors are rolled back.
  String intro=lang.getString("chapter.5100000000000008.chapter_subtitle");
  must(intro.contains("FTB") && intro.contains("个人强化") && !intro.contains("全服"),"research team scope");
  for(int n:new int[]{803,804,805,806,807,808}){
   String key="quest."+id(n)+".";
   String text=lang.getString(key+"quest_subtitle")+lang.getList(key+"quest_desc",8).getAsString();
   for(String stale:List.of("按回车","工作台一次出 4 个","装配器每批出 4 个","装配器做 8 个结构矩阵","世界研究","全服"))
    must(!text.contains(stale),"obsolete research instruction "+id(n)+": "+stale);
   if(n==803)must(text.contains("潜行右键")&&text.contains("制造")&&text.contains("研究"),"lab guide switch");
   if(n==804)must(text.contains("提交研究")&&text.contains("能量矩阵"),"lab guide blue");
   if(n==805)must(text.contains("结构矩阵")&&text.contains("制造"),"lab guide red");
   if(n==807)must(text.contains("精密工程")&&text.contains("制造"),"lab guide yellow");
  }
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
