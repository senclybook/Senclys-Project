package plan.sencly;

import plan.sencly.multiblock.MultiblockHost;
import com.mojang.brigadier.arguments.BoolArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.capabilities.Capabilities;

final class GridPanel {
    static void register(){
        NeoForge.EVENT_BUS.addListener(GridPanel::interact);
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event)->event.getDispatcher().register(
            Commands.literal("sencly").then(Commands.literal("factory").requires(s->s.hasPermission(2))
            .then(Commands.literal("service").then(Commands.argument("enabled",BoolArgumentType.bool()).executes(ctx->{
                var s=GridSettings.get(ctx.getSource().getLevel());s.service=BoolArgumentType.getBool(ctx,"enabled");s.setDirty();
                ctx.getSource().sendSuccess(()->Component.translatable("plant.sencly.service",s.service),true);
                return 1;
            }))))));
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event)->event.getDispatcher().register(
            Commands.literal("sencly").then(Commands.literal("grid").requires(s->s.hasPermission(2))
            .then(Commands.literal("severe").then(Commands.argument("enabled",BoolArgumentType.bool()).executes(ctx->{
                var s=GridSettings.get(ctx.getSource().getLevel());s.severe=BoolArgumentType.getBool(ctx,"enabled");s.setDirty();
                ctx.getSource().sendSuccess(()->Component.translatable("grid.sencly.severe",s.severe),true);
                return 1;
            }))))));
    }
    private static void interact(PlayerInteractEvent.RightClickBlock e) {
        if(e.isCanceled() || !(e.getEntity() instanceof ServerPlayer p))return;
        ItemStack held=e.getItemStack();
        var w=p.serverLevel();var pos=e.getPos();
        if(!p.isShiftKeyDown() && held.is(PowerGrid.CABLE_ITEM.get())
                && w.getBlockState(pos).getBlock() instanceof PowerGrid.Cable) {
            var line=GridRouter.network(w,pos);
            if(line!=null && line.blown && MultiblockHost.editAllowed(p,pos)) {
                repairFuse(w,pos,p,line);
                e.setCancellationResult(InteractionResult.SUCCESS);
                e.setCanceled(true);
            }
            return;
        }
        if(!held.is(Equipment.PROBE.get()))return;
        if(w.getBlockState(pos).getBlock() instanceof PowerGrid.Cable) show(w,pos,p);
        else if(p.isShiftKeyDown()&&MultiblockHost.editAllowed(p,pos)
            && w.getCapability(Capabilities.EnergyStorage.BLOCK,pos,e.getFace())!=null
            && !(w.getBlockEntity(pos) instanceof PowerGrid.Bank)) {
            var s=GridSettings.get(w);
            int value=(s.priority.getOrDefault(pos.asLong(),GridRouter.priority(w.getBlockEntity(pos)))+1)%3;
            s.priority.put(pos.asLong(),value);s.setDirty();
            p.displayClientMessage(Component.translatable("grid.sencly.priority",value+1),true);
        } else return;
        e.setCancellationResult(InteractionResult.SUCCESS);
        e.setCanceled(true);
    }
    private static void repairFuse(ServerLevel world,BlockPos pos,ServerPlayer player,GridRouter.Circuit line){
        var cfg=GridSettings.get(world);
        var replacement=new ItemStack(PowerGrid.CABLE_ITEM.get());
        if(!player.isCreative()&&!player.getInventory().contains(replacement)){
            player.displayClientMessage(Component.translatable("grid.sencly.fuse"),true);return;
        }
        var burnt=line.nodes.stream().filter(n->cfg.fuses.contains(n.asLong())).findFirst().orElse(null);
        if(burnt!=null&&MultiblockHost.editAllowed(player,burnt)) {
            if(!player.isCreative()) {
                int slot=player.getInventory().findSlotMatchingItem(replacement);
                if(slot<0)return;
                player.getInventory().removeItem(slot,1);
            }
            cfg.fuses.remove(burnt.asLong());cfg.setDirty();GridRouter.invalidate(world,pos);
            player.displayClientMessage(Component.translatable("grid.sencly.fixed"),true);
        }
    }
    static void show(ServerLevel world,BlockPos pos,ServerPlayer player){
        var line=GridRouter.network(world,pos);
        if(line==null)return;
        if(line.blown && player.isShiftKeyDown() && MultiblockHost.editAllowed(player,pos)){
            repairFuse(world,pos,player,line);
            return;
        }
        GridConsole.open(player,pos);
    }
}
