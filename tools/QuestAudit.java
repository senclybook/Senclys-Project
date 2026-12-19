import java.nio.file.*;
import java.util.*;
import dev.ftb.mods.ftblibrary.snbt.SNBT;
import net.minecraft.nbt.*;

public class QuestAudit {
 static final String MAIN_GROUP = "5900000000000002";
 static final String TOPIC_GROUP = "5900000000000001";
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
  static String dysonId(int number){return "520000000000"+String.format(Locale.ROOT,"%04d",number);}
  static String dysonTaskId(int number){return "530000000000"+String.format(Locale.ROOT,"%04d",number);}
 static void item(int number,String expected,long count){
  item(taskId(number),expected,count);
 }
 static void item(String taskKey,String expected,long count){
  var task=tasksById.get(taskKey);
  must(task!=null&&task.getString("type").equals("item")&&task.getCompound("item").getString("id").equals(expected)
    &&(task.contains("count")?task.getLong("count"):1)==count&&!task.getBoolean("consume_items"),"wrong inventory gate "+taskKey);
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
  // Preserve every historical chapter, quest, task, and reward binding ID for save compatibility.
  for(int n=1;n<=6;n++)must(chapterIds.contains("510000000000000"+n),"lost chapter "+n);
  must(chapterIds.contains("5100000000000008"),"lost research chapter");
  must(chapterIds.contains("6100000000000001"),"lost workshop");
  var original=new ArrayList<String>();
  int[] lengths={19,5,5,5,5,8,6};
  for(int i=0;i<lengths.length;i++)for(int j=1;j<=lengths[i];j++)original.add(id(100*i+j));
  for(int n=1;n<=17;n++)original.add(w(n));
  for(int n=801;n<=808;n++)original.add(id(n));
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
   long available=Map.of("minecraft:redstone",2,"minecraft:coal",4,"sencly:wrench",1,
      "minecraft:bread",6,"minecraft:stone_axe",1).getOrDefault(item,0);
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
  var groupList=SNBT.tryRead(base.resolve("chapter_groups.snbt")).getList("chapter_groups",10);
  must(groupList.size()==2,"must have exactly 2 chapter groups (Mainline + Topics)");
  var groupIds=new HashSet<String>();
  for(Tag g:groupList) groupIds.add(add((CompoundTag)g));
  must(groupIds.equals(Set.of(MAIN_GROUP, TOPIC_GROUP)),"chapter groups must be Mainline + Topics");

  int chapters=0,mainChapters=0,topicChapters=0,tasks=0;
  for(Path f:Files.list(base.resolve("chapters")).toList()){
   var chapter=SNBT.tryRead(f);
   String cid=add(chapter); chapterIds.add(cid); chapters++;
   must(chapter.getString("default_quest_shape").equals("circle"),"wrong side marker "+cid);
   for(String field:List.of("title","chapter_subtitle"))must(!lang.getString("chapter."+cid+"."+field).isBlank(),cid+field);
   String grp=chapter.getString("group");
   must(groupIds.contains(grp),"ungrouped or unknown group in chapter "+cid);
   if(grp.equals(MAIN_GROUP)) mainChapters++; else topicChapters++;
   var positions=new HashSet<String>();
   for(Tag raw:chapter.getList("quests",10)){
    var q=(CompoundTag)raw;String id=add(q);
    if (id.equals(id(606))) must(!q.getBoolean("invisible"),"warper task must be visible");
    if(q.getBoolean("optional"))optional.add(id);
    if(grp.equals(TOPIC_GROUP)) must(q.getBoolean("optional"),"topic quest must be optional "+id);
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
  // Peaceful home-planet progression up to Jam Alarm (808), Star Chart (815), Orbital Thruster (816), and Ground Order (605)
  var homeRequired=new HashSet<>(ancestors.get(id(605)));
  homeRequired.add(id(605));
  homeRequired.addAll(ancestors.get(id(816)));
  homeRequired.add(id(816));
  must(Collections.disjoint(homeRequired,Set.of(id(6),id(404),id(606),id(817),id(818))),"home-planet launch requires defense, warper, or off-world titanium");
  must(ancestors.get(id(605)).containsAll(Set.of(id(204),id(304),id(402),id(403),id(602),id(603),id(604))),"first-flight supply chain bypass");
  for(String quest:homeRequired) for(String item:requiredItems.get(quest)){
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
  must(chapters==11&&mainChapters==6&&topicChapters==5&&deps.size()==150&&tasks==150,"counts: ch="+chapters+" main="+mainChapters+" topic="+topicChapters+" q="+deps.size());
  must(deps.get(id(1)).isEmpty()&&tasksById.get(taskId(1)).getString("advancement").equals("sencly:salvage"),"entry gate");

  // Linear matrix-to-matrix mainline up to Chapter 4 fork (814), plus dual-branch convergence to Interstellar Flight (816).
  var linearSpine=List.of(
    id(1),id(105),id(101),id(103),id(2),id(3),id(10),id(4),
    w(1),w(2),w(3),w(5),id(204),id(801),w(4),id(802),id(803),id(809),id(804),
    dysonId(1121),id(810),w(7),id(811),id(805),
    dysonId(1122),id(812),w(14),w(15),id(806),id(813),id(807),
    dysonId(1123),id(814));
  var fullMain=new LinkedHashSet<>(linearSpine);
  var dysonLine=new ArrayList<String>();
  for(int n=817;n<=822;n++)dysonLine.add(id(n));
  for(int n=1101;n<=1111;n++)dysonLine.add(dysonId(n));
  for(int n=1121;n<=1125;n++)dysonLine.add(dysonId(n));
  fullMain.addAll(List.of(id(808),id(815),id(816)));
  fullMain.addAll(dysonLine);
  must(hexagons.equals(fullMain),"main route marker mismatch: hex="+hexagons.size()+" expected="+fullMain.size());
  for(String key:deps.keySet())must(optional.contains(key)!=fullMain.contains(key),"wrong optional flag "+key);
  for(int i=1;i<linearSpine.size();i++)must(deps.get(linearSpine.get(i)).equals(Set.of(linearSpine.get(i-1))),"broken main route "+linearSpine.get(i));
  must(deps.get(id(808)).equals(Set.of(id(814))),"808 must branch from 814");
  must(deps.get(id(815)).equals(Set.of(id(814))),"815 must branch from 814");
  must(deps.get(id(816)).equals(Set.of(id(808),id(815))),"816 must converge 808 + 815");
  must(deps.get(id(817)).equals(Set.of(id(816))),"817 must follow 816");
  must(deps.get(id(818)).equals(Set.of(id(817))),"818 must follow 817");
  must(deps.get(id(819)).equals(Set.of(id(817))),"bulk sample must follow first titanium");
  must(deps.get(id(820)).equals(Set.of(id(818))),"PLS must follow titanium alloy");
  must(deps.get(id(821)).equals(Set.of(id(820))),"vessel must follow PLS");
  must(deps.get(id(822)).equals(Set.of(id(819),id(821))),"receipt must require both the sample and vessel");
  must(deps.get(dysonId(1101)).equals(Set.of(id(822))),"purple matrix must close chapter 4");
  must(deps.get(dysonId(1124)).equals(Set.of(dysonId(1101))),"green chapter must open with purple matrix");
  must(deps.get(dysonId(1103)).equals(Set.of(dysonId(1124))),"graviton lens must follow purple matrix checkpoint");
  must(deps.get(dysonId(1102)).equals(Set.of(dysonId(1103))),"green matrix must close chapter 5");
  must(deps.get(dysonId(1125)).equals(Set.of(dysonId(1102))),"white chapter must open with green matrix");
  must(deps.get(dysonId(1104)).equals(Set.of(dysonId(1125))),"solar sail must follow green matrix checkpoint");
  for(int n=1105;n<=1111;n++)must(deps.get(dysonId(n)).equals(Set.of(dysonId(n-1))),"white chapter mainline broken "+n);
  item(dysonTaskId(1121),"sencly:power_data",1);
  item(dysonTaskId(1122),"sencly:material_data",1);
  item(dysonTaskId(1123),"sencly:fabrication_data",1);
  item(dysonTaskId(1124),"sencly:routing_data",1);
  item(dysonTaskId(1125),"sencly:orbital_data",1);
  item(dysonTaskId(1101),"sencly:routing_data",4);
  item(dysonTaskId(1102),"sencly:orbital_data",4);
  item(dysonTaskId(1103),"sencly:graviton_lens",2);
  item(dysonTaskId(1104),"sencly:solar_sail",8);
  item(dysonTaskId(1105),"sencly:rail_ejector",1);
  item(dysonTaskId(1106),"sencly:ray_receiver",1);
  item(dysonTaskId(1107),"sencly:vertical_silo",1);
  item(dysonTaskId(1108),"sencly:antimatter",1);
  item(dysonTaskId(1109),"sencly:antimatter_fuel_rod",1);
  item(dysonTaskId(1110),"sencly:deep_space_data",1);
  item(dysonTaskId(1111),"sencly:artificial_star_core",1);

  var motor=tasksById.get("6300000000000005");
  must(motor.getString("type").equals("item")&&motor.getCompound("item").getString("id").equals("sencly:motor")
    &&motor.getLong("count")==3&&!motor.getBoolean("consume_items"),"first generator needs three motors");
  var redstone=tasksById.get("6300000000000006");
  must(redstone.getCompound("item").getString("id").equals("minecraft:redstone")&&redstone.getLong("count")==4,
    "redstone starter bypass");
  must(tasksById.get(taskId(502)).getString("type").equals("checkmark"),"wrench starter bypass");
  item(801,"oritech:foundry_block",1);
  item(802,"sencly:assembler",1);
  item("6300000000000010","sencly:terminal",1);
  item(803,"sencly:matrix_lab",1);
  item(804,"sencly:power_data",8);
  item(811,"sencly:energy_substrate",1);
  item(805,"sencly:material_data",8);
  item(806,"sencly:crystal_lattice",1);
  item(813,"sencly:structure_substrate",1);
  item(807,"sencly:fabrication_data",8);
  item(808,"sencly:jam_alarm",1);
  item(815,"sencly_stellaris:star_chart",1);
  item(816,"sencly_stellaris:orbital_thruster",1);
  item(817,"sencly_stellaris:raw_titanium",1);
  item(818,"sencly_stellaris:titanium_alloy",1);
  item(819,"sencly_stellaris:raw_titanium",16);
  item(820,"sencly:planetary_tower",1);
  item(821,"sencly:logistics_vessel",1);
  must(tasksById.get(taskId(822)).getString("type").equals("custom"),"receipt requires a real shipment");
  for(int n=819;n<=822;n++){
   must(owners.get(taskId(n)).equals(id(n)), "changed freight task binding "+n);
   must(owners.get("5400000000000"+n).equals(id(n)), "changed freight reward binding "+n);
  }
  item(902,"sencly:coal_generator",1);
  item(903,"sencly:power_pole",2);
  item(904,"sencly:wind_turbine",1);
  item(905,"sencly:energy_exchanger",1);
  item(906,"sencly:warehouse",1);
  item(907,"sencly:fluid_tank",1);
  item(908,"sencly:jetpack",1);
  item(911,"sencly_outpost:coil_round",16);
  item(912,"sencly_outpost:arc_sentry",1);
  must(tasksById.get(taskId(913)).getString("type").equals("advancement")
     && tasksById.get(taskId(913)).getString("advancement").equals("sencly_outpost:stormbreak"),"surge proof");
  for (int n=911;n<=913;n++) {
   must(deps.get(id(n)).equals(Set.of(id(n==911?6:n-1))) && !homeRequired.contains(id(n)), "optional defense "+n);
   must(owners.get(taskId(n)).equals(id(n)) && owners.get("5400000000000"+n).equals(id(n)), "defense IDs "+n);
  }

  for(int[] edge:new int[][]{{105,1},{101,105},{19,3},{404,403},{601,403},{602,601},{603,602},{604,603},{205,201},{305,302},{405,402},{508,507},{606,604},{901,4},{902,901},{903,902}}) {
   var qid="5200000000000"+String.format("%03d",edge[0]);
   must(deps.get(qid).equals(Set.of("5200000000000"+String.format("%03d",edge[1]))),qid);
  }
  must(deps.get("6200000000000016").equals(Set.of("6200000000000005","6200000000000003")),"turbine deps");
  must(deps.get("6200000000000017").equals(Set.of("6200000000000016","6200000000000004","6200000000000001")),"container deps");
  must(deps.get(id(201)).equals(Set.of(id(204))),"era1 gate");
  noFreeGoals();
  must(gifts.size()==79,"reward coverage");

  // Verify T-key tech tree & 2-group localization quality
  String intro=lang.getList("quest."+id(809)+".quest_desc",8).getAsString()+lang.getList("quest."+id(810)+".quest_desc",8).getAsString();
  must(intro.contains("FTB") && intro.contains("个人强化") && intro.contains("T") && !intro.contains("全服"),"team tech scope");
  for(int n:new int[]{803,804,805,806,807,808,809,810,812}){
   String key="quest."+id(n)+".";
   String text=lang.getString(key+"quest_subtitle")+lang.getList(key+"quest_desc",8).getAsString();
   for(String stale:List.of("按回车","工作台一次出 4 个","装配器每批出 4 个","装配器做 8 个制造样本","世界研究","全服"))
    must(!text.contains(stale),"obsolete research instruction "+id(n)+": "+stale);
   if(n==803)must(text.contains("潜行右键")&&text.contains("制造")&&text.contains("研究"),"lab guide switch");
   if(n==810)must(text.contains("提交研究")&&text.contains("材料样本")&&text.contains("T"),"energy research guide");
   if(n==812)must(text.contains("制造样本")&&text.contains("T"),"structure research guide");
   if(n==807)must(text.contains("精密机电")&&text.contains("制造")&&text.contains("T"),"yellow matrix guide");
   if(n==809)must(text.contains("T")&&text.contains("解锁新内容")&&text.contains("个人强化"),"tech tree unlock guide");
  }
  must(lang.getString("chapter.5100000000000005.title").contains("第一章 · 动力样本"),"ch1 title");
  must(lang.getString("chapter.5100000000000001.title").contains("第二章 · 材料样本"),"ch2 title");
  must(lang.getString("chapter.6100000000000001.title").contains("第三章 · 制造样本"),"ch3 title");
  must(lang.getString("chapter.5100000000000008.title").contains("第四章 · 调度样本"),"ch4 title");
  must(lang.getString("chapter.5100000000000011.title").contains("第五章 · 轨道样本"),"ch5 title");
  must(lang.getString("chapter.5100000000000010.title").contains("第六章 · 深空样本"),"ch6 title");
  must(lang.getString("chapter.5100000000000002.title").contains("专题一 · 发电"),"topic1 title");
  must(lang.getString("quest.5200000000000105.title").equals("先来张工作台"),"workbench title");
  must(lang.getString("quest.5200000000000019.title").equals("精炼站 Mk.I"),"refiner quest title");
  must(deps.get(id(605)).equals(Set.of(id(604))),"flight supplies must not require the optional warper milestone");
  item(606,"sencly:space_warper",1);
  System.out.println("FTB Library OK: "+ids.size()+" unique IDs, "+chapters+" chapters ("+mainChapters+" mainline + "+topicChapters+" topics), "+tasks+" tasks; translations, quantities, positions and acyclic links OK");
 }
}
