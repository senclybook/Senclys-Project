package plan.sencly;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.fluids.*;
import net.neoforged.neoforge.fluids.capability.templates.FluidHandlerItemStack;
import net.neoforged.neoforge.registries.*;

/** Sealed media have no placeable liquid block. Hand transfer uses a metered, reusable vessel. */
public final class ProcessFluids {
    private ProcessFluids(){}
    private static final DeferredRegister<FluidType> TYPES=DeferredRegister.create(NeoForgeRegistries.Keys.FLUID_TYPES,"sencly");
    private static final DeferredRegister<Fluid> FLUIDS=DeferredRegister.create(Registries.FLUID,"sencly");
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS=DeferredRegister.create(Registries.DATA_COMPONENT_TYPE,"sencly");
    static final Supplier<DataComponentType<SimpleFluidContent>> CONTENTS=COMPONENTS.register("medium",()->
            DataComponentType.<SimpleFluidContent>builder().persistent(SimpleFluidContent.CODEC)
                .networkSynchronized(SimpleFluidContent.STREAM_CODEC).build());
    private static final DeferredItem<Canister> DRUM=Sencly.ITEMS.registerItem("liquid_drum",p->new Canister(p,false));
    private static final DeferredItem<Canister> BOTTLE=Sencly.ITEMS.registerItem("gas_cylinder",p->new Canister(p,true));
    static final List<Medium> MEDIA=new ArrayList<>();
    static final class Medium{
        final int color;
        final boolean gas;
        final Supplier<FluidType> type;
        final Supplier<? extends Fluid> source,flowing;
        Medium(String id,int tint,boolean gaseous){
            gas=gaseous;color=tint|0xff000000;
            type=TYPES.register(id,()->new FluidType(FluidType.Properties.create().density(gas?-200:1050)
                .descriptionId("fluid.sencly."+id)){});
            source=FLUIDS.register(id,()->new BaseFlowingFluid.Source(properties()));
            flowing=FLUIDS.register("flowing_"+id,()->new BaseFlowingFluid.Flowing(properties()));
            MEDIA.add(this);
        }
        private BaseFlowingFluid.Properties properties(){return new BaseFlowingFluid.Properties(type,source,flowing);}
    }
    static void register(IEventBus bus){
        new Medium("crude_oil",0x51372b,false);
        new Medium("coal_tar",0x44324a,false);
        new Medium("light_fraction",0xffd785,false);
        new Medium("heavy_oil",0x704126,false);
        new Medium("sulfuric_solution",0xe8ed64,false);
        new Medium("distillate",0xffa144,false);
        new Medium("propellant",0x53bfe5,false);
        new Medium("spent_wash",0x878367,false);
        new Medium("nickel_solution",0x51ce9e,false);
        new Medium("copper_solution",0x36b3de,false);
        new Medium("silica_slurry",0xbfe4e7,false);
        new Medium("coolant",0x6488fd,false);
        new Medium("hot_coolant",0xfc6865,false);
        new Medium("hydrogen",0x9ddfff,true);
        new Medium("oxygen",0x748cf2,true);
        new Medium("sulfur_dioxide",0xe4a747,true);
        new Medium("sulfur_trioxide",0xefc756,true);
        new Medium("ethylene",0x82ebbd,true);
        new Medium("synthesis_gas",0xa897cc,true);
        new Medium("deuterium",0x93fff0,true);
        new Medium("helium",0xebadff,true);
        COMPONENTS.register(bus);TYPES.register(bus);FLUIDS.register(bus);
        bus.addListener((RegisterCapabilitiesEvent e)->e.registerItem(Capabilities.FluidHandler.ITEM,
            (stack,c)->new FluidHandlerItemStack(CONTENTS,stack,4000){
                @Override public boolean canFillFluidType(FluidStack fluid){
                    return !fluid.isEmpty()&&gas(fluid)==stack.is(BOTTLE.get());
                }
            },DRUM.get(),BOTTLE.get()));
    }
    public static boolean gas(FluidStack fluid){
        if(fluid.isEmpty())return false;
        return fluid.getFluidType().getDensity(fluid)<0;
    }
    public static ItemStack container(FluidStack fluid){
        var stack=new ItemStack(gas(fluid)?BOTTLE.get():DRUM.get());
        if(!fluid.isEmpty())stack.set(CONTENTS.get(),SimpleFluidContent.copyOf(fluid));
        return stack;
    }
    private static final class Canister extends Item {
        private final boolean gas;
        Canister(Properties props,boolean gas){super(props.stacksTo(1));this.gas=gas;}
        private FluidStack inside(ItemStack stack){var value=stack.get(CONTENTS.get());return value==null?FluidStack.EMPTY:value.copy();}
        @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> lines,TooltipFlag flag){
            var f=inside(stack);
            lines.add(Component.translatable(gas?"media.sencly.gas":"media.sencly.liquid"));
            if(!f.isEmpty())lines.add(Component.translatable("media.sencly.amount",f.getHoverName(),f.getAmount(),4000));
        }
        @Override public boolean isBarVisible(ItemStack s){return !inside(s).isEmpty();}
        @Override public int getBarWidth(ItemStack s){return Math.clamp(Math.ceilDiv(13*inside(s).getAmount(),4000),0,13);}
        @Override public int getBarColor(ItemStack s){return gas?0xa687ff:0x4ed9ef;}
    }
}
