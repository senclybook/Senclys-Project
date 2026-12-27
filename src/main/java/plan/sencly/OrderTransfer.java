package plan.sencly;

import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.network.PacketDistributor;

/** A JEI transfer selects a single order, even for a shift-click. Inventory slots stay untouched. */
final class OrderTransfer {
    private OrderTransfer(){}

    static void register(IRecipeTransferRegistration registration){
        var helper=registration.getTransferHelper();
        ProcessJei.TYPES.forEach((station,type)->registration.addRecipeTransferHandler(
            new Pin<>(PlantMenu.class,ProcessMachines.MENU.get(),type,
                (menu,card)->station.equals(menu.station())&&station.equals(card.recipe().station())?card.id():null,
                PlantMenu::paid,helper),type));
        for(int i=0;i<Fabricator.STATIONS.size();i++){
            int station=i;
            var type=MatrixJei.worksType(station);
            registration.addRecipeTransferHandler(new Pin<>(WorksMenu.class,IndustrialWorks.MENU.get(),type,
                (menu,job)->menu.station()==station&&Fabricator.STATIONS.get(station).equals(job.station())?menu.key(job):null,
                WorksMenu::paid,helper),type);
        }
    }

    private record Pin<M extends AbstractContainerMenu,R>(Class<M> menuClass,MenuType<M> menuType,
            RecipeType<R> recipeType,BiFunction<M,R,ResourceLocation> lookup,Predicate<M> busy,
            IRecipeTransferHandlerHelper helper) implements IRecipeTransferHandler<M,R> {
        @Override public Class<M> getContainerClass(){return menuClass;}
        @Override public Optional<MenuType<M>> getMenuType(){return Optional.of(menuType);}
        @Override public RecipeType<R> getRecipeType(){return recipeType;}
        @Override public IRecipeTransferError transferRecipe(M menu,R recipe,IRecipeSlotsView slots,Player player,
                                                            boolean maxTransfer,boolean doTransfer){
            if(player==null||player.containerMenu!=menu||!player.isAlive()||player.isSpectator()||!player.mayBuild())
                return helper.createInternalError();
            var id=lookup.apply(menu,recipe);
            if(id==null)return helper.createInternalError();
            if(menu instanceof PlantMenu plant&&plant.val(21)>0)
                return helper.createUserErrorWithTooltip(Component.translatable("plant.sencly.finish"));
            if(busy.test(menu))return helper.createUserErrorWithTooltip(Component.translatable("plant.sencly.order_busy"));
            if(doTransfer)PacketDistributor.sendToServer(new OrderSelection(menu.containerId,id));
            return null;
        }
    }
}
