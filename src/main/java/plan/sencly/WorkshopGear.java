package plan.sencly;

import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.ArmorItem.Type;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.*;

/** The EVA shell and flight harness are separate upgrades. Neither is required to retrieve the first sample. */
public final class WorkshopGear {
    private WorkshopGear(){}
    private static final DeferredRegister<ArmorMaterial> MATERIALS=DeferredRegister.create(Registries.ARMOR_MATERIAL,"sencly");
    private static final DeferredHolder<ArmorMaterial,ArmorMaterial> EVA=MATERIALS.register("eva",()->
        new ArmorMaterial(Map.of(Type.HELMET,3,Type.CHESTPLATE,8,Type.LEGGINGS,6,Type.BOOTS,3,Type.BODY,8),
            12,SoundEvents.ARMOR_EQUIP_IRON,()->Ingredient.of(ProductionParts.item("service_kit")),
            List.of(new ArmorMaterial.Layer(ResourceLocation.parse("sencly:eva"))),2F,.05F));
    static final DeferredItem<Shell> HELMET=shell("eva_helmet",Type.HELMET);
    static final DeferredItem<Shell> CHEST=shell("eva_chest",Type.CHESTPLATE);
    static final DeferredItem<Shell> VECTOR_JETPACK=shell("vector_jetpack",Type.CHESTPLATE);
    static final DeferredItem<Shell> LEGS=shell("eva_legs",Type.LEGGINGS);
    static final DeferredItem<Shell> BOOTS=shell("eva_boots",Type.BOOTS);
    static final int RIG_CAPACITY=24000;
    static final int RIG_COST=60;
    static final int VECTOR_CAPACITY=120000;
    static final int VECTOR_COST=35;
    static final int VECTOR_HOVER_COST=10;

