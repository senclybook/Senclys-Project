package plan.sencly.research;
import java.util.*;
import java.nio.file.*;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.server.level.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import com.mojang.authlib.GameProfile;
import dev.ftb.mods.ftbteams.data.TeamManagerImpl;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import plan.sencly.personal.PersonalTech;
import static plan.sencly.personal.PersonalTech.Track.DIG;
@EventBusSubscriber(modid="sencly")
public class SaveProbe {
 static void ck(boolean x,String msg){if(!x)throw new AssertionError(msg);}
 static ServerPlayer player(ServerLevel l,String name){
  var p=FakePlayerFactory.get(l,new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()),name));
  TeamManagerImpl.INSTANCE.playerLoggedIn(p,p.getUUID(),name);return p;
 }
 @SubscribeEvent public static void start(ServerStartedEvent e){
  if(!Boolean.getBoolean("sencly.saveProbe"))return;
  var s=e.getServer();
  if(!s.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"))return;
  try{
   boolean read=Boolean.getBoolean("sencly.saveResume");
   var m=TeamManagerImpl.INSTANCE;var f=ServerQuestFile.INSTANCE;
   var a=player(s.overworld(),"SaveOwner");var b=player(s.overworld(),"SaveMember");var c=player(s.overworld(),"SaveControl");
   if(!read){
    var party=m.createParty(a,"SaveParty").getRight();
    party.invite(a,List.of(b.getGameProfile()));party.join(b);
   }
   var key=Research.teamId(a);
   ck(key!=null&&key.equals(Research.teamId(b))&&!key.equals(Research.teamId(c))&&Research.teamId(c)!=null,"teams");
   var d=f.getOrCreateTeamData(key);var other=f.getOrCreateTeamData(Research.teamId(c));
   var root=f.getTask(0x5300000000000001L);var t=f.getTask(0x5300000000000105L);var r=f.getReward(0x5400000000000105L);
   var blue=BuiltInRegistries.ITEM.get(ResourceLocation.parse("sencly:matrix_blue"));
   var inv=a.getInventory();var check=Path.of("save-check.txt");
   if(!read){
    ck(!Research.isTreeUnlocked(a)&&!d.isCompleted(root),"fresh");
    inv.add(new ItemStack(blue,12));ck(Research.hasBlueMatrix(a)&&Research.unlockTree(a,false),"tree");
    ck(Research.research(a,"energy")&&inv.countItem(blue)==4,"energy");
    ck(PersonalTech.unlock(a,"dig_1")==1&&inv.countItem(blue)==0,"dig");
    d.markTaskCompleted(root);d.markTaskCompleted(t);
    d.claimReward(a,r,false);ck(inv.countItem(Items.OAK_PLANKS)==4,"grant");
   }
   for(var p:List.of(a,b))ck(Research.isTreeUnlocked(p)&&Research.isUnlocked(p,"energy")&&PersonalTech.rank(p,DIG)==1,"knowledge");
   ck(!Research.isTreeUnlocked(c)&&!Research.isUnlocked(c,"energy")&&PersonalTech.rank(c,DIG)==0&&!other.isCompleted(t),"isolation");
   ck(d.isCompleted(root)&&d.isCompleted(t)&&d.isRewardClaimed(a.getUUID(),r),"quest");
   String marker=key+" "+d.getRewardClaimTime(a.getUUID(),r).orElseThrow().getTime();
   if(read){
    ck(marker.equals(Files.readString(check)),"uuid or claim timestamp");
    inv.add(new ItemStack(blue,12));ck(!Research.research(a,"energy")&&PersonalTech.unlock(a,"dig_1")==0&&inv.countItem(blue)==12,"repeat payment");
    d.claimReward(a,r,false);ck(inv.countItem(Items.OAK_PLANKS)==0,"repeat grant");
   }else Files.writeString(check,marker);
   System.out.println("R34_SAVE_"+(read?"READ":"WRITE")+"_PASS "+marker);
  }catch(Throwable x){x.printStackTrace();System.out.println("R34_SAVE_FAIL "+x);}
 }
}
