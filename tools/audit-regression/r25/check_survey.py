from pathlib import Path
import argparse
import subprocess as sp
from tempfile import TemporaryDirectory

parser=argparse.ArgumentParser(description='Run the actual SurveyHud scan-control methods with deterministic client fixtures.')
parser.add_argument('project',nargs='?',type=Path,default=Path.cwd(),help='project root containing src/main/java')
parser.add_argument('--stock',action='store_true',help='confirm the documented stock failures')
args=parser.parse_args()

def check():
 s=(args.project/'src/main/java/plan/sencly/SurveyHud.java').read_text(encoding='utf8')
 code=s[s.index('    record Contact'):s.index('    private static void ping')]+'''
    static int sounds;
    static void ping(float a,float b){sounds++;}
    '''+s[s.index('    private static void clear()'):s.index('    @SubscribeEvent public static void exit')]+s[s.index('    @SubscribeEvent public static void input'):s.index('    // Use the actual world projection')]
 code=code.replace('net.minecraft.world.level.block.Block','Block').replace('net.minecraft.client.multiplayer.ClientLevel','ClientLevel').replace('net.minecraft.client.player.LocalPlayer','LocalPlayer').replace('@SubscribeEvent ','')
 code=code[:code.index('        // Losing focus releases')]+'    }\n'+code[code.index('    private static double distance'):]
 pre='''import java.util.*;
class SurveyHud {
 static class Matrix4f{}
 static class ClientTickEvent{static class Pre{}}
 static class Block {}
 static class Industry{
  static class Deposit extends Block { Deposit get(){return this;} }
  static Deposit IRON=new Deposit(),COPPER=new Deposit(),COAL=new Deposit(),REDSTONE=new Deposit(),TITANIUM=new Deposit();
 }
 record BlockPos(int getX,int getZ){ boolean closerToCenterThan(Object a,int r){return false;} }
 record State(Block getBlock){}
 record OreCell(int value){int left(int p,int t){return value;}}
 static class Production{static int client;static String number(int n){return ""+n;}}
 static class FieldKit{ static class Visor {int radius=64;} }
 static class EquipmentSlot{static int HEAD;}
 static class SenclyHooks{static boolean isCutsceneActive(){return false;}}
 static class LocalPlayer {boolean isAlive(){return true;} boolean isSpectator(){return false;} LocalPlayer getItemBySlot(int h){return this;} Object getItem(){return new FieldKit.Visor();} Object position(){return null;}}
 static class Minecraft {static Minecraft singleton=new Minecraft();static Minecraft getInstance(){return singleton;} LocalPlayer player=new LocalPlayer(); ClientLevel level=new ClientLevel(); Minecraft options=this;boolean hideGui;Object screen;}
 static class ClientLevel{
  boolean loaded=true; Block block=Industry.IRON; OreCell cell=new OreCell(1);
  ClientLevel dimension(){return this;} String location(){return "a";} int getGameTime(){return 0;}
  boolean hasChunkAt(BlockPos p){return loaded;}
  State getBlockState(BlockPos p){if(!loaded)throw new Error("chunk forced"); return new State(block);}
  Object getBlockEntity(BlockPos p){if(!loaded)throw new Error("chunk forced");return cell;}
 }
 record Hit(String kind,int remaining,BlockPos pos){}
 record Result(int sequence,String dimension,int radius,BlockPos origin,List<Hit> hits){}
 static class VisorScan{
  static Result latest;
  static final int MAX_HITS=5;
  static FieldKit.Visor equipped(LocalPlayer p){ return (FieldKit.Visor)p.getItem(); }
 }
'''
 post='''
 public static void main(String[]args){
  int failed=0;
  for(int r:new int[]{64,96}) for(String mode:List.of("removed","depleted","replaced","emptyBE","unloaded","normal","activeReplaced","newOwner")){
   clear(); var mc=Minecraft.singleton;mc.level=new ClientLevel();input(null);
   radius=r; origin=new BlockPos(0,0); age=0;pinged=replied=false;sounds=0;
   VisorScan.latest=new Result(++sequence,"a",r,origin,List.of(new Hit("iron",12,new BlockPos(r/2,0))));
   for(int i=0;i<15;i++) advance();
   if(!contacts.isEmpty()||sounds!=0)throw new Error("premature reveal");
   switch(mode){case "removed"->world.block=new Block();case "depleted"->world.cell=new OreCell(0);case "replaced"->world.block=Industry.COPPER;case "emptyBE"->world.cell=null;case "unloaded"->world.loaded=false;}
   advance();
   boolean bad=List.of("removed","depleted","replaced").contains(mode);
   boolean ok=contacts.size()==(bad?0:1)&&sounds==(bad?0:1);
   if(mode.equals("activeReplaced")){pinned=contacts.get(0);world.block=Industry.COAL;advance();ok=contacts.isEmpty()&&pinned==null;}
   if(mode.equals("newOwner")){mc.player=new LocalPlayer();ok=!visible(mc);input(null);ok=ok&&contacts.isEmpty()&&origin==null;}
   if(!ok){failed++;System.out.println("FAIL "+mode+" "+r);}
  }
  System.out.println("failed="+failed+" /16");
 }
}
'''
 with TemporaryDirectory() as directory:
  p=Path(directory)/'SurveyHud.java'
  p.write_text(pre+code+post,encoding='utf8')
  res=sp.run(['java','-Dfile.encoding=UTF-8',str(p)],text=True,capture_output=True)
  if res.returncode:
   raise RuntimeError(res.stdout+res.stderr)
 print(res.stdout,end='')
 expect='failed=10 /16' if args.stock else 'failed=0 /16'
 if expect not in res.stdout:
  raise AssertionError('Missing expected result: '+expect)

if __name__=='__main__':
 check()
