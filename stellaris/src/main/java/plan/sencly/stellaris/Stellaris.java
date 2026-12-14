package plan.sencly.stellaris;

import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@Mod("sencly_stellaris")
public final class Stellaris {
    public Stellaris() {
        NeoForge.EVENT_BUS.addListener(this::register);
    }

    private void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("sencly_stellaris")
            .requires(source -> source.hasPermission(2))
            .then(Commands.literal("preview").executes(ctx -> show(ctx.getSource(), false)))
            .then(Commands.literal("init").executes(ctx -> show(ctx.getSource(), true))));
    }

    private int show(CommandSourceStack source, boolean init) {
        StarterGalaxy.SystemPlan plan;
        try {
            plan = GalaxyData.lookup(source.getServer(), init).orElse(null);
        } catch (IllegalStateException ex) {
            source.sendFailure(Component.literal("星系数据不可读或不兼容，已停止。请检查存档备份。"));
            return 0;
        }
        if (plan == null) {
            source.sendFailure(Component.literal("此存档尚无星系规划。使用 /sencly_stellaris init 初始化。"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("初始恒星系规划（不修改地形，非实际矿量）"), false);
        for (var body : plan.bodies()) {
            var resources = body.sites().stream().map(s -> s.material() + "×" + s.units())
                .collect(Collectors.joining("、"));
            source.sendSuccess(() -> Component.literal(body.label() + " [" + body.id() + "] 轨道 "
                + body.orbit() + "，方位 " + body.angle() + "°：" + resources), false);
        }
        return 1;
    }
}
