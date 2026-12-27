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

/** Team milestones and non-consuming product goals share the same recipe link. */
public final class DispatchTask extends AbstractBooleanTask{
    private static TaskType type;
    private String rule="";
    private DispatchProof proof=DispatchProof.read("");
    private static final ResourceLocation DEFAULT_LINK=ResourceLocation.parse("sencly:terminal");
    private ResourceLocation link=DEFAULT_LINK;
    private String product="";
    private long minimum=1;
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
    @Override public boolean submitItemsOnInventoryChange(){return !product.isEmpty();}
    @Override public boolean canSubmit(TeamData data,ServerPlayer player){
        if(player==null||player.isSpectator()||!player.isAlive()||data.isLocked()||data.isCompleted(this)
                ||!data.canStartTasks(getQuest())||!checkTaskSequence(data))return false;
        var id=data.getTeamId();
        if(id==null||!id.equals(Research.teamId(player)))return false;
        var level=player.serverLevel();
        if(Research.proves(level,id,proof))return true;
        if(product.isEmpty())return false;
        // Read the server inventory, never the stack supplied by a click or a slot-change packet.
        var item=BuiltInRegistries.ITEM.getOptional(link);
        if(item.isEmpty()||player.getInventory().countItem(item.get())<minimum)return false;
        // AbstractBooleanTask publishes team progress once when canSubmit succeeds.
        return Research.record(level,id,product);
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
        String key=proof.hintKey(link.toString());
        if(net.minecraft.locale.Language.getInstance().has(key))
            lines.add(Component.translatable(key).withStyle(net.minecraft.ChatFormatting.GREEN));
        if(!product.isEmpty()&&minimum>1)
            lines.add(Component.translatable("quest.sencly.hint.quantity",minimum));
        if(net.neoforged.fml.ModList.get().isLoaded("jei"))DispatchJei.hints(lines,link,proof);
    }
    @Override public Optional<PositionedIngredient> getIngredient(Widget widget){return PositionedIngredient.of(focus(),widget);}
    private void configure(String rule,ResourceLocation item,long count){
        this.rule=rule;
        proof=DispatchProof.read(rule);
        link=item==null?DEFAULT_LINK:item;
        product=proof.inventoryEvent(link.toString());
        minimum=Math.max(1L,count);
    }
    @Override public void writeData(CompoundTag tag,HolderLookup.Provider registries){
        super.writeData(tag,registries);tag.putString("proof",rule);tag.putString("focus",link.toString());
        if(minimum>1)tag.putLong("count",minimum);
    }
    @Override public void readData(CompoundTag tag,HolderLookup.Provider registries){
        super.readData(tag,registries);
        configure(tag.getString("proof"),ResourceLocation.tryParse(tag.getString("focus")),tag.getLong("count"));
    }
    @Override public void writeNetData(RegistryFriendlyByteBuf b){
        super.writeNetData(b);b.writeUtf(rule,256);b.writeResourceLocation(link);b.writeVarLong(minimum);
    }
    @Override public void readNetData(RegistryFriendlyByteBuf b){
        super.readNetData(b);configure(b.readUtf(256),b.readResourceLocation(),b.readVarLong());
    }
}
