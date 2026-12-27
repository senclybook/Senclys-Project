package plan.sencly;

import com.google.gson.JsonParser;
import dev.ftb.mods.ftblibrary.snbt.SNBT;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** No world or registries: check both the proof rules and every shipped task/tooltip pair. */
public final class DispatchRecognitionTest {
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
    private static void product(String rule,String item){
        var proof=DispatchProof.read(rule);
        String event=proof.inventoryEvent(item);
        check(event.equals(rule)&&proof.complete(event::equals,k->false),"missing product "+rule+" "+item);
        check(proof.hintKey(item).equals("quest.sencly.hint.item"),"item hint "+item);
    }
    private static void strict(String rule,String icon){
        var proof=DispatchProof.read(rule);
        check(proof.inventoryEvent(icon).isEmpty(),"item bypass "+rule+" "+icon);
        check(!proof.hintKey(icon).equals("quest.sencly.hint.item"),"misleading hint "+rule);
    }
    public static void main(String[] args)throws Exception{
        product("smelted","minecraft:iron_ingot");
        product("servo_motor","sencly:servo_motor");
        product("orbital_thruster","sencly_stellaris:orbital_thruster");
        for(String sample:List.of("power","material","fabrication","routing","orbital","deep_space"))
            product(sample+"_data","sencly:"+sample+"_data");
        strict("smelted","sencly:smelter");
        strict("smelted","minecraft:iron_nugget");
        strict("processor","other:processor");
        strict("circuit","sencly:processor");
        strict("titanium_alloy","sencly:titanium_alloy");
        strict("order_process_polymerization","sencly:polyethylene");
        strict("sample_return","sencly_stellaris:raw_titanium");
        strict("sample_stored|titanium_alloy","sencly_stellaris:titanium_alloy");
        strict("ground_test+starship","sencly_stellaris:starship");
        strict("tech.artificial_star+artificial_star_core","sencly:artificial_star_core");
        for(String rule:List.of("","tech.energy","power_data|","power_data+","power_data|material_data",
                "power_data+survey","ground_test","orbit_departure","alien_landing","second_system",
                "neutron_system","star_reactor","orbital_grid","stellar_delivery","standing_order",
                "research_tower","survey","drone_handover","short_haul","unknown_future_action")){
            strict(rule,"sencly:power_data");
            strict(rule,"sencly:"+rule);
        }
        // The ledger still accepts both real sample routes, and requires all three finale events.
        var stored=DispatchProof.read("sample_stored|titanium_alloy");
        for(String fact:List.of("sample_stored","titanium_alloy"))
            check(stored.complete(fact::equals,k->false),"lost sample route "+fact);
        var end=DispatchProof.read("star_reactor+orbital_grid+stellar_delivery");
        var facts=Set.of("star_reactor","orbital_grid","stellar_delivery");
        check(end.complete(facts::contains,k->false),"lost finale");
        for(String absent:facts)check(!end.complete(k->!absent.equals(k),k->true),"skipped "+absent);
        book();
    }
    private static void book()throws Exception{
        var lang=JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/sencly/lang/zh_cn.json")))
            .getAsJsonObject();
        int products=0,actions=0;
        try(var files=Files.list(Path.of("config/ftbquests/quests/chapters"))){
            for(Path file:files.filter(p->p.toString().endsWith(".snbt")).toList()){
                var chapter=SNBT.tryRead(file);
                check(chapter!=null,"cannot read "+file);
                for(var quest:chapter.getList("quests",Tag.TAG_COMPOUND)){
                    var task=((CompoundTag)quest).getList("tasks",Tag.TAG_COMPOUND).getCompound(0);
                    if(!task.getString("type").equals("sencly:dispatch"))continue;
                    String rule=task.getString("proof"),item=task.getString("focus");
                    var proof=DispatchProof.read(rule);
                    String key=proof.hintKey(item);
                    check(lang.has(key)&&lang.get(key).getAsString().startsWith("完成方式："),"missing "+key);
                    if(rule.equals("smelted")||item.endsWith(":"+rule)){
                        product(rule,item);
                        products++;
                    }else{
                        strict(rule,item);
                        actions++;
                    }
                }
            }
        }
        check(products>0&&actions>0,"no dispatch goals");
        System.out.println("Dispatch hints and rules: "+products+" products, "+actions+" actions");
    }
}
