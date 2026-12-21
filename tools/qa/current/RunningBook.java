package plan.sencly;

import com.google.gson.*;
import java.util.*;
import dev.ftb.mods.ftbquests.quest.*;
import dev.ftb.mods.ftbquests.quest.task.ItemTask;
import dev.ftb.mods.ftbquests.quest.reward.ItemReward;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
import plan.sencly.multiblock.MultiblockBlueprint;
import static plan.sencly.Fixture.*;

/** Compare what FTB actually constructed with the intended IDs and server data. */
final class RunningBook {
    static String id(long value){return String.format(Locale.ROOT,"%016X",value);}
    static String item(ItemStack stack){return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();}
    static List<String> inspect(BaseQuestFile book,Level level,JsonObject expected){
        var actual=new TreeSet<String>();
        var chapters=expected.getAsJsonObject("chapters");
        var goals=expected.getAsJsonObject("quests");
        require(book!=null&&book.getAllChapters().size()==chapters.size(),"FTB chapter count");
        int signed=0, required=0, awards=0, pages=0;
        for(var chapter:book.getAllChapters()){
            var c=id(chapter.getId());
            require(chapters.has(c),"chapter "+c);
            for(var q:chapter.getQuests()){
                String k=id(q.getId());
                require(actual.add(k)&&goals.has(k),"unmapped FTB goal "+k);
                var entry=goals.getAsJsonObject(k);
                require(entry.get("chapter").getAsString().equals(c),"wrong chapter "+k);
                require(entry.get("optional").getAsBoolean()==q.isOptional(),"optional flag "+k);
                if(!q.isOptional())required++;
                var parents=new TreeSet<String>();
                for(var p:entry.getAsJsonArray("parents"))parents.add(p.getAsString());
                var loaded=new TreeSet<String>();
                q.streamDependencies().forEach(p->loaded.add(id(p.getId())));
                require(loaded.equals(parents),"parents "+k+" "+loaded+" expected "+parents);
                require(q.getTasks().size()==1,"task count "+k);
                var task=q.getTasksAsList().getFirst();
                require(id(task.getId()).equals(entry.get("task").getAsString()),"task ID "+k);
                String rule=entry.get("proof").getAsString();
                String focus=entry.get("link").getAsString();
                var link=ResourceLocation.parse(focus);
                require(BuiltInRegistries.ITEM.getOptional(link).isPresent(),"item absent "+focus);
                if(rule.equals("-")){
                    require(q.isOptional()&&task instanceof ItemTask t&&!t.consumesResources()
                        &&item(t.getItemStack()).equals(focus),"unexpected inventory goal "+k);
                }else{
                    require(task instanceof DispatchTask,"missing server-verified task "+k+" "+task.getClass());
                    var tag=new CompoundTag();task.writeData(tag,level.registryAccess());
                    require(tag.getString("proof").equals(rule)&&tag.getString("focus").equals(focus),"receipt "+k);
                    var parsed=DispatchProof.read(rule);
                    require(!parsed.clauses().isEmpty()&&!parsed.complete(t->false,t->false),"proof parse "+k);
                    var targets=DispatchGuide.pages(level,link,parsed);
                    var orders=new HashSet<String>();
                    targets.forEach(page->page.recipes().forEach(h->orders.add(DispatchGuide.operation(h.id()))));
                    for(var choices:parsed.clauses())for(var option:choices){
                        if(option.startsWith("order_process_"))require(orders.contains(option),"no process jump "+option);
                        if(option.startsWith("operate_")){
                            String station=option.substring(8);
                            require(ProcessMachines.NAMES.contains(station)||Fabricator.STATIONS.contains(station),
                                "unknown controller "+option);
                        }
                    }
                    if(MultiblockBlueprint.byId(focus)!=null&&orders.isEmpty())
                        require(targets.getFirst().blueprint()!=null,"no structure jump "+focus);
                    pages+=orders.size();signed++;
                }
                var rewards=entry.getAsJsonObject("rewards");
                require(rewards.size()==q.getRewards().size(),"reward count "+k);
                for(var r:q.getRewards()){
                    var reward=rewards.getAsJsonArray(id(r.getId()));
                    require(reward!=null&&r instanceof ItemReward a&&a.getCount()==reward.get(1).getAsInt()
                        &&item(a.getItem()).equals(reward.get(0).getAsString()),"reward "+k+" "+id(r.getId()));
                    awards++;
                }
            }
        }
        require(actual.equals(goals.keySet()),"quest id set "+actual.size());
        pass("Loaded FTB book: "+actual.size()+" goals / "+required+" required / "+signed+" receipts / "+awards
            +" awards / "+pages+" direct process links");
        return List.copyOf(actual);
    }
}
