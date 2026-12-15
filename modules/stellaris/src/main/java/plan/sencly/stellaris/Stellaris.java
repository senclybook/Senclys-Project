package plan.sencly.stellaris;

import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import plan.sencly.Sencly;
import plan.sencly.research.Research;

@Mod("sencly_stellaris")
public final class Stellaris {
    public static final String TECH_SURVEY = "orbital_survey";
    public static final String TECH_FLIGHT = "interstellar_flight";
    public static final String TECH_TITANIUM = "titanium_metallurgy";

    public Stellaris(IEventBus bus) {
        StellarisItems.register(bus);
        NeoForge.EVENT_BUS.addListener(this::register);
    }

    public static boolean canSurvey(ServerPlayer player) {
        return Research.isUnlocked(player, TECH_SURVEY);
    }

    public static boolean canDepart(ServerPlayer player) {
        return Research.isUnlocked(player, TECH_FLIGHT);
    }

    public static boolean canProcessTitanium(ServerPlayer player) {
        return Research.isUnlocked(player, TECH_TITANIUM);
    }

    private void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("sencly_stellaris")
            .then(Commands.literal("preview").requires(source -> source.hasPermission(2))
                .executes(ctx -> showAdmin(ctx.getSource(), false)))
            .then(Commands.literal("init").requires(source -> source.hasPermission(2))
                .executes(ctx -> showAdmin(ctx.getSource(), true)))
            .then(Commands.literal("chart")
                .executes(ctx -> { showPlayerChart(ctx.getSource().getPlayerOrException()); return 1; }))
            .then(Commands.literal("flight")
                .executes(ctx -> { showFlightReadiness(ctx.getSource().getPlayerOrException()); return 1; })));
    }

    static void showPlayerChart(ServerPlayer player) {
        if (!canSurvey(player)) {
            Sencly.tell(player, "尚未解锁「恒星系勘测」科技。请先在矩阵研究站提交研究（蓝×16 红×12 黄×4）。");
            return;
        }
        StarterGalaxy.SystemPlan plan;
        try {
            plan = GalaxyData.lookup(player.server, true).orElse(null);
        } catch (IllegalStateException ex) {
            Sencly.tell(player, "星系数据不可读或不兼容，已停止。请检查存档备份。");
            return;
        }
        if (plan == null) return;
        StarterGalaxy.Planet first = plan.bodies().get(1);
        int titanium = first.sites().stream()
            .filter(s -> s.material() == StarterGalaxy.Resource.TITANIUM)
            .mapToInt(StarterGalaxy.Site::units).sum();
        Sencly.tell(player, "【恒星系星图】本存档随机恒星系已锁定，共 " + plan.bodies().size() + " 颗行星：");
        for (var body : plan.bodies()) {
            String tag = body.id().equals("home") ? "（当前母星）"
                : body.id().equals("first") ? "（隔壁首航星 · 钛储量保底 " + titanium + " · 免翘曲器直飞）"
                : "（外围行星 · 需后续远航科技）";
            Sencly.tell(player, "  · " + body.label() + " [" + body.id() + "] 轨道 " + body.orbit()
                + " · 方位 " + body.angle() + "° " + tag);
        }
        Sencly.tell(player, "科技状态：恒星系勘测 ✓ | 星际航行 " + (canDepart(player) ? "✓" : "✗")
            + " | 异星钛冶金 " + (canProcessTitanium(player) ? "✓" : "✗"));
    }

    static void showFlightReadiness(ServerPlayer player) {
        if (!canDepart(player)) {
            Sencly.tell(player, "尚未解锁「星际航行」科技，禁止离开母星。请先完成「精密工程」与「恒星系勘测」，再在矩阵研究站提交「星际航行」（蓝×24 红×16 黄×12）。");
            return;
        }
        StarterGalaxy.SystemPlan plan;
        try {
            plan = GalaxyData.lookup(player.server, true).orElse(null);
        } catch (IllegalStateException ex) {
            Sencly.tell(player, "星系数据不可读或不兼容，已停止。");
            return;
        }
        if (plan == null) return;
        StarterGalaxy.Planet first = plan.bodies().get(1);
        boolean routeOk = plan.canFlyBeforeWarp("home", "first");
        boolean hasThruster = player.getInventory().countItem(StellarisItems.ORBITAL_THRUSTER.get()) > 0;
        boolean titaniumTech = canProcessTitanium(player);
        Sencly.tell(player, "【离母星航行检核】目标隔壁星：" + first.label() + "（轨道 " + first.orbit() + "，直飞航线 "
            + (routeOk ? "可用" : "不可用") + "）");
        Sencly.tell(player, "  1. 队伍科技「星际航行」：✓ 已获离母星许可");
        Sencly.tell(player, "  2. 星际推进模块：" + (hasThruster ? "✓ 已备齐" : "✗ 请按 R 合成 sencly_stellaris:orbital_thruster"));
        Sencly.tell(player, "  3. 队伍科技「异星钛冶金」：" + (titaniumTech ? "✓ 已解锁钛合金板加工链" : "○ 推荐在出发前或抵达后解锁，以提炼隔壁星钛矿"));
    }

    private int showAdmin(CommandSourceStack source, boolean init) {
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