    private static DeferredItem<Shell> shell(String id,Type type){
        return Sencly.ITEMS.registerItem(id,p->new Shell(p,type,id));
    }
    static void register(IEventBus bus){
        MATERIALS.register(bus);
        bus.addListener((RegisterCapabilitiesEvent event)->event.registerItem(Capabilities.EnergyStorage.ITEM,
            (stack,ctx)->new FieldKit.Battery(stack),CHEST.get(),VECTOR_JETPACK.get()));
        NeoForge.EVENT_BUS.addListener(WorkshopGear::fall);
        NeoForge.EVENT_BUS.addListener(WorkshopGear::heat);
        NeoForge.EVENT_BUS.addListener(WorkshopGear::hold);
    }
    public static boolean insulated(Player p){return p.getItemBySlot(EquipmentSlot.LEGS).is(LEGS.get());}
    public static boolean sealed(Player p){
        var chest=p.getItemBySlot(EquipmentSlot.CHEST);
        return insulated(p)&&gripping(p)&&p.getItemBySlot(EquipmentSlot.HEAD).is(HELMET.get())
            &&(chest.is(CHEST.get())||chest.is(VECTOR_JETPACK.get()));
    }
    public static boolean gripping(Player p){return p.getItemBySlot(EquipmentSlot.FEET).is(BOOTS.get());}
    private static void fall(LivingFallEvent event){
        if(event.getEntity() instanceof Player p&&gripping(p)){
            event.setDistance(Math.max(0,(event.getDistance()-5)*.6f));
        }
    }
    private static void heat(LivingIncomingDamageEvent event){
        if(event.getEntity() instanceof Player p&&event.getSource().is(DamageTypeTags.IS_FIRE)&&insulated(p)){
            event.setAmount(event.getAmount()*(sealed(p)?.25f:.6f));
        }
    }
    private static void hold(PlayerTickEvent.Post event){
        var p=event.getEntity();
        if(!p.isShiftKeyDown()||!p.onGround()||p.isPassenger()||!gripping(p))return;
        var v=p.getDeltaMovement();
        if(v.horizontalDistanceSqr()>.00001)p.setDeltaMovement(v.x*.3,v.y,v.z*.3);
    }
    // A repair or transfer of charge, enchantments or a name must have a single owner.
    static boolean individual(ProcessRecipe recipe){
        return recipe.station().equals("service_hangar") && (service(recipe)
            ||recipe.inputs().stream().anyMatch(s->s.getMaxStackSize()==1));
    }
    static boolean service(ProcessRecipe recipe){
        return ProcessSeries.source(recipe.station()).equals("equipment_bench")&&recipe.inputs().size()==2&&recipe.products().size()==1
            &&recipe.inputs().getFirst().is(recipe.products().getFirst().getItem())
            &&recipe.inputs().get(1).is(ProductionParts.item("service_kit"));
    }
    static boolean wornOut(ItemStack stack){
        return stack.isDamageableItem()&&stack.getDamageValue()>=stack.getMaxDamage()-1;
    }
    static void wear(ItemStack stack,Player operator){
        if(!operator.isCreative()&&stack.isDamageableItem()&&!wornOut(stack))
            stack.setDamageValue(stack.getDamageValue()+1);
    }
    static void condition(ItemStack stack,List<Component> tips){
        tips.add(Component.translatable("gear.sencly.service",Math.max(0,stack.getMaxDamage()-1-stack.getDamageValue()),
            stack.getMaxDamage()-1).withStyle(wornOut(stack)?net.minecraft.ChatFormatting.RED:net.minecraft.ChatFormatting.GRAY));
    }
    static ItemStack upgrade(ProcessRecipe job,ItemStack product,List<ItemStack> used){
        if(!ProcessSeries.source(job.station()).equals("equipment_bench")||used.isEmpty())return product;
        var source=used.getFirst();
        if(service(job)){
            var repaired=source.copyWithCount(1);repaired.setDamageValue(0);return repaired;
        }
        boolean laser=product.getItem() instanceof FieldKit.Extractor&&source.getItem() instanceof FieldKit.Extractor;
        boolean rig=(product.is(CHEST.get())&&source.is(Jetpack.ITEM.get()))
            ||(product.is(VECTOR_JETPACK.get())&&(source.is(CHEST.get())||source.is(Jetpack.ITEM.get())));
        boolean lens=source.getItem() instanceof FieldKit.Visor&&product.getItem() instanceof FieldKit.Visor;
        if(!laser&&!rig&&!lens)return product;
        var next=product.copy();
        if(rig||laser){
            new FieldKit.Battery(next).set(new FieldKit.Battery(source).getEnergyStored());
            next.setDamageValue(Math.min(next.getMaxDamage()-1,source.getDamageValue()));
        }
        if(source.has(DataComponents.CUSTOM_NAME))next.set(DataComponents.CUSTOM_NAME,source.get(DataComponents.CUSTOM_NAME));
        if(source.has(DataComponents.ENCHANTMENTS))next.set(DataComponents.ENCHANTMENTS,source.get(DataComponents.ENCHANTMENTS));
        return next;
    }
    static final class Shell extends ArmorItem {
        final String id;
        Shell(Properties props,Type type,String id){super(EVA,type,props.durability(type.getDurability(48)));this.id=id;}
        private static boolean powered(ItemStack stack){return stack.is(CHEST.get())||stack.is(VECTOR_JETPACK.get());}
        @Override public boolean isBarVisible(ItemStack stack){
            return powered(stack)||super.isBarVisible(stack);
        }
        @Override public int getBarWidth(ItemStack stack){
            if(!powered(stack))return super.getBarWidth(stack);
            var battery=new FieldKit.Battery(stack);
            return Math.clamp(Math.round(13f*battery.getEnergyStored()/battery.getMaxEnergyStored()),0,13);
        }
        @Override public int getBarColor(ItemStack stack){
            if(!powered(stack))return super.getBarColor(stack);
            var battery=new FieldKit.Battery(stack);
            int low=stack.is(VECTOR_JETPACK.get())?Math.max(VECTOR_COST,VECTOR_CAPACITY/10):Math.max(RIG_COST,RIG_CAPACITY/10);
            return battery.getEnergyStored()<low?0xff7733:0x24f6dd;
        }
        @Override public void appendHoverText(ItemStack stack,TooltipContext ctx,List<Component> tips,TooltipFlag flag){
            super.appendHoverText(stack,ctx,tips,flag);
            if(stack.is(CHEST.get())){
                tips.add(Component.literal(new FieldKit.Battery(stack).getEnergyStored()+" / "+RIG_CAPACITY+" FE")
                    .withStyle(net.minecraft.ChatFormatting.AQUA));
                WorkshopGear.condition(stack,tips);
            }
            if(stack.is(VECTOR_JETPACK.get())){
                tips.add(Component.literal(new FieldKit.Battery(stack).getEnergyStored()+" / "+VECTOR_CAPACITY+" FE")
                    .withStyle(net.minecraft.ChatFormatting.AQUA));
                WorkshopGear.condition(stack,tips);
            }
            ItemHints.append(tips,id);
        }
    }
}
