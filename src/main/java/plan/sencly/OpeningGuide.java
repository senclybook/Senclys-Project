package plan.sencly;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.*;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import static plan.sencly.Words.tr;

/** A shared physical book, rendered by the reader in the local language. */
final class OpeningGuide{
    private OpeningGuide(){}
    static final List<String> PAGES=List.of("field","mine","line","order","workshop","study","power",
        "build","metal","liquid","chemistry","electronics","gear","yard","chart","landing","return",
        "ports","tickets","defense","orbit","beam","finish","help");
    private static final int PER_INDEX=8;
    private static final int INDEXES=(PAGES.size()+PER_INDEX-1)/PER_INDEX;
    private static MutableComponent link(MutableComponent label,int page){
        return label.withStyle(style->style.withColor(ChatFormatting.DARK_AQUA).withUnderlined(true)
            .withClickEvent(new ClickEvent(ClickEvent.Action.CHANGE_PAGE,Integer.toString(page))));
    }
    private static MutableComponent title(int i){return tr("manual."+PAGES.get(i)+".title");}
    static ItemStack create(){
        var book=new ItemStack(Items.WRITTEN_BOOK);
        var pages=new ArrayList<Filterable<Component>>();
        for(int index=0;index<INDEXES;index++){
            var page=tr("manual.index",index+1,INDEXES).withStyle(ChatFormatting.DARK_BLUE).append("\n\n");
            for(int i=index*PER_INDEX;i<Math.min(PAGES.size(),(index+1)*PER_INDEX);i++)
                page.append(link(Component.literal((i+1)+"  ").append(title(i)),INDEXES+1+i)).append("\n");
            pages.add(Filterable.passThrough(page));
        }
        for(int i=0;i<PAGES.size();i++){
            var page=Component.empty().append(link(tr("manual.back",i+1),i/PER_INDEX+1)).append("\n")
                .append(title(i).withStyle(ChatFormatting.DARK_BLUE)).append("\n\n")
                .append(tr("manual."+PAGES.get(i)+".body"));
            pages.add(Filterable.passThrough(page));
        }
        book.set(DataComponents.WRITTEN_BOOK_CONTENT,new WrittenBookContent(
            Filterable.passThrough("Sencly's Project"),"Sencly",0,pages,true));
        book.set(DataComponents.ITEM_NAME,tr("manual.name"));
        return book;
    }
}
