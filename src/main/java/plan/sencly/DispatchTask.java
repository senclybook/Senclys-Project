package plan.sencly;

import dev.ftb.mods.ftblibrary.icon.Icon;
import dev.ftb.mods.ftblibrary.icon.ItemIcon;
import dev.ftb.mods.ftblibrary.ui.Button;
import dev.ftb.mods.ftblibrary.ui.Widget;
import dev.ftb.mods.ftblibrary.util.client.PositionedIngredient;
import dev.ftb.mods.ftbquests.FTBQuests;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.*;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import plan.sencly.research.Research;

/** A team receipt. The displayed stack is a recipe link only and is never submitted. */
public final class DispatchTask extends AbstractBooleanTask{
    private static TaskType type;
    private String rule="";
    private DispatchProof proof=DispatchProof.read("");
    private ResourceLocation link=ResourceLocation.parse("sencly:terminal");
    public static void register(IEventBus bus){
        bus.addListener((FMLCommonSetupEvent event)->event.enqueueWork(()->{
            type=TaskTypes.register(ResourceLocation.parse("sencly:dispatch"),DispatchTask::new,
                ()->ItemIcon.getItemIcon(Sencly.TERMINAL.get()))
                .setDisplayName(Component.translatable("task.sencly.dispatch"));
        }));
    }
    public DispatchTask(long id,Quest quest){super(id,quest);}
    @Override public TaskType getType(){return type;}
    @Override public int autoSubmitOnPlayerTick(){return 20;}
    @Override public boolean checkOnLogin(){return true;}
    @Override public boolean canSubmit(TeamData data,ServerPlayer player){
        if(player==null||player.isSpectator()||!player.isAlive()||data.isLocked()||data.isCompleted(this)
                ||!data.canStartTasks(getQuest())||!checkTaskSequence(data))return false;
        var id=data.getTeamId();
        return id!=null&&id.equals(Research.teamId(player))&&Research.proves(player.serverLevel(),id,proof);
    }
    private ItemStack focus(){return new ItemStack(BuiltInRegistries.ITEM.get(link));}
    @Override public Icon getAltIcon(){return ItemIcon.getItemIcon(focus());}
    @Override public Component getAltTitle(){return Component.translatable("task.sencly.view",focus().getHoverName());}
    @Override public void onButtonClicked(Button button,boolean canClick){
        if(net.neoforged.fml.ModList.get().isLoaded("jei")&&DispatchJei.open(link,proof))return;
        var helper=FTBQuests.getRecipeModHelper();
        if(helper.isRecipeModAvailable()&&!focus().isEmpty())helper.showRecipes(focus());
    }
    @Override public void addMouseOverText(dev.ftb.mods.ftblibrary.util.TooltipList lines,TeamData data){
        super.addMouseOverText(lines,data);
        if(net.neoforged.fml.ModList.get().isLoaded("jei"))DispatchJei.hints(lines,link,proof);
    }
    @Override public Optional<PositionedIngredient> getIngredient(Widget widget){return PositionedIngredient.of(focus(),widget);}
    @Override public void writeData(CompoundTag tag,HolderLookup.Provider registries){
        super.writeData(tag,registries);tag.putString("proof",rule);tag.putString("focus",link.toString());
    }
    @Override public void readData(CompoundTag tag,HolderLookup.Provider registries){
        super.readData(tag,registries);
        rule=tag.getString("proof");proof=DispatchProof.read(rule);
        var item=ResourceLocation.tryParse(tag.getString("focus"));
        if(item!=null)link=item;
    }
    @Override public void writeNetData(RegistryFriendlyByteBuf b){
        super.writeNetData(b);b.writeUtf(rule,256);b.writeResourceLocation(link);
    }
    @Override public void readNetData(RegistryFriendlyByteBuf b){
        super.readNetData(b);rule=b.readUtf(256);proof=DispatchProof.read(rule);link=b.readResourceLocation();
    }
}
