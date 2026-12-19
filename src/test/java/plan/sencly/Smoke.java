package plan.sencly;

import java.nio.file.Files;
import java.nio.file.Path;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import plan.sencly.arrival.Opening;
import plan.sencly.arrival.OpeningCue;
import plan.sencly.arrival.Wreck;
import plan.sencly.outpost.OutpostService;
import plan.sencly.outpost.Raid;

@EventBusSubscriber(modid="sencly")
public final class Smoke {
    private static final int QUEST_CHAPTERS=11, QUEST_COUNT=150;
    static boolean launched;
    static volatile boolean done;
    static volatile int tick, arrivalTicks;
    static boolean wreckShot;
    static BlockPos spawn;
    static boolean captured, beltCapture, foundryCapture;
    static BlockPos foundry, sorting;
    static int straightStart,rightStart;
    static int questTicks,frameIndex,arrived;
    static volatile boolean introDone;
    static long firstFrame, lastFrame;
    static volatile boolean waitingOnFilm;
    static int beltFrames;
    static boolean liveMotion,probe,release,scanned,wheel,pinShown,dockShot;
    static final BlockPos testNode=new BlockPos(8,119,7);
    static int oreBefore;
    static int menuWait;
    static volatile int session;
    static volatile BlockPos serverWreck;
    static BlockPos firstWreck;
    static boolean aerial;
    static void changeWorld(Minecraft mc) {
        mc.level.disconnect();
        mc.disconnect(new TitleScreen());
        mc.setScreen(new TitleScreen());
        launched=false; session++; arrived=0; frameIndex=0; firstFrame=lastFrame=0; aerial=false; serverWreck=null;
    }
    static volatile boolean requestsBook;
    static BlockPos line, bus;
    static int baseline, oreAtStart;
    static String screen;
    static BlockPos home,front;
    static final StringBuilder results=new StringBuilder();
    static void check(boolean valid,String label) {
        if(!valid) throw new AssertionError(label);
        System.out.println("[SMOKE] PASS "+label);
        results.append(label).append("\n");
    }

    static boolean industrialCapture;
    static BlockPos plant;
    static java.util.List<BlockPos> outlets;
    static int ingotsBefore,minerBefore;
    static int capturedFrames;
    @SubscribeEvent(priority=net.neoforged.bus.api.EventPriority.LOWEST)
    public static void footage(net.neoforged.neoforge.client.event.RenderFrameEvent.Post e) {
        if(!Boolean.getBoolean("sencly.capture")) return;
        if(tick>=173 && tick<=226 && tick>beltFrames) {
            var game=Minecraft.getInstance();
            beltFrames=tick;
            net.minecraft.client.Screenshot.grab(game.gameDirectory,String.format("flow-%03d.png",tick-173),game.getMainRenderTarget(),c->{});
        }
        if(Opening.elapsed()<0 || session!=0) return;
        int n=(int)(Opening.elapsed()*20/1000);
        if(n<capturedFrames) return;
        capturedFrames=n+1;
        var mc=Minecraft.getInstance();
        net.minecraft.client.Screenshot.grab(mc.gameDirectory,String.format("intro-%03d.png",n),mc.getMainRenderTarget(),c->{});
    }

    private static int doneDelay;
    @SubscribeEvent public static void client(ClientTickEvent.Post e) {
        if(!Boolean.getBoolean("sencly.test")) return;
        Minecraft mc=Minecraft.getInstance();
        if(done) {
            // Brief settle pause so async chunk workers finish after dimension re-entry before mc.stop()
            if(++doneDelay>=12) mc.stop();
            return;
        }
        String name=mc.screen==null?"game":mc.screen.getClass().getName();
        if(!name.equals(screen)) { System.out.println("[SMOKE] "+name); screen=name; }
        if(mc.screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen bcs) {
            var btns=bcs.children().stream()
                .filter(c->c instanceof net.minecraft.client.gui.components.Button)
                .map(c->(net.minecraft.client.gui.components.Button)c).toList();
            if(btns.size()>=2) { btns.get(1).onPress(); return; }
        }
        if(mc.screen instanceof net.minecraft.client.gui.screens.ConfirmScreen cs) {
            var btns=cs.children().stream()
                .filter(c->c instanceof net.minecraft.client.gui.components.Button)
                .map(c->(net.minecraft.client.gui.components.Button)c).toList();
            if(!btns.isEmpty()) { btns.getFirst().onPress(); return; }
        }
        if(!launched && mc.screen instanceof TitleScreen && mc.getOverlay()==null) {
            if(++menuWait==10 && !titleShot) {
                titleShot=true;
                check(mc.screen.getClass().getSimpleName().equals("WorkshopScreen"),
                    "Dyson orbital WorkshopScreen active from sencly-arrival, got: "+mc.screen.getClass().getName());
                if(Boolean.getBoolean("sencly.capture")) {
                    net.minecraft.client.Screenshot.grab(mc.gameDirectory,"title_dyson.png",mc.getMainRenderTarget(),c->{});
                }
            }
            if(menuWait<14) return;
            menuWait=0;
            launched=true;
            if(Boolean.getBoolean("sencly.fastFrameworkSmoke")) {
                session=2; introDone=true;
                var settings=new LevelSettings("SenclyFrameworkTest",GameType.CREATIVE,false,Difficulty.NORMAL,true,
                    new GameRules(),WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel("SenclyFrameworkTest",settings,new WorldOptions(328L,false,false),
                    WorldPresets::createNormalWorldDimensions,mc.screen);
                return;
            }
            if(session==1) {
                mc.createWorldOpenFlows().openWorld("ArrivalA",()->{ System.err.println("World re-open failed"); done=true; });
            } else {
                String world=session==0?"ArrivalA":"SenclyTest";
                var settings=new LevelSettings(world,GameType.CREATIVE,false,Difficulty.NORMAL,true,
                    new GameRules(),WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(world,settings,new WorldOptions(session==0?832881L:328L,false,false),
                    WorldPresets::createNormalWorldDimensions,mc.screen);
            }
            return;
        }
        if(session==1 && mc.level!=null && mc.player!=null && mc.screen==null) {
            if(++arrived==60) {
                try {
                    check(Opening.elapsed()<0 && !OpeningCue.pending && firstWreck.equals(serverWreck),
                        "re-open first save before recovery, no replay and same wreck");
                    changeWorld(mc);
                } catch(Throwable err) { err.printStackTrace(); done=true; }
            }
            return;
        }
        if(!introDone && mc.level!=null && mc.player!=null && mc.screen==null) {
            try {
                long ms=Opening.elapsed();
                if(ms>850 && ms<5000 && mc.gameRenderer.getMainCamera().getPosition().y>mc.player.getY()+12) aerial=true;
                if(++arrived==1) System.out.println("[SMOKE] opening pending="+OpeningCue.pending+" time="+ms);
                if(ms>=0 && firstFrame==0) firstFrame=net.minecraft.Util.getMillis()-ms;
                if(frameIndex<4 && ms>=new int[]{750,3450,4770,7590}[frameIndex]) {
                    String fileName=(session==0?"first-":"")+new String[]{"bay","freighter","burst","ground"}[frameIndex++];
                    check(waitingOnFilm && serverWreck!=null && !mc.level.getBlockState(serverWreck).is(Blocks.BARREL),
                        "no wreck during "+fileName);
                    System.out.println("[SMOKE] opening "+fileName+" "+ms);
                    net.minecraft.client.Screenshot.grab(mc.gameDirectory,fileName+".png",mc.getMainRenderTarget(),c->{});
                }
                if(firstFrame!=0 && ms<0) {
                    if(lastFrame==0) lastFrame=net.minecraft.Util.getMillis();
                    if(net.minecraft.Util.getMillis()-lastFrame<2500 && (waitingOnFilm || serverWreck==null ||
                            !mc.level.getBlockState(serverWreck).is(Blocks.BARREL))) return;
                    long played=lastFrame-firstFrame;
                    check(frameIndex==4 && played>=Opening.LENGTH && played<Opening.LENGTH+1200,"all opening shots, duration "+played+" ms");
                    check(!OpeningCue.pending && mc.screen==null && !mc.options.hideGui,"natural end restores HUD without pending cue");
                    check(mc.gameRenderer.getMainCamera().getPosition().distanceTo(mc.player.getEyePosition())<.5,"arrival ends at player eye height");
                    check(aerial && serverWreck!=null && OpeningCue.target.equals(serverWreck) &&
                        mc.level.getBlockState(serverWreck).is(Blocks.BARREL),"local terrain and current save wreck "+serverWreck);
                    if(session==0) {
                        firstWreck=serverWreck;
                        changeWorld(mc);
                        return;
                    }
                    check(!firstWreck.equals(serverWreck),"different procedural sites in two new saves");
                    OpeningCue.pending=true;
                    var mouse=new net.neoforged.neoforge.client.event.InputEvent.MouseButton.Pre(0,1,0);
                    Opening.mouse(mouse);
                    check(!mouse.isCanceled() && !OpeningCue.pending,"click skips without swallowing input");
                    OpeningCue.pending=true;
                    Opening.key(new net.neoforged.neoforge.client.event.InputEvent.Key(87,0,1,0));
                    check(!OpeningCue.pending,"W skips without a menu");
                    introDone=true;
                }
                if(arrived>330) throw new AssertionError("intro never started");
            } catch(Throwable error) { error.printStackTrace(); done=true; }
        }
        if(Boolean.getBoolean("sencly.defenseTrial") && !SentryTrial.done()) {
            try { SentryTrial.client(mc); }
            catch(Throwable err) { err.printStackTrace(); done=true; }
            return;
        }
        if(Boolean.getBoolean("sencly.fastFrameworkSmoke") && Boolean.getBoolean("sencly.capture") && mc.level!=null && mc.player!=null) {
            if(!clientInGame && mc.screen==null && MatrixJei.runtime!=null) clientInGame=true;
            if(clientInGame) {
                if(fastLaserTicks>=18 && fastLaserTicks<34 && mc.screen==null) {
                    mc.options.keyUse.setDown(true);
                    if(fastLaserTicks>=26 && !laserShot1) {
                        laserShot1=true;
                        net.minecraft.client.Screenshot.grab(mc.gameDirectory,"laser_mk1.png",mc.getMainRenderTarget(),c->{});
                    }
                } else if(fastLaserTicks>=34 && fastLaserTicks<40) {
                    mc.options.keyUse.setDown(false);
                } else if(fastLaserTicks>=41 && fastLaserTicks<56 && mc.screen==null) {
                    mc.options.fov().set(90);
                    mc.options.keyUse.setDown(true);
                    if(fastLaserTicks>=48 && !laserShot2) {
                        laserShot2=true;
                        net.minecraft.client.Screenshot.grab(mc.gameDirectory,"laser_mk2_fov90.png",mc.getMainRenderTarget(),c->{});
                    }
                } else if(fastLaserTicks>=56) {
                    mc.options.keyUse.setDown(false);
                    if(fastLaserTicks>=58 && !jeiShot1) {
                        jeiShot1=true;
                        MatrixJei.runtime.getRecipesGui().showTypes(java.util.List.of(MultiblockJei.TYPE));
                    } else if(fastLaserTicks>=68 && !jeiShot1Grab) {
                        jeiShot1Grab=true;
                        net.minecraft.client.Screenshot.grab(mc.gameDirectory,"jei_multiblock.png",mc.getMainRenderTarget(),c->{});
                    } else if(fastLaserTicks>=71 && !jeiShot1Layer) {
                        jeiShot1Layer=true;
                        MultiblockJei.setPreviewLayer("sencly:matrix_tower", 1);
                    } else if(fastLaserTicks>=77 && !jeiShot1LayerGrab) {
                        jeiShot1LayerGrab=true;
                        net.minecraft.client.Screenshot.grab(mc.gameDirectory,"jei_multiblock_layer.png",mc.getMainRenderTarget(),c->{});
                        MultiblockJei.setPreviewLayer("sencly:matrix_tower", -1);
                    } else if(fastLaserTicks>=80 && !jeiShot2) {
                        jeiShot2=true;
                        MatrixJei.runtime.getRecipesGui().showTypes(java.util.List.of(MatrixJei.CHEM_TYPE));
                    } else if(fastLaserTicks>=88 && !jeiShot2Grab) {
                        jeiShot2Grab=true;
                        net.minecraft.client.Screenshot.grab(mc.gameDirectory,"jei_chemical.png",mc.getMainRenderTarget(),c->{});
                    } else if(fastLaserTicks>=91 && !jeiShot3) {
                        jeiShot3=true;
                        MatrixJei.runtime.getRecipesGui().showTypes(java.util.List.of(MatrixJei.MATRIX_TYPE));
                    } else if(fastLaserTicks>=99 && !jeiShot3Grab) {
                        jeiShot3Grab=true;
                        net.minecraft.client.Screenshot.grab(mc.gameDirectory,"jei_matrix.png",mc.getMainRenderTarget(),c->{});
                        mc.setScreen(null);
                    } else if(fastLaserTicks>=103 && !techTreeOpen) {
                        techTreeOpen=true;
                        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new TeamTechNet.OpenRequest());
                    } else if(fastLaserTicks>=113 && !techTreeGrab && mc.screen instanceof TeamTechScreen) {
                        techTreeGrab=true;
                        net.minecraft.client.Screenshot.grab(mc.gameDirectory,"tech_tree_live.png",mc.getMainRenderTarget(),c->{});
                        mc.setScreen(null);
                    } else if(fastLaserTicks>=125 && !holoGrab && mc.screen==null) {
                        holoGrab=true;
                        net.minecraft.client.Screenshot.grab(mc.gameDirectory,"hologram_hud.png",mc.getMainRenderTarget(),c->{});
                    } else if(fastLaserTicks>=129 && !prodOpen) {
                        prodOpen=true;
                        mc.setScreen(new ProductionScreen());
                    } else if(fastLaserTicks>=137 && !prodGrab && mc.screen instanceof ProductionScreen) {
                        prodGrab=true;
                        net.minecraft.client.Screenshot.grab(mc.gameDirectory,"production_screen.png",mc.getMainRenderTarget(),c->{});
                        mc.setScreen(null);
                    } else if(fastLaserTicks>=149 && !wireGrab && mc.screen==null) {
                        wireGrab=true;
                        net.minecraft.client.Screenshot.grab(mc.gameDirectory,"wire_hud.png",mc.getMainRenderTarget(),c->{});
                    } else if(fastLaserTicks>=153 && !dysonFovReset) {
                        dysonFovReset=true;
                        mc.options.fov().set(70);
                    } else if(fastLaserTicks>=178 && !dysonLiveGrab && mc.screen==null
                            && mc.level.dimension().equals(plan.sencly.stellaris.StarshipEntity.STAR_SPACE_KEY)) {
                        dysonLiveGrab=true;
                        net.minecraft.client.Screenshot.grab(mc.gameDirectory,"dyson_sphere_live.png",mc.getMainRenderTarget(),c->{});
                    }
                }
            }
        }
        if(arrivalTicks>=35 && !wreckShot && mc.screen==null && mc.level!=null) {
            wreckShot=true;
            net.minecraft.client.Screenshot.grab(mc.gameDirectory,"wreck.png",mc.getMainRenderTarget(),c->{});
        }
        if(tick>=34 && tick<65 && !probe && mc.level!=null) {
            probe=true;
            var swap=mc.options.keySwapOffhand;
            net.minecraft.client.KeyMapping.click(swap.getKey());
            swap.setDown(true);
            mc.options.keyUse.setDown(true);
        }
        if(tick>=47 && tick<64 && SurveyHud.held>=SurveyHud.HOLD && !wheel && !SurveyHud.contacts.isEmpty()) {
            var e2=new net.neoforged.neoforge.client.event.InputEvent.MouseScrollingEvent(0,-1,false,false,false,0,0);
            SurveyHud.scroll(e2);
            wheel=e2.isCanceled() && SurveyHud.pinned!=null;
        }
        if(tick>=68 && tick<=74 && SurveyHud.held==0 && SurveyHud.pinned!=null && !pinShown) {
            pinShown=SurveyHud.pinned.pos().equals(testNode);
            if(pinShown) net.minecraft.client.Screenshot.grab(mc.gameDirectory,"navigation.png",mc.getMainRenderTarget(),c->{});
        }
        if(tick>=53 && tick<65 && !scanned && SurveyHud.held>=SurveyHud.HOLD) {
            scanned=SurveyHud.contacts.stream().anyMatch(c->c.pos().equals(testNode)) &&
                mc.player.getMainHandItem().is(FieldKit.LASER.get());
            if(scanned) net.minecraft.client.Screenshot.grab(mc.gameDirectory,"scan.png",mc.getMainRenderTarget(),c->{});
        }
        if(tick>=65 && !release) {
            release=true;
            mc.options.keySwapOffhand.setDown(false);
            mc.options.keyUse.setDown(false);
        }
        if(tick>=140 && !captured && mc.screen==null && mc.level!=null) {
            captured=true;
            net.minecraft.client.Screenshot.grab(mc.gameDirectory,"line.png",mc.getMainRenderTarget(),c->{});
        }
        if(tick>=173 && tick<225 && mc.level!=null && bus!=null &&
            mc.level.getBlockEntity(bus.east(5)) instanceof Machine belt && belt.motion!=null) {
            double time=mc.level.getGameTime()-BeltMotion.DELAY;
            var frame=belt.motion.sample(time);
            if(frame!=null && !frame.head().isEmpty() && frame.progress(time)>0 && frame.progress(time)<1)
                liveMotion=true;
        }
        if(tick>=205 && !beltCapture && mc.screen==null && mc.level!=null) {
            beltCapture=true;
            net.minecraft.client.Screenshot.grab(mc.gameDirectory,"belt.png",mc.getMainRenderTarget(),c->{});
        }
        if(tick>=295 && !foundryCapture && mc.screen==null && mc.level!=null) {
            foundryCapture=true;
            net.minecraft.client.Screenshot.grab(mc.gameDirectory,"foundry.png",mc.getMainRenderTarget(),c->{});
        }
        if(tick>=360 && !industrialCapture && mc.screen==null && mc.level!=null) {
            industrialCapture=true;
            net.minecraft.client.Screenshot.grab(mc.gameDirectory,"factory.png",mc.getMainRenderTarget(),c->{});
        }
        if(tick>=440 && !dockShot && mc.screen==null && mc.level!=null) {
            dockShot=true;
            net.minecraft.client.Screenshot.grab(mc.gameDirectory,"dock.png",mc.getMainRenderTarget(),c->{});
        }
        if(requestsBook && mc.level!=null) {
            try {
                if(++questTicks==1) {
                    check(scanned && SurveyHud.held==0,"held swap key highlights live redstone deposit, release clears scan");
                    check(wheel && pinShown && SurveyHud.pinned==null,"scroll selects target, persists on release, removed node clears pin");
                    check(liveMotion,"client received moving half-slot snapshots");
                    var file=ClientQuestFile.INSTANCE;
                    check(file!=null && file.getAllChapters().size()==QUEST_CHAPTERS && file.getAllTasks().size()==QUEST_COUNT,"client quest sync");
                    for(String title:new String[]{"第一章 · 动力样本","第二章 · 材料样本"})
                        check(file.getAllChapters().stream().anyMatch(c->title.equals(c.getTitle().getString())),"Chinese quest title: "+title);
                    var quests=file.getAllChapters().stream().flatMap(c->c.getQuests().stream()).toList();
                    check(quests.size()==QUEST_COUNT && quests.stream().allMatch(q->!q.getDescription().isEmpty()),"all quest descriptions");
                    check(file.getAllChapters().stream().anyMatch(c->c.getTitle().getString().contains("专题一 · 发电")),"power topic chapter localized");
                    check(file.getAllChapters().stream().filter(c->c.getTitle().getString().contains("专题")).count()==5,"five localized topics");
                    for(var e2:java.util.Map.of("i","sencly.production","t","sencly.tech_tree","j","ftbquests.quests","m","ftbchunks.map","n","ftbchunks.add_waypoint",
                            "y","findme.search","f7","moreoverlays.lightoverlay.desc","f9","moreoverlays.chunkbounds.desc").entrySet()) {
                        var matches=java.util.Arrays.stream(mc.options.keyMappings)
                            .filter(k->k.getKey().getName().equals("key.keyboard."+e2.getKey())).toList();
                        check(matches.size()==1 && matches.getFirst().getName().equals("key."+e2.getValue()),"unique key "+e2.getKey());
                    }
                    var filter=mezz.jei.common.Internal.getJeiRuntime().getIngredientFilter();
                    filter.setFilterText("caikuangji");
                    boolean matches=filter.getFilteredItemStacks().stream().anyMatch(item->item.is(Industry.MINER.get().asItem()));
                    check(matches,"pinyin finds miner in JEI");
                    filter.setFilterText("天书装配");
                    check(filter.getFilteredItemStacks().stream().anyMatch(item -> item.is(Industry.ASSEMBLER.get().asItem())),
                        "JEI assembly search alias");
                    filter.setFilterText("@天书");
                    check(filter.getFilteredItemStacks().stream().anyMatch(item -> item.is(Sencly.TERMINAL.get())),
                        "JEI mod search alias");
                    filter.setFilterText("");
                    net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(74));
                }
                if(questTicks==28) {
                    check(mc.screen instanceof dev.ftb.mods.ftblibrary.ui.ScreenWrapper wrapper &&
                        wrapper.getGui() instanceof dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen,"J opens FTB quest screen");
                    net.minecraft.client.Screenshot.grab(mc.gameDirectory,"quests.png",mc.getMainRenderTarget(),c->{});
                }
                if(questTicks==31 && mc.screen instanceof dev.ftb.mods.ftblibrary.ui.ScreenWrapper w &&
                     w.getGui() instanceof dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen screen) {
                    screen.selectChapter(ClientQuestFile.INSTANCE.getAllChapters().stream()
                        .filter(c->c.getTitle().getString().contains("专题一 · 发电")).findFirst().orElseThrow());
                }
                if(questTicks==44) net.minecraft.client.Screenshot.grab(mc.gameDirectory,"technology.png",mc.getMainRenderTarget(),c->{});
                if(questTicks==48) mc.setScreen(null);
                if(questTicks==52) net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(73));
                if(questTicks==65) {
                    check(mc.screen instanceof ProductionScreen,"I opens production settings");
                    net.minecraft.client.Screenshot.grab(mc.gameDirectory,"settings.png",mc.getMainRenderTarget(),c->{});
                }
                if(questTicks==70) {
                    var menu=(ProductionScreen)mc.screen;
                    menu.preset(Production.FREE);
                    menu.save();
                }
                if(questTicks==94) {
                    check(Production.client.equals(Production.FREE),"world owner applies infinite from GUI");
                    net.neoforged.neoforge.network.PacketDistributor.sendToServer(Production.STANDARD);
                }
                if(questTicks>=118) {
                    check(Production.client.equals(Production.STANDARD),"restore standard over network");
                    Files.writeString(Path.of("PASS"),results.toString());
                    done=true;
                }
            } catch(Throwable ex) { ex.printStackTrace(); done=true; }
        }
    }

    static void click(ServerPlayer p,BlockPos pos) { click(p,pos,false); }

    static void click(ServerPlayer p,BlockPos pos,boolean sneak) {
        // The local player may have opened the guide or inspected the barrel between waves.
        p.getInventory().selected=0;
        p.setShiftKeyDown(sneak);
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Sencly.TERMINAL.get()));
        var hit=new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false);
        var event=new PlayerInteractEvent.RightClickBlock(p,InteractionHand.MAIN_HAND,pos,hit);
        NeoForge.EVENT_BUS.post(event);
        if(!event.isCanceled()) throw new AssertionError("terminal click");
    }

    static volatile boolean clientInGame;
    static boolean titleShot, fastRan, laserShot1, laserShot2, jeiShot1, jeiShot1Grab, jeiShot1Layer, jeiShot1LayerGrab,
        jeiShot2, jeiShot2Grab, jeiShot3, jeiShot3Grab, techTreeOpen, techTreeGrab, holoGrab, prodOpen, prodGrab, wireGrab,
        dysonFovReset, dysonLiveGrab;
    static int fastLaserTicks;
    @SubscribeEvent public static void server(ServerTickEvent.Post e) {
        if(done||requestsBook||!launched||!Boolean.getBoolean("sencly.test")) return;
        ServerLevel l=e.getServer().overworld();
        if(Boolean.getBoolean("sencly.fastFrameworkSmoke")) {
            var players=e.getServer().getPlayerList().getPlayers();
            if(players.isEmpty()) return;
            ServerPlayer sp=players.getFirst();
            if(Boolean.getBoolean("sencly.defenseTrial") && !SentryTrial.done()) {
                try { SentryTrial.server(l,sp); }
                catch(Throwable err) { err.printStackTrace(); done=true; }
                return;
            }
            if(Boolean.getBoolean("sencly.capture") && fastLaserTicks<190) {
                if(!clientInGame) return;
                fastLaserTicks++;
                if(fastLaserTicks==15) {
                    BlockPos base=new BlockPos(0,120,0);
                    for(int dx=-2;dx<=2;dx++) for(int dz=-2;dz<=5;dz++) {
                        l.setBlockAndUpdate(base.offset(dx,-1,dz),Blocks.GRASS_BLOCK.defaultBlockState());
                        for(int dy=0;dy<=3;dy++) l.setBlockAndUpdate(base.offset(dx,dy,dz),Blocks.AIR.defaultBlockState());
                    }
                    for(int dx=-1;dx<=1;dx++) for(int dz=2;dz<=4;dz++)
                        l.setBlockAndUpdate(base.offset(dx,-1,dz),Industry.COPPER.get().defaultBlockState());
                    sp.teleportTo(l,0.5,120.0,0.5,0f,38f);
                    sp.getInventory().selected=0;
                    sp.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(FieldKit.LASER.get()));
                    sp.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
                }
                if(fastLaserTicks==38) {
                    sp.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(FieldKit.LASER2.get()));
                }
                if(fastLaserTicks==100) {
                    sp.getInventory().add(new ItemStack(MatrixManufacturer.item("sencly:power_data"), 16));
                    sp.getInventory().add(new ItemStack(MatrixManufacturer.item("sencly:material_data"), 12));
                    plan.sencly.research.Research.unlockTree(sp, false);
                }
                if(fastLaserTicks==118) {
                    BlockPos ctrl=new BlockPos(0,121,4);
                    l.setBlockAndUpdate(ctrl,MatrixContent.LAB.get().defaultBlockState());
                    // Put a stone obstacle inside hollow core so red X-cross highlight is visible too!
                    l.setBlockAndUpdate(ctrl.south(),Blocks.COBBLESTONE.defaultBlockState());
                    sp.teleportTo(l,0.5,121.0,-1.2,0f,12f);
                    sp.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(plan.sencly.multiblock.MultiblockBlocks.PROJECTOR.get()));
                    if(l.getBlockEntity(ctrl) instanceof plan.sencly.multiblock.MultiblockHost host) {
                        plan.sencly.multiblock.MultiblockBlocks.ProjectorItem.inspect(l,sp,ctrl,host);
                    }
                }
                if(fastLaserTicks==141) {
                    // Clear hologram and showcase live Wire Spool 3D preview + distance/cost HUD pill!
                    plan.sencly.multiblock.MultiblockNet.clearPreview();
                    BlockPos poleA=new BlockPos(-2,120,4);
                    BlockPos poleB=new BlockPos(3,120,7);
                    for(int dx=-3;dx<=4;dx++) for(int dz=0;dz<=8;dz++) {
                        l.setBlockAndUpdate(new BlockPos(dx,119,dz),Blocks.GRASS_BLOCK.defaultBlockState());
                        for(int dy=120;dy<=123;dy++) l.setBlockAndUpdate(new BlockPos(dx,dy,dz),Blocks.AIR.defaultBlockState());
                    }
                    l.setBlockAndUpdate(poleA,PowerLinks.POLE.get().defaultBlockState());
                    l.setBlockAndUpdate(poleB,PowerLinks.POLE.get().defaultBlockState());
                    sp.teleportTo(l,-0.5,120.0,3.5,-42f,14f);
                    sp.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(PowerLinks.SPOOL.get()));
                    sp.getInventory().add(new ItemStack(Sencly.WIRE.get(), 12));
                    var hitA=new BlockHitResult(Vec3.atCenterOf(poleA),Direction.UP,poleA,false);
                    PowerLinks.SPOOL.get().onItemUseFirst(sp.getMainHandItem(),
                        new net.minecraft.world.item.context.UseOnContext(sp,InteractionHand.MAIN_HAND,hitA));
                }
                if(fastLaserTicks==154) {
                    // Showcase live 3D Dyson Sphere megastructure viewed from the physical Solar Orbital Observation Deck in star_space!
                    ServerLevel starSpace = e.getServer().getLevel(plan.sencly.stellaris.StarshipEntity.STAR_SPACE_KEY);
                    if(starSpace != null) {
                        DysonSwarm.launchSail(e.getServer(), 180);
                        DysonSwarm.launchRocket(e.getServer(), 85);
                        plan.sencly.stellaris.StarshipEntity.ensureObservationDeck(starSpace);
                        sp.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                        sp.teleportTo(starSpace,
                            plan.sencly.stellaris.StarspaceMath.DECK_X + 1.4,
                            plan.sencly.stellaris.StarspaceMath.DECK_Y + 0.1,
                            plan.sencly.stellaris.StarspaceMath.DECK_Z + 1.0,
                            -2.5f, -8.5f);
                        plan.sencly.stellaris.StarshipNet.syncPlayer(sp);
                    }
                }
                if(fastLaserTicks==164 && sp.serverLevel().dimension().equals(plan.sencly.stellaris.StarshipEntity.STAR_SPACE_KEY)) {
                    plan.sencly.stellaris.StarshipNet.syncPlayer(sp);
                }
                if(fastLaserTicks==184) {
                    sp.teleportTo(l, 0.5, 120.0, 0.5, 0f, 0f);
                }
                return;
            }
            if(!fastRan && sp.tickCount>=20 && MatrixJei.runtime!=null && l.getGameTime()%20==0) {
                fastRan=true;
                try {
                    if(line==null) line=sp.blockPosition().above(12);
                    var sq=ServerQuestFile.INSTANCE;
                    check(sq!=null && sq.getAllChapters().size()==QUEST_CHAPTERS && sq.getAllChapters().stream().mapToInt(c->c.getQuests().size()).sum()==QUEST_COUNT,
                        "live FTB Quests loaded: "+QUEST_CHAPTERS+" chapters / "+QUEST_COUNT+" quests");
                    check(MatrixJei.runtime!=null, "JEI runtime loaded live");
                    var rm=MatrixJei.runtime.getRecipeManager();
                    var coreJobs=rm.createRecipeLookup(MatrixJei.ASSEMBLY_TYPE).get().toList();
                    var compatJobs=rm.createRecipeLookup(MatrixJei.COMPAT_TYPE).get().toList();
                    check(coreJobs.size()==14 && !compatJobs.isEmpty()
                        && coreJobs.size()+compatJobs.size()==l.getRecipeManager().getAllRecipesFor(AssemblyRecipe.TYPE).size()
                        && compatJobs.stream().allMatch(job -> job.id().getPath().startsWith("station/")),
                        "JEI dedicated assembly pages match live recipes");
                    check(rm.createRecipeCategoryLookup().get().noneMatch(c ->
                        c.getRecipeType().getUid().equals(ResourceLocation.parse("oritech:assembler"))),
                        "retired assembler tab absent");
                    check(rm.createRecipeCatalystLookup(mezz.jei.api.constants.RecipeTypes.CRAFTING).getItemStack()
                        .noneMatch(stack -> stack.is(Industry.ASSEMBLER.get().asItem())),
                        "Mk.I does not advertise every workbench recipe");
                    long mbCount=rm.createRecipeLookup(MultiblockJei.TYPE).get().count();
                    long chemCount=rm.createRecipeLookup(MatrixJei.CHEM_TYPE).get().count();
                    long crushCount=rm.createRecipeLookup(MatrixJei.CRUSH_TYPE).get().count();
                    long matCount=rm.createRecipeLookup(MatrixJei.MATRIX_TYPE).get().count();
                    long smeltCount=rm.createRecipeLookup(MatrixJei.METAL_SMELTING_TYPE).get().count();
                    check(mbCount==10 && chemCount==23 && crushCount==3 && matCount==6 && smeltCount==6,
                        "JEI live recipes loaded: multiblocks="+mbCount+" chem="+chemCount+" crusher="+crushCount+" matrices="+matCount+" auto-smelting="+smeltCount);
                    int worksCount=0;
                    for(int i=0;i<3;i++) worksCount+=rm.createRecipeLookup(MatrixJei.worksType(i)).get().count();
                    check(worksCount==22,"22 synced JEI production plans");
                    verifyNewFrameworks(l, sp);
                    Files.writeString(Path.of("PASS"), results.toString());
                    System.out.println("[SMOKE] FAST FRAMEWORK SMOKE PASS!");
                } catch(Throwable err) {
                    err.printStackTrace();
                } finally {
                    done=true;
                }
            }
            return;
        }
        if(l.players().isEmpty()) return;
        serverWreck=Route.get(l).wreck;
        waitingOnFilm=Route.get(l).deferred && serverWreck!=null && !l.getBlockState(serverWreck).is(Blocks.BARREL);
        if(!introDone) return;
        try { run(l,l.players().getFirst()); }
        catch(Throwable ex) {
            ex.printStackTrace();
            done=true;
        }
    }

    static void craft(ServerLevel level,String grid,net.minecraft.world.level.block.Block expected,int number) {
        var inputs=new java.util.ArrayList<ItemStack>();
        for(char c:grid.toCharArray()) inputs.add(switch(c) {
            case 'I' -> new ItemStack(Items.IRON_INGOT);
            case 'C' -> new ItemStack(Items.COPPER_INGOT);
            case 'A' -> new ItemStack(Sencly.createItem("andesite_alloy"));
            case 'S' -> new ItemStack(Sencly.createItem("copper_sheet"));
            case 'B' -> new ItemStack(Industry.BELT.get());
            case 'N' -> new ItemStack(Items.IRON_NUGGET);
            case 'F' -> new ItemStack(Items.FURNACE);
            case 'P' -> new ItemStack(Items.BIRCH_PLANKS);
            default -> ItemStack.EMPTY;
        });
        var input=net.minecraft.world.item.crafting.CraftingInput.of(3,grid.length()/3,inputs);
        var recipe=level.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,input,level).orElseThrow();
        var out=recipe.value().assemble(input,level.registryAccess());
        check(out.is(expected.asItem()) && out.getCount()==number,"craft "+recipe.id()+" x"+number);
    }

    static Machine place(ServerLevel l,BlockPos pos,MachineBlock block) {
        l.setBlockAndUpdate(pos,block.defaultBlockState().setValue(MachineBlock.FACING,Direction.EAST));
        return (Machine)l.getBlockEntity(pos);
    }
    static BarrelBlockEntity barrel(ServerLevel l,BlockPos pos) {
        l.setBlockAndUpdate(pos,Blocks.BARREL.defaultBlockState());
        return (BarrelBlockEntity)l.getBlockEntity(pos);
    }
    static int count(ServerLevel l,BlockPos pos,net.minecraft.world.item.Item item) {
        return ((BarrelBlockEntity)l.getBlockEntity(pos)).countItem(item);
    }
    static Machine copy(ServerLevel level,Machine m) {
        var copy=Machine.create(m.getBlockPos(),m.getBlockState());
        copy.loadAdditional(m.saveWithoutMetadata(level.registryAccess()),level.registryAccess());
        return copy;
    }

    static void workshop(ServerLevel l,ServerPlayer p) {
        craft(l,"ICI A  I ",Industry.MINER.get(),1);
        craft(l,"ISIPAPISI",Industry.MINER.get(),2);
        craft(l,"NNNPCP",Industry.BELT.get(),12);
        craft(l,"NNNPSP",Industry.BELT.get(),24);
        craft(l," S IFI S ",Industry.SMELTER.get(),1);
        craft(l," B BAB C ",Industry.SPLITTER.get(),2);

        foundry=line.south(9);
        for(var floor:BlockPos.betweenClosed(foundry.offset(-7,-1,-2),foundry.offset(11,-1,11)))
            l.setBlockAndUpdate(floor,Blocks.SMOOTH_STONE.defaultBlockState());
        for(var ore:BlockPos.betweenClosed(foundry.offset(-1,-1,-1),foundry.offset(0,-1,1)))
            l.setBlockAndUpdate(ore,Industry.IRON.get().defaultBlockState());
        place(l,foundry,Industry.MINER.get());
        place(l,foundry.east(),Industry.BELT.get());
        var f=(Smelter)place(l,foundry.east(2),Industry.SMELTER.get());
        check(f.accept(new ItemStack(Items.COAL)) && !f.accept(new ItemStack(Items.COAL)),"reserve exactly one coal");
        place(l,foundry.east(3),Industry.BELT.get());
        place(l,foundry.east(4),Industry.SPLITTER.get());
        place(l,foundry.east(5),Industry.BELT.get());
        barrel(l,foundry.east(6));
        for(int z=1;z<=2;z++)
            l.setBlockAndUpdate(foundry.east(4).south(z),Industry.BELT.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.SOUTH));
        barrel(l,foundry.east(4).south(3));

        sorting=foundry.south(8);
        barrel(l,sorting).setItem(0,new ItemStack(Items.COAL,64));
        var pull=place(l,sorting.east(),Industry.BELT.get());
        check(!pull.extract,"container extraction opt-in");
        click(p,sorting.east(),true);
        check(pull.extract && copy(l,pull).extract && pull.direction()==Direction.EAST,"extract toggle and persistence");
        place(l,sorting.east(2),Industry.SPLITTER.get());
        barrel(l,sorting.east(3));
        barrel(l,sorting.east(2).south());

        var pos=sorting.east(6);
        var s=(Splitter)place(l,pos,Industry.SPLITTER.get());
        var iron=new ItemStack(Items.RAW_IRON);
        var copper=new ItemStack(Items.RAW_COPPER);
        p.setItemInHand(InteractionHand.OFF_HAND,iron.copy());
        click(p,pos,true);
        check(p.getOffhandItem().is(Items.RAW_IRON) && s.direction()==Direction.EAST,"junction ignores samples");
        p.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
        p.setShiftKeyDown(false);
        check(s.accept(iron) && s.accept(copper) && !s.accept(iron),"splitter bounded queue");
        s.process(10);
        check(s.blocked && s.head.is(Items.RAW_IRON) && s.cargo.is(Items.RAW_COPPER),"blocked junction retains both items");
        var legacy=s.saveWithoutMetadata(l.registryAccess());
        legacy.putString("filter","minecraft:raw_iron");
        legacy.remove("outputNext");
        legacy.putBoolean("rightNext",false);
        s.loadAdditional(legacy,l.registryAccess());
        barrel(l,pos.east());
        barrel(l,pos.south());
        s.process(15);
        s.process(20);
        check(count(l,pos.east(),Items.RAW_IRON)==1 && count(l,pos.south(),Items.RAW_COPPER)==1
            && !s.saveWithoutMetadata(l.registryAccess()).contains("filter"),"legacy FIFO resumes without sorting");

        var east=place(l,pos.east(),Industry.BELT.get());
        var south=place(l,pos.south(),Industry.BELT.get());
        var north=place(l,pos.north(),Industry.BELT.get());
        var west=place(l,pos.west(),Industry.BELT.get());
        for(var dir:new Direction[]{Direction.NORTH,Direction.SOUTH,Direction.WEST})
            l.setBlockAndUpdate(pos.relative(dir),Industry.BELT.get().defaultBlockState().setValue(MachineBlock.FACING,dir));
        l.setBlockAndUpdate(pos.east(),east.getBlockState().setValue(MachineBlock.FACING,Direction.WEST));
        Machine[] lanes={south,west,north};
        int[] delivered=new int[3];
        for(int n=0;n<12;n++) {
            long pulse=25+5*n;
            check(east.push(iron,pulse),"junction accepts front input");
            s.process(pulse);
            if(n==4) s.loadAdditional(s.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
            for(int i=0;i<3;i++) {
                if(lanes[i].cargo.is(Items.RAW_IRON)) delivered[i]++;
                lanes[i].cargo=ItemStack.EMPTY;
            }
        }
        check(java.util.Arrays.equals(delivered,new int[]{4,4,4}) && east.cargo.isEmpty(),"three-way split with cursor reload");
        l.setBlockAndUpdate(pos.south(),south.getBlockState().setValue(MachineBlock.FACING,Direction.NORTH));
        l.setBlockAndUpdate(pos.north(),north.getBlockState().setValue(MachineBlock.FACING,Direction.SOUTH));
        Machine[] feeders={east,south,north};
        int[] merged=new int[3];
        for(int n=0;n<15;n++) {
            long pulse=90+5*n;
            for(var belt:feeders) belt.head=copper.copy();
            for(int i=0;i<3;i++) {
                if(feeders[i].push(feeders[i].head,pulse)) {
                    feeders[i].head=ItemStack.EMPTY;
                    merged[i]++;
                }
            }
            s.process(pulse);
            check(west.cargo.is(Items.RAW_COPPER),"rotated belts merge to rear outlet");
            west.cargo=ItemStack.EMPTY;
        }
        for(var belt:feeders) belt.head=ItemStack.EMPTY;
        s.process(170);
        check(merged[0]>=5 && merged[1]>=5 && merged[2]>=5 && merged[0]+merged[1]+merged[2]==15+west.cargo.getCount()
            && s.head.isEmpty() && s.cargo.isEmpty(),"fair merge without starvation, duplication or loss");
        west.cargo=ItemStack.EMPTY;

        var sorter=(Sorter)place(l,pos,Industry.SORTER.get());
        sorter.configure(iron);
        barrel(l,pos.east());
        l.setBlockAndUpdate(pos.south(),Blocks.AIR.defaultBlockState());
        check(sorter.accept(iron) && sorter.accept(copper),"separate sorter buffers two items");
        sorter.process(175);
        check(sorter.blocked && sorter.head.is(Items.RAW_IRON) &&
            count(l,pos.east(),Items.RAW_IRON)==0,"sorter does not misroute when filtered outlet is blocked");
        barrel(l,pos.south());
        sorter.process(180);
        sorter.process(185);
        check(count(l,pos.south(),Items.RAW_IRON)==1 && count(l,pos.east(),Items.RAW_COPPER)==1 &&
            sorter.head.isEmpty() && sorter.cargo.isEmpty(),"separate sorter sends matching items right, rest straight");

        pos=sorting.west(4);
        var kiln=(Smelter)place(l,pos,Industry.SMELTER.get());
        check(kiln.loadStack(new ItemStack(Items.RAW_IRON,60))==60 &&
            kiln.loadStack(new ItemStack(Items.RAW_GOLD,16))==0 &&
            kiln.loadStack(new ItemStack(Items.RAW_IRON,16))==4 && kiln.cargo.getCount()==64 &&
            kiln.loadStack(new ItemStack(Items.RAW_IRON,16))==0,"batch loading capacity and ore isolation");
        kiln.cargo=ItemStack.EMPTY;
        var supply=barrel(l,pos.above());
        supply.setItem(0,new ItemStack(Items.CHARCOAL,2));
        check(!kiln.accept(new ItemStack(Items.STONE)) && kiln.accept(copper) && !kiln.accept(iron),"reject invalid and mixed ore");
        kiln.process(5);
        var snapshot=(Smelter)copy(l,kiln);
        check(snapshot.progress==5 && snapshot.charge==8 && snapshot.cargo.is(Items.RAW_COPPER),"partial smelt saved");
        for(int n=2;n<=4;n++) kiln.process(n*5);
        check(kiln.head.is(Items.COPPER_INGOT) && kiln.charge==7 && supply.getItem(0).getCount()==1,"auto-feed from top and copper ingot");
        kiln.accept(new ItemStack(Items.RAW_GOLD));
        for(int n=0;n<4;n++) kiln.process(n*5);
        check(kiln.cargo.is(Items.RAW_GOLD) && kiln.charge==7,"incompatible output pauses processing");
        kiln.head=new ItemStack(Items.GOLD_INGOT,64);
        for(int n=0;n<4;n++) kiln.process(n*5);
        check(kiln.cargo.is(Items.RAW_GOLD) && kiln.charge==7,"full output retains materials and heat");
        kiln.head=ItemStack.EMPTY;
        for(int n=0;n<4;n++) kiln.process(n*5);
        check(kiln.head.is(Items.GOLD_INGOT) && kiln.charge==6 && ((Smelter)copy(l,kiln)).head.is(Items.GOLD_INGOT),"resume smelting gold and save output");
    }

    static Machine station(ServerLevel l,int x,int z,MachineBlock block,Direction facing) {
        var pos=plant.offset(x,0,z);
        l.setBlockAndUpdate(pos,block.defaultBlockState().setValue(MachineBlock.FACING,facing));
        var machine=(Machine)l.getBlockEntity(pos);
        if(machine instanceof Smelter) machine.accept(new ItemStack(Items.COAL));
        return machine;
    }
    static void recipeType(ServerLevel l,String name,String expected) {
        var id=ResourceLocation.fromNamespaceAndPath("sencly",name);
        var loaded=l.getRecipeManager().byKey(id).orElseThrow(()->new AssertionError("missing recipe "+id));
        var actual=BuiltInRegistries.RECIPE_TYPE.getKey(loaded.value().getType());
        check(ResourceLocation.parse(expected).equals(actual),id+" is "+expected+", was "+actual);
    }
    static void industrial(ServerLevel l,ServerPlayer player) {
        check(net.neoforged.fml.ModList.get().isLoaded("kubejs") && net.neoforged.fml.ModList.get().isLoaded("rhino"),"KubeJS and Rhino active");
        check(net.neoforged.fml.ModList.get().isLoaded("oritech"),"Oritech active");
        for(var name:new String[]{"saw_wire","mix_coils","electric_frame","electric_motor"})
            recipeType(l,name,"oritech:foundry");
        for(var name:new String[]{"mix_board","coat_board","etch_circuit","vacuum_tube","micro_crystal","processor"})
            recipeType(l,name,"sencly:assembly");
        for(var name:new String[]{"bootstrap_generator","bootstrap_foundry","bootstrap_pulverizer","assembler","oritech_motor_adapter"})
            recipeType(l,name,"minecraft:crafting");
        check(l.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("sencly","space_warper")).isEmpty(),
            "legacy warper item has no recipe before its era");
        plant=line.south(28);
        for(var floor:BlockPos.betweenClosed(plant.offset(-6,-1,-5),plant.offset(12,-1,10)))
            l.setBlockAndUpdate(floor,Blocks.SMOOTH_STONE.defaultBlockState());
        for(var ore:BlockPos.betweenClosed(plant.offset(-1,-1,-1),plant.offset(0,-1,0)))
            l.setBlockAndUpdate(ore,Industry.IRON.get().defaultBlockState());
        var miner=station(l,0,0,Industry.MINER2.get(),Direction.EAST);
        check(miner.period(Production.STANDARD)==10 && miner.period(new Production(1000,5,false,false,false))==5,"Mk.II 2/s and belt cap");
        station(l,1,0,Industry.BELT.get(),Direction.EAST);
        station(l,2,0,Industry.SPLITTER.get(),Direction.EAST);
        station(l,3,0,Industry.CRUSHER.get(),Direction.EAST);
        station(l,4,0,Industry.SPLITTER.get(),Direction.EAST);
        station(l,5,0,Industry.SMELTER.get(),Direction.EAST);
        station(l,4,1,Industry.SMELTER.get(),Direction.SOUTH);
        station(l,2,1,Industry.CRUSHER.get(),Direction.SOUTH);
        station(l,2,2,Industry.SPLITTER.get(),Direction.SOUTH);
        station(l,2,3,Industry.SMELTER.get(),Direction.SOUTH);
        station(l,1,2,Industry.SMELTER.get(),Direction.WEST);
        outlets=java.util.List.of(plant.east(6),plant.east(4).south(2),plant.east(2).south(4),plant.south(2));
        for(var out:outlets) barrel(l,out);
        var test=(Smelter)station(l,9,0,Industry.CRUSHER.get(),Direction.EAST);
        check(test.accept(new ItemStack(Items.RAW_COPPER)) && !test.accept(new ItemStack(Sencly.createItem("crushed_raw_copper"))),"crusher accepts raw only");
        test.head=new ItemStack(Sencly.createItem("crushed_raw_copper"),63);
        for(int i=0;i<5;i++) test.process(100+i*5);
        check(test.head.getCount()==63 && test.cargo.getCount()==1 && test.charge==8,"two-slot output guard leaves input and fuel intact");
        test.head=ItemStack.EMPTY;
        for(int i=0;i<4;i++) test.process(150+i*5);
        check(test.head.is(Sencly.createItem("crushed_raw_copper")) && test.head.getCount()==2 && test.charge==7,"double copper and charge");
        test.head=ItemStack.EMPTY;
        test.accept(new ItemStack(Items.RAW_GOLD));
        for(int i=0;i<4;i++) test.process(200+i*5);
        check(test.head.is(Sencly.createItem("crushed_raw_gold")) && test.head.getCount()==2,"double gold");

        var a=(Assembler)station(l,9,3,Industry.ASSEMBLER.get(),Direction.EAST);
        var source=barrel(l,a.getBlockPos().above());
        check(a.recipeId.isEmpty(),"assembly starts idle");
        player.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(Sencly.MOTOR.get()));
        click(player,a.getBlockPos(),true);
        player.setShiftKeyDown(false);
        check(a.job().equals("电动机") && player.getOffhandItem().is(Sencly.MOTOR.get()),"assembler sample selection");
        player.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
        Sencly.give(player,new ItemStack(Sencly.MOTOR.get()));
        Sencly.give(player,new ItemStack(Sencly.CIRCUIT.get()));
        source.setItem(0,new ItemStack(Sencly.COIL.get(),1));
        for(int i=0;i<8;i++) a.process(i*5);
        check(source.getItem(0).getCount()==1 && a.cargo.isEmpty() && !a.missing.isEmpty(),"assembly shortage takes nothing");
        for(int n=0;n<Assembler.PLANS.length;n++) {
            var name=Assembler.PLANS[n].id();
            a.recipeId="sencly:"+name;
            var live=(net.minecraft.world.item.crafting.CraftingRecipe)l.getRecipeManager()
                .byKey(ResourceLocation.fromNamespaceAndPath("sencly",name)).orElseThrow().value();
            source.clearContent();
            int slot=0;
            var grid=new java.util.ArrayList<ItemStack>();
            for(var ing:live.getIngredients()) {
                if(ing.isEmpty()) {grid.add(ItemStack.EMPTY);continue;}
                var sample=ing.getItems()[0].copyWithCount(1);
                source.setItem(slot++,sample.copy());
                grid.add(sample);
            }
            int width=live instanceof net.minecraft.world.item.crafting.ShapedRecipe shaped ? shaped.getWidth() : grid.size()==1?1:3;
            while(grid.size()%width!=0) grid.add(ItemStack.EMPTY);
            var input=net.minecraft.world.item.crafting.CraftingInput.of(width,grid.size()/width,grid);
            check(live.matches(input,l),"crafting grid matches "+name);
            if(n==0) {
                l.setBlockAndUpdate(a.getBlockPos().west(),Blocks.REDSTONE_BLOCK.defaultBlockState());
                for(int i=0;i<9;i++) a.process(i*5);
                check(a.cargo.isEmpty() && !source.isEmpty(),"redstone stops assembler");
                l.setBlockAndUpdate(a.getBlockPos().west(),Blocks.AIR.defaultBlockState());
            }
            for(int i=0;i<8;i++) a.process(i*5);
            check(ItemStack.matches(a.cargo,live.getResultItem(l.registryAccess())) && source.isEmpty(),
                "auto assemble "+name+" x"+a.cargo.getCount());
            var copy=(Assembler)copy(l,a);
            if(n==0) check(copy.recipeId.equals(a.recipeId) && copy.cargo.getCount()==4,"plan and product persist");
            a.cargo=ItemStack.EMPTY;
        }
        a.configure(new ItemStack(Sencly.COIL.get()));
        source.setItem(0,new ItemStack(Sencly.WIRE.get(),8));
        source.setItem(1,new ItemStack(Sencly.createItem("shaft"),2));
        for(int i=0;i<18;i++) a.process(i*5);
        check(a.cargo.getCount()==1 && source.getItem(0).getCount()==4 && source.getItem(1).getCount()==1,"blocked output preserves next batch");
        a.configure(new ItemStack(Sencly.COIL.get()));
        check(a.accept(new ItemStack(Sencly.WIRE.get())) && !a.accept(new ItemStack(Items.DIRT)),"belt feeds assembler input buffer");
        check(a.buffered()==1,"assembler buffer holds belt item");
        a.cargo=ItemStack.EMPTY;
        a.recipeId="sencly:processor";
        a.loadAdditional(a.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
        for(int i=0;i<8;i++) a.process(800+i*5);
        check(a.recipeId.equals("sencly:processor") && a.buffered()==1 && a.input.get(0).is(Sencly.WIRE.get()),
            "legacy powered recipe preserves queued input");
        int wireBefore=player.getInventory().countItem(Sencly.WIRE.get());
        a.collect(player);
        check(a.buffered()==0 && player.getInventory().countItem(Sencly.WIRE.get())==wireBefore+1,
            "legacy queued input is recoverable");
        a.cargo=ItemStack.EMPTY;
        a.configure(new ItemStack(Items.STICK));
        check(a.recipeId.equals("minecraft:stick"),"assembler selects vanilla recipe by sample");
        check(a.accept(new ItemStack(Items.OAK_PLANKS)) && a.accept(new ItemStack(Items.OAK_PLANKS)) && a.buffered()==2,"assembler accepts planks via belt");
        for(int i=0;i<8;i++) a.process(900+i*5);
        check(a.cargo.is(Items.STICK) && a.cargo.getCount()==4 && a.buffered()==0,"assembler crafts vanilla recipe from buffer");
        a.cargo=ItemStack.EMPTY;
        var r=(Refiner)station(l,9,6,Industry.REFINER.get(),Direction.EAST);
        check(Refiner.smeltable(l,new ItemStack(Items.SAND)) && !Refiner.smeltable(l,new ItemStack(Items.DIRT)),"refiner reads smelting recipes");
        check(r.accept(new ItemStack(Items.SAND)) && r.accept(new ItemStack(Items.COAL)) && r.charge==8,"refiner takes any smeltable item and fuel");
        for(int i=0;i<20;i++) r.process(i*5);
        check(r.head.is(Items.GLASS) && r.cargo.isEmpty() && r.charge==7,"refiner halves furnace time");
        barrel(l,a.getBlockPos().east());
        // Seed two fresh batches after the separate blocked-output and migration checks.
        source.clearContent();
        source.setItem(0,new ItemStack(Sencly.WIRE.get(),8));
        source.setItem(1,new ItemStack(Sencly.createItem("shaft"),2));
        a.configure(new ItemStack(Sencly.COIL.get()));
        var ore=plant.west(4);
        l.setBlockAndUpdate(ore.below(),Industry.REDSTONE.get().defaultBlockState());
        station(l,-4,0,Industry.MINER.get(),Direction.SOUTH);
        barrel(l,ore.south());
    }

    static int iron(ServerLevel l) {
        return outlets.stream().mapToInt(p->count(l,p,Items.IRON_INGOT)).sum();
    }
    static void run(ServerLevel l,ServerPlayer p) throws Exception {
        Route r=Route.get(l);
        if(++arrivalTicks==1) {
            spawn=p.blockPosition();
            var at=r.wreck;
            System.out.println("[SMOKE] wreck "+at+" spawn "+spawn);
            check(at!=null && l.getBlockState(at).is(Blocks.BARREL) && l.getBlockState(at.above(2)).is(Blocks.SEA_LANTERN),"wreck barrel and signal light");
            check(r.awaiting.contains(p.getUUID()) && !r.enrolled.contains(p.getUUID()) &&
                !p.getInventory().contains(new ItemStack(Sencly.TERMINAL.get())),"no equipment before recovery");
            check(!Sencly.recover(p,r),"cannot claim from spawn");
            var restored=Route.load(r.save(new net.minecraft.nbt.CompoundTag(),l.registryAccess()),l.registryAccess());
            check(restored.wreck.equals(at) && restored.awaiting.contains(p.getUUID()),"survivor and location persist before claim");
            p.getAbilities().flying=true;
            p.onUpdateAbilities();
            p.teleportTo(l,at.getX()+2.5,at.getY()+7,at.getZ()-13.0,7,19);
        }
        if(arrivalTicks<47) return;
        if(arrivalTicks==47) {
            var at=r.wreck;
            p.teleportTo(l,at.getX()+.5,at.getY()+1,at.getZ()-1.5,0,25);
            var event=new PlayerInteractEvent.RightClickBlock(p,InteractionHand.MAIN_HAND,at,
                new BlockHitResult(at.getCenter(),Direction.NORTH,at,false));
            NeoForge.EVENT_BUS.post(event);
            check(event.isCanceled() && r.enrolled.contains(p.getUUID()) && !r.awaiting.contains(p.getUUID()),"right click claims wreck");
            check(p.getInventory().countItem(Items.STONE_AXE)==1 &&
                p.getInventory().countItem(Items.OAK_LOG)==3 && p.getInventory().countItem(Items.COAL)==4 &&
                p.getInventory().countItem(Items.BREAD)==6 && p.getInventory().countItem(Items.REDSTONE)==2 &&
                p.getInventory().countItem(Sencly.TERMINAL.get())==1 && p.getInventory().contains(Sencly.guide()),
                "starter tools, guide and supplies recovered");
            check(p.getInventory().countItem(Industry.MINER.get().asItem())==0 &&
                p.getInventory().countItem(Industry.BELT.get().asItem())==0 &&
                p.getInventory().items.stream().noneMatch(s -> net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .getKey(s.getItem()).getNamespace().equals("create")), "no starter production line");
            check(p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(FieldKit.VISOR.get())
                && p.getInventory().countItem(FieldKit.LASER.get())==1 && p.getInventory().countItem(FieldKit.WRENCH.get())==1,
                "visor fitted, wrench and charged extractor issued");
            check(!Sencly.recover(p,r) && p.getInventory().countItem(Items.STONE_AXE)==1 &&
                p.getInventory().countItem(Items.OAK_LOG)==3,"claim once per player");
            // Recreate an unclaimed survivor in this isolated test. Loss of the barrel must not lock the kit.
            r.enrolled.remove(p.getUUID());
            r.awaiting.add(p.getUUID());
            p.getInventory().clearContent();
            l.setBlockAndUpdate(at,Blocks.AIR.defaultBlockState());
            Wreck.signal(l,r);
            check(r.enrolled.contains(p.getUUID()) && p.getInventory().countItem(Items.STONE_AXE)==1 &&
                p.getInventory().countItem(Items.OAK_LOG)==3,
                "salvage fallback within four blocks if barrel destroyed");
            p.teleportTo(l,spawn.getX()+.5,spawn.getY(),spawn.getZ()+.5,0,0);
            p.getAbilities().flying=false;
            p.onUpdateAbilities();
        }
        tick++;
        if(tick==20) {
            var file=ServerQuestFile.INSTANCE;
            check(file!=null && file.getAllTasks().size()==QUEST_COUNT && file.getAllChapters().size()==QUEST_CHAPTERS,"server quest graph");
            check(file.getQuest(0x5200000000000012L)!=null,"industrial branch endpoint");
            final long base=0x5200000000000000L;
            // First entry is the quest; remaining entries are the complete set of direct prerequisites.
            for(long[] row:new long[][]{
                {0x105,1},{0x101,0x105},{0x19,3},{0x201,0x204},{0x204,0x6200000000000005L - base},
                {0x801,0x204},{0x803,0x802},{0x804,0x803},{0x809,0x804},{0x810,0x809},{0x808,0x814},{0x815,0x814},{0x816,0x808,0x815},
                {0x817,0x816},{0x818,0x817},{0x819,0x817},{0x820,0x818},{0x821,0x820},{0x822,0x819,0x821},
                {0x404,0x403},{0x601,0x403},{0x602,0x601},{0x603,0x602},{0x604,0x603},{0x606,0x604},{0x605,0x604},
                {0x205,0x201},{0x305,0x302},{0x405,0x402},{0x508,0x507}}) {
                var quest=file.getQuest(base+row[0]);
                check(quest!=null && quest.streamDependencies().count()==row.length-1,"quest prerequisites "+Long.toHexString(row[0]));
                for(int i=1;i<row.length;i++)
                    check(quest.hasDependency(file.getQuest(base+row[i])),"quest dependency "+Long.toHexString(row[0])+" <- "+Long.toHexString(row[i]));
            }
            BeltMotion motion=new BeltMotion();
            motion.record(100,new ItemStack(Items.RAW_IRON),ItemStack.EMPTY,Direction.WEST,false);
            var old=motion.sample(104);
            check(old.progress(104)==.8f && old.progress(105.5)==1 && old.progress(110)==1,"late snapshot holds at endpoint");
            motion.record(105,ItemStack.EMPTY,new ItemStack(Items.RAW_IRON),Direction.NORTH,false);
            motion.record(100,ItemStack.EMPTY,ItemStack.EMPTY,Direction.NORTH,false);
            check(motion.sample(104.9)==old && motion.sample(105).head().is(Items.RAW_IRON) &&
                motion.sample(106).progress(106)==.2f,"ordered half-slot handoff and stale update ignored");
            final long workshopBase=0x6200000000000000L;
            for(long[] row:new long[][]{
                {workshopBase+1,base+4},
                {workshopBase+7,base+0x810},
                {workshopBase+0x13,workshopBase+9,workshopBase+0x12,workshopBase+0x11}}) {
                var quest=file.getQuest(row[0]);
                check(quest!=null && quest.streamDependencies().count()==row.length-1,"workshop prerequisites "+Long.toHexString(row[0]));
                for(int i=1;i<row.length;i++)
                    check(quest.hasDependency(file.getQuest(row[i])),"workshop dependency "+Long.toHexString(row[0])+" <- "+Long.toHexString(row[i]));
            }
            check(p.getInventory().contains(new ItemStack(Sencly.TERMINAL.get())), "starter terminal");
            check(p.getInventory().contains(Sencly.guide()), "first login handbook");
            for(String key:new String[]{"terminal","star_alloy","star_belts","star_mechanisms","miner","belt","miner_batch","belt_batch","smelter","splitter","visor","visor_mk2","wrench","extractor","extractor_mk2","power_cell","charging_dock","turbine","particle_container"})
                check(l.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("sencly",key)).isPresent(),key);
            var natural=Industry.scan(l,p.blockPosition());
            System.out.println("[SMOKE] natural veins "+natural);
            check(!natural.isEmpty(),"new normal terrain and deposit scan");
            line=new BlockPos(0,112,0);
            for(var floor:BlockPos.betweenClosed(line.offset(-5,-1,-6),line.offset(10,-1,8)))
                l.setBlockAndUpdate(floor,Blocks.SMOOTH_STONE.defaultBlockState());
            p.teleportTo(l,line.getX()+4.5,line.getY()+1,line.getZ()+4.5,155,27);
            for(int z=-2;z<=2;z+=2) {
                BlockPos a=line.south(z);
                for(int x=-1;x<=1;x++) for(int j=-1;j<=0;j++)
                    l.setBlockAndUpdate(a.offset(x,-1,j),(z==0?Industry.COPPER:z<0?Industry.IRON:Industry.COAL).get().defaultBlockState());
                l.setBlockAndUpdate(a,Industry.MINER.get().defaultBlockState());
                click(p,a);
                check(((Machine)l.getBlockEntity(a)).direction()==Direction.EAST,"rotate machine");
                for(int i=1;i<=4;i++)
                    l.setBlockAndUpdate(a.east(i),Industry.BELT.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.EAST));
                l.setBlockAndUpdate(a.east(5),(z<0?Blocks.FURNACE:Blocks.BARREL).defaultBlockState());
                var m=(Machine)l.getBlockEntity(a);
                check(m.ore()!=null && m.ore().left(r.production,l.getGameTime())==10000,"fresh 10000 unit deposit");
                check(!m.mine(Production.HARD,l.getGameTime()),"optional coal requirement");
            }
            check(natural.keySet().containsAll(java.util.List.of(Industry.IRON.get(),Industry.COPPER.get(),Industry.COAL.get())),"all three minerals on seed 328");
            if(!natural.containsKey(Industry.REDSTONE.get())) natural=Industry.scan(l,new BlockPos(0,64,0));
            check(natural.containsKey(Industry.REDSTONE.get()),"natural redstone patch found by survey");
            for(var pos:natural.values())
                check(l.getBlockEntity(pos) instanceof OreCell c && c.mined==0,"generated mineral block entity");
            // Count a full 10k depletion without accelerating time in the rest of the world.
            var sample=new OreCell(line,Industry.IRON.get().defaultBlockState());
            for(int k=0;k<10000;k++) if(!sample.take(r.production,k)) throw new AssertionError("early depletion "+k);
            check(sample.mined==10000&&!sample.take(r.production,10000),"exact 10000 units then depletion");
            check(sample.take(Production.FREE,11000)&&sample.mined==10000,"infinite leaves finite count unchanged");
            var regen=new Production(10000,20,false,false,true);
            check(!sample.take(regen,21998) && sample.take(regen,21999) && sample.mined==1,"10 minute regeneration");
            var savedOre=new OreCell(line,Industry.IRON.get().defaultBlockState());
            savedOre.loadAdditional(sample.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
            check(savedOre.mined==1 && savedOre.lastUse==21999,"ore count persistence");
            r.production=Production.FREE;
            check(Route.load(r.save(new net.minecraft.nbt.CompoundTag(),l.registryAccess()),l.registryAccess()).production.equals(Production.FREE),
                "world settings persistence");
            r.production=Production.STANDARD;
            // Four independently ticking miners feed a single eastbound line from the north.
            bus=line.north(4);
            for(int x=0;x<8;x++)
                l.setBlockAndUpdate(bus.east(x),Industry.BELT.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.EAST));
            for(int x=0;x<4;x++) {
                var a=bus.east(x).north();
                l.setBlockAndUpdate(a.below(),Industry.IRON.get().defaultBlockState());
                l.setBlockAndUpdate(a,Industry.MINER.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.SOUTH));
            }
            l.setBlockAndUpdate(bus.east(8),Blocks.BARREL.defaultBlockState());
            var ref=line.west(4);
            l.setBlockAndUpdate(ref.below(),Industry.IRON.get().defaultBlockState());
            l.setBlockAndUpdate(ref,Industry.MINER.get().defaultBlockState());
            var idle=(Machine)l.getBlockEntity(ref);
            for(int k=0;k<64;k++) if(!idle.mine(r.production,l.getGameTime())) throw new AssertionError("buffer stopped");
            check(idle.cargo.getCount()==64 && idle.ore().mined==64&&!idle.mine(r.production,l.getGameTime())&&
                idle.ore().mined==64,"64 buffer and full auto-stop");
            l.setBlockAndUpdate(ref,Blocks.AIR.defaultBlockState());
            l.setBlockAndUpdate(ref,Industry.MINER.get().defaultBlockState());
            check(((Machine)l.getBlockEntity(ref)).ore().mined==64,"rebuild keeps ore consumption");
            var end=(BarrelBlockEntity)l.getBlockEntity(line.east(5));
            for(int i=0;i<end.getContainerSize();i++) end.setItem(i,new ItemStack(Items.STONE,64));
            l.setBlockAndUpdate(line.south(2).east(4),Industry.BELT.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.SOUTH));
            l.setBlockAndUpdate(line.south(3).east(4),Blocks.BARREL.defaultBlockState());
            workshop(l,p);
            industrial(l,p);
        }
        if(tick==25) {
            p.setShiftKeyDown(false);
            var device=testNode.west(2);
            var m=place(l,device,Industry.BELT.get());
            p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(FieldKit.WRENCH.get()));
            var height=WrenchGrid.height(l.getBlockState(device));
            var hit=new BlockHitResult(WrenchGrid.point(Direction.UP,device,.5,.125,0,height),Direction.UP,device,false);
            var ctx=new net.minecraft.world.item.context.UseOnContext(p,InteractionHand.MAIN_HAND,hit);
            FieldKit.WRENCH.get().useOn(ctx);
            check(m.direction()==Direction.SOUTH,"wrench preview direction matches applied south output");
            p.setShiftKeyDown(true);
            var east=new BlockHitResult(WrenchGrid.point(Direction.UP,device,.875,.5,0,height),Direction.UP,device,false);
            FieldKit.WRENCH.get().useOn(new net.minecraft.world.item.context.UseOnContext(p,InteractionHand.MAIN_HAND,east));
            check(m.direction()==Direction.EAST && !m.extract,"sneak selection matches preview without toggling extraction");
            var vertical=new BlockHitResult(WrenchGrid.point(Direction.UP,device,.5,.5,0,height),Direction.UP,device,false);
            FieldKit.WRENCH.get().useOn(new net.minecraft.world.item.context.UseOnContext(p,InteractionHand.MAIN_HAND,vertical));
            check(m.direction()==Direction.EAST,"vertical wrench grid cell cannot change output");
            p.setShiftKeyDown(false);
            l.setBlockAndUpdate(device,Blocks.AIR.defaultBlockState());
            for(int x=-3;x<=9;x++) {
                l.setBlockAndUpdate(new BlockPos(x,117,7),Blocks.SMOOTH_STONE.defaultBlockState());
                l.setBlockAndUpdate(new BlockPos(x,118,7),Blocks.AIR.defaultBlockState());
                l.setBlockAndUpdate(new BlockPos(x,119,7),Blocks.AIR.defaultBlockState());
            }
            l.setBlockAndUpdate(testNode,Industry.REDSTONE.get().defaultBlockState());
            p.teleportTo(l,-2.5,118,7.5,-90,0);
            p.getInventory().selected=0;
            p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(FieldKit.LASER.get()));
            p.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
            oreBefore=p.getInventory().countItem(Items.REDSTONE);
        }
        if(tick==76) {
            var stack=p.getMainHandItem();
            check(stack.is(FieldKit.LASER.get()) && p.getOffhandItem().isEmpty(),"long F does not swap hands");
            var node=(OreCell)l.getBlockEntity(testNode);
            var battery=new FieldKit.Battery(stack);
            check(node.mined>0 && p.getInventory().countItem(Items.REDSTONE)==oreBefore+node.mined &&
                battery.getEnergyStored()==4000-100*node.mined,"remote extraction, shared node debit and FE cost x"+node.mined);
            var cap=stack.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.ITEM);
            check(cap!=null && cap.receiveEnergy(4000,true)==100*node.mined && cap.getEnergyStored()<4000 &&
                cap.receiveEnergy(4000,false)==100*node.mined && battery.getEnergyStored()==4000,"FE simulated and actual charge");
            battery.spend(4000);
            check(!battery.spend(1) && FieldKit.LASER.get().use(l,p,InteractionHand.MAIN_HAND).getResult()==
                net.minecraft.world.InteractionResult.FAIL,"empty extractor cannot draw power");
            p.setShiftKeyDown(true);
            FieldKit.LASER.get().use(l,p,InteractionHand.MAIN_HAND);
            p.setShiftKeyDown(false);
            check(battery.getEnergyStored()==2000,"redstone field recharge");
            var upgraded=new ItemStack(FieldKit.LASER2.get());
            var advanced=new FieldKit.Battery(upgraded);
            check(advanced.getEnergyStored()==12000 && advanced.spend(80) && new FieldKit.Battery(upgraded.copy()).getEnergyStored()==11920,
                "Mk.II charge survives item copy");
            var cell=new ItemStack(FieldKit.CELL.get());
            var source=cell.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.ITEM);
            check(source!=null && source.getEnergyStored()==0 && source.receiveEnergy(9000,false)==8000 &&
                source.extractEnergy(9000,true)==8000 && source.getEnergyStored()==8000,"power cell starts empty, caps at 8000 FE and simulated drain is safe");
            p.setItemInHand(InteractionHand.OFF_HAND,cell);
            p.setShiftKeyDown(true);
            FieldKit.LASER.get().use(l,p,InteractionHand.MAIN_HAND);
            p.setShiftKeyDown(false);
            check(source.getEnergyStored()==6000 && battery.getEnergyStored()==4000 &&
                p.getInventory().countItem(Items.REDSTONE)==oreBefore+node.mined,"offhand transfer only fills deficit and preserves redstone");
            p.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
            p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Sencly.TERMINAL.get()));
            for(int x=-3;x<=9;x++) l.setBlockAndUpdate(new BlockPos(x,117,7),Blocks.AIR.defaultBlockState());
            l.setBlockAndUpdate(testNode,Blocks.AIR.defaultBlockState());
        }
        if(tick==90) {
            l.setBlockAndUpdate(line.offset(3,0,5),Blocks.SMOOTH_STONE.defaultBlockState());
            p.teleportTo(l,line.getX()+3.1,line.getY()+1,line.getZ()+5.7,141,26);
            var file=ServerQuestFile.INSTANCE;
            check(file.getTeamData(p).orElseThrow().isCompleted(file.getQuest(0x5200000000000001L)),"salvage advancement completes first quest");
            var end=(BarrelBlockEntity)l.getBlockEntity(line.east(5));
            var stuck=(Machine)l.getBlockEntity(line.east(4));
            check(stuck.head.is(Items.RAW_COPPER) && end.getItem(0).is(Items.STONE),"full inventory blocks output");
            end.setItem(0,ItemStack.EMPTY);
        }
        if(tick>20 && tick<380 && tick%5==0) {
            for(int[] point:new int[][]{{3,0},{5,0},{4,1},{2,1},{2,3},{1,2}}) {
                var f=(Smelter)l.getBlockEntity(plant.offset(point[0],0,point[1]));
                if(f.charge==0) f.accept(new ItemStack(Items.COAL));
            }
        }
        if(tick==130) {
            ingotsBefore=iron(l);
            minerBefore=((Machine)l.getBlockEntity(plant)).ore().mined;
            for(String id:new String[]{"crusher","assembler","miner_mk2","splitter_batch"})
                check(p.getRecipeBook().contains(ResourceLocation.fromNamespaceAndPath("sencly",id)),"vanilla book unlock "+id);
            check(count(l,plant.west(4).south(),Items.REDSTONE)>0,"redstone extracted and delivered");
            check(count(l,plant.east(10).south(3),Sencly.COIL.get())==2,"two automated coil batches delivered");
            straightStart=count(l,sorting.east(3),Items.COAL);
            rightStart=count(l,sorting.east(2).south(),Items.COAL);
            baseline=((BarrelBlockEntity)l.getBlockEntity(bus.east(8))).getItem(0).getCount();
            oreAtStart=((Machine)l.getBlockEntity(line)).ore().mined;
            var m=(Machine)l.getBlockEntity(bus.east(6));
            var restored=new Machine(m.getBlockPos(),m.getBlockState());
            restored.loadAdditional(m.saveWithoutMetadata(l.registryAccess()),l.registryAccess());
            check(m.head.is(Items.RAW_IRON)&&m.cargo.is(Items.RAW_IRON)&&ItemStack.matches(m.head,restored.head)
                &&ItemStack.matches(m.cargo,restored.cargo),"full belt with both slots and save");
        }
        if(tick==165) {
            p.teleportTo(l,5.55,112,-1.65,165,31);
        }
        if(tick==230) {
            int units=iron(l)-ingotsBefore;
            int minedUnits=((Machine)l.getBlockEntity(plant)).ore().mined-minerBefore;
            check(minedUnits==10 && units==20,"Mk.II to two crushers to four furnaces, 100 ticks "+minedUnits+" raw -> "+units+" ingots");
            int sent=((BarrelBlockEntity)l.getBlockEntity(bus.east(8))).getItem(0).getCount()-baseline;
            int mined=((Machine)l.getBlockEntity(line)).ore().mined-oreAtStart;
            check(mined==5,"miner 5 units in 100 game ticks, measured "+mined);
            check(sent==20,"merged belt 20 units in 100 game ticks, measured "+sent);
            var alone=(Machine)l.getBlockEntity(line.west(4));
            check(alone.cargo.is(Items.RAW_IRON)&&alone.charge==0,"standalone mine works without fuel");
            var count=alone.ore().mined;
            check(alone.mine(Production.FREE,l.getGameTime())&&alone.ore().mined==count,"infinite miner keeps finite reserve");
            alone.charge=1;
            check(alone.mine(Production.HARD,l.getGameTime())&&alone.charge==0,"challenge consumes fuel");
            check(((BarrelBlockEntity)l.getBlockEntity(line.east(5))).getItem(0).is(Items.RAW_COPPER),"resume to barrel");
            check(((BarrelBlockEntity)l.getBlockEntity(line.south(3).east(4))).getItem(0).is(Items.COAL),"corner belt to barrel");
            check(((net.minecraft.world.Container)l.getBlockEntity(line.north(2).east(5))).getItem(0).is(Items.RAW_IRON),"feed furnace");
            int straight=count(l,sorting.east(3),Items.COAL)-straightStart;
            int right=count(l,sorting.east(2).south(),Items.COAL)-rightStart;
            check(straight==10 && right==10,"extractor and splitter in 100 ticks "+straight+"+"+right);
            l.setBlockAndUpdate(new BlockPos(6,114,14),Blocks.SMOOTH_STONE.defaultBlockState());
            p.teleportTo(l,6.2,115,14.8,149,36);
        }
        // The last ingot must traverse a splitter and three more belt tiles (up to 35 ticks).
        if(tick==255) {
            var f=(Smelter)l.getBlockEntity(foundry.east(2));
            check(f.charge==0 && !f.cargo.isEmpty() && count(l,foundry.east(6),Items.IRON_INGOT)==4 &&
                count(l,foundry.east(4).south(3),Items.IRON_INGOT)==4,"one coal produces eight ingots then waits, stores "+count(l,foundry.east(6),Items.IRON_INGOT)+"+"+count(l,foundry.east(4).south(3),Items.IRON_INGOT)+" charge "+f.charge+" raw "+f.cargo.getCount());
            l.setBlockAndUpdate(foundry.east(2).north(),Industry.BELT.get().defaultBlockState().setValue(MachineBlock.FACING,Direction.SOUTH));
            var coal=(Machine)l.getBlockEntity(foundry.east(2).north());
            coal.cargo=new ItemStack(Items.COAL);
            coal.entry=Direction.SOUTH;
            coal.sync();
        }
        if(tick==325) {
            var f=(Smelter)l.getBlockEntity(foundry.east(2));
            check(f.charge<=6 && f.charge>=4,"belt refuel and resume");
            l.setBlockAndUpdate(plant.offset(6,4,7),Blocks.SMOOTH_STONE.defaultBlockState());
            p.teleportTo(l,plant.getX()+6.5,plant.getY()+5,plant.getZ()+7.5,148,40);
        }
        if(tick==385) {
            var pos=line.south(42);
            for(var floor:BlockPos.betweenClosed(pos.offset(-5,-1,-2),pos.offset(6,-1,6)))
                l.setBlockAndUpdate(floor,Blocks.SMOOTH_STONE.defaultBlockState());
            var dock=(Dock)place(l,pos,Industry.DOCK.get());
            var source=barrel(l,pos.west(2));
            var fuel=barrel(l,pos.above());
            fuel.setItem(0,new ItemStack(Items.CHARCOAL,3));
            dock.process(l.getGameTime());
            check(fuel.getItem(0).getCount()==3 && dock.charge==0,"dock consumes no idle fuel");
            source.setItem(0,new ItemStack(FieldKit.CELL.get()));
            place(l,pos.west(),Industry.BELT.get()).extract=true;
            place(l,pos.east(),Industry.BELT.get());
            barrel(l,pos.east(2));
            var other=pos.east().south(2);
            var pad=(Dock)place(l,other,Industry.DOCK.get());
            var cap=l.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK,other,Direction.UP);
            check(cap!=null && cap.receiveEnergy(9999,true)==8000 && pad.charge==0 &&
                cap.receiveEnergy(4000,false)==4000 && pad.charge==4000,"dock FE input and simulation");
            check(pad.accept(new ItemStack(Items.COAL)) && !pad.accept(new ItemStack(Items.COAL)) &&
                !pad.accept(new ItemStack(Items.STONE)) && pad.accept(new ItemStack(FieldKit.CELL.get())) &&
                !pad.accept(new ItemStack(FieldKit.LASER.get())),"dock rejects overfill, unrelated inputs and duplicate item");
            l.setBlockAndUpdate(other.south(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            pad.process(l.getGameTime());
            check(pad.charge==8000 && new FieldKit.Battery(pad.cargo).getEnergyStored()==0,"dock redstone pause");
            l.setBlockAndUpdate(other.south(),Blocks.AIR.defaultBlockState());
            pad.process(l.getGameTime());
            var restored=(Dock)copy(l,pad);
            check(restored.charge==7500 && new FieldKit.Battery(restored.cargo).getEnergyStored()==500,"partial charge persists in save");
            l.setBlockAndUpdate(pos.offset(3,0,4),Blocks.SMOOTH_STONE.defaultBlockState());
            p.teleportTo(l,3.7,113,46.7,141,31);
        }
        if(tick==510) {
            var pos=line.south(42);
            var dock=(Dock)l.getBlockEntity(pos);
            var dest=(BarrelBlockEntity)l.getBlockEntity(pos.east(2));
            var fuel=(BarrelBlockEntity)l.getBlockEntity(pos.above());
            check(dest.getItem(0).is(FieldKit.CELL.get()) && new FieldKit.Battery(dest.getItem(0)).getEnergyStored()==8000 &&
                dock.charge==0 && dock.cargo.isEmpty() && fuel.getItem(0).getCount()==1,"empty cell -> belt -> dock -> belt -> full cell, two charcoal used");
            var pad=(Dock)l.getBlockEntity(pos.east().south(2));
            check(pad.charge==0 && pad.cargo.is(FieldKit.CELL.get()) &&
                new FieldKit.Battery(pad.cargo).getEnergyStored()==8000,"full dock holds item at blocked output");
            p.teleportTo(l,line.getX()+4,line.getY()+1,line.getZ()+4,150,29);
            home=line.west(48).north(3);
            front=home.east(48);
            for(var floor:BlockPos.betweenClosed(front.offset(-16,-1,-16),front.offset(16,-1,16)))
                l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            l.setBlockAndUpdate(home,Blocks.BARREL.defaultBlockState());
            l.setBlockAndUpdate(front,Blocks.BARREL.defaultBlockState());
            click(p,home);
            OutpostService.interact(r,p,home.east(4),false);
            check(home.equals(r.home)&&r.front==null,"reject short route");
            click(p,front);
            check(front.equals(r.front),"link outpost");
            click(p,front);
            check(OutpostService.active(r)==null,"deny empty start");
            var b=(BarrelBlockEntity)l.getBlockEntity(home);
            b.setItem(0,new ItemStack(Sencly.createItem("copper_sheet"),12));
            click(p,front);
            check(OutpostService.active(r)!=null && b.getItem(0).getCount()==11,"first shipment");
            OutpostService.interact(r,p,front,true);
            check(OutpostService.active(r)==null && r.front!=null,"abort without losing route");
            click(p,front);
            for(int i=0;i<300 && OutpostService.active(r)!=null;i++) {
                Raid cur=OutpostService.active(r);
                if(cur.delay==0) for(var h:cur.mobs) h.teleportTo(front.getX(),front.getY()+1,front.getZ());
                cur.tick(l,r);
            }
        }
        if(tick>20 && tick%100==0 && OutpostService.active(r)!=null) {
            Raid cur=OutpostService.active(r);
            System.out.println("[SMOKE] "+tick+" wave="+cur.wave+" shield="+cur.shield+" hull="+cur.hull);
        }
        if(tick>=510 && OutpostService.active(r)==null) {
            var b=(BarrelBlockEntity)l.getBlockEntity(home);
            int used=11-b.getItem(0).getCount();
            check(r.wins==1 && p.getInventory().contains(new ItemStack(Sencly.CORE.get())),"three waves and reward");
            check(used>=7,"navigation and auto-supply, copper plates used="+used);
            var saved=Route.load(r.save(new net.minecraft.nbt.CompoundTag(),l.registryAccess()),l.registryAccess());
            check(saved.enrolled.contains(p.getUUID())&&front.equals(saved.front)&&saved.wins==1,"save round trip");
            b.setItem(0,new ItemStack(Sencly.createItem("copper_sheet"),1));
            click(p,front);
            Raid raid=OutpostService.active(r);
            check(raid!=null,"restart");
            raid.wave=2;
            raid.delay=1;
            raid.tick(l,r);
            for(var h:raid.mobs) h.teleportTo(front.getX(),front.getY()+1,front.getZ());
            raid.tick(l,r);
            check(OutpostService.active(r)==null && r.wins==1 && r.front.equals(front),"lost wave preserves route without reward");
            var fb=(BarrelBlockEntity)l.getBlockEntity(front);
            fb.setItem(0,new ItemStack(Sencly.createItem("copper_sheet"),1));
            click(p,front);
            raid=OutpostService.active(r);
            check(raid!=null && fb.getItem(0).isEmpty(),"local copper fallback after loss");
            raid.delay=1;
            raid.tick(l,r);
            var mobs=java.util.List.copyOf(raid.mobs);
            check(!mobs.isEmpty(),"live intruders");
            l.setBlockAndUpdate(front,Blocks.AIR.defaultBlockState());
            OutpostService.tick(r,l);
            check(OutpostService.active(r)==null && r.front==null && home.equals(r.home) && mobs.stream().noneMatch(h->h.isAlive()),
                "destroyed outpost cleans wave and preserves base");
            verifyNewFrameworks(l, p);
            requestsBook=true;
        }
    }

    private static void placeBlueprint(ServerLevel level, BlockPos origin, plan.sencly.multiblock.MultiblockBlueprint bp,
                                       plan.sencly.multiblock.MultiblockBlueprint.Pos eHatch,
                                       plan.sencly.multiblock.MultiblockBlueprint.Pos iHatch) {
        var facing = plan.sencly.multiblock.MultiblockBlueprint.Facing.NORTH;
        var originPos = plan.sencly.multiblock.MultiblockHost.toPos(origin);
        for (var s : bp.slotsForTiers(1)) {
            var wp = facing.toWorld(originPos, s.lx(), s.ly(), s.lz());
            String id = s.preferredBlockId();
            if (wp.equals(eHatch)) id = "sencly:energy_hatch";
            else if (wp.equals(iHatch)) id = "sencly:item_hatch";
            var blk = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
            level.setBlockAndUpdate(plan.sencly.multiblock.MultiblockHost.toBlockPos(wp), blk.defaultBlockState());
        }
    }

    private static void verifyTitanium(ServerLevel world) {
        BlockPos ore=null;
        // Only this disposable-world probe loads chunks. Gameplay scanning never does.
        outer: for (int cx=0;cx<6;cx++) for (int cz=0;cz<6;cz++) {
            var chunk=world.getChunk(cx,cz);
            for (var pos:chunk.getBlockEntitiesPos()) {
                if(chunk.getBlockState(pos).is(Industry.TITANIUM.get())) {
                    ore=pos.immutable();
                    break outer;
                }
            }
        }
        String label=world.dimension().location().toString();
        check(ore!=null && world.isEmptyBlock(ore.above()) && world.getBlockEntity(ore) instanceof OreCell,
            label+" generated a natural, accessible titanium outcrop");
        check(Industry.scan(world,ore,64,Production.STANDARD).containsKey(Industry.TITANIUM.get()),
            label+" titanium terminal survey");
        var drill=place(world,ore.above(),Industry.MINER.get());
        var cell=drill.ore();
        var raw=plan.sencly.stellaris.StellarisItems.RAW_TITANIUM.get();
        long now=world.getGameTime();
        var samples=net.minecraft.world.level.block.Block.getDrops(world.getBlockState(ore),world,ore,cell);
        check(samples.size()==1 && samples.getFirst().is(raw) && samples.getFirst().getCount()==1, label+" one destructive sample");
        cell.mined=Production.STANDARD.capacity();
        check(net.minecraft.world.level.block.Block.getDrops(world.getBlockState(ore),world,ore,cell).isEmpty(),
            label+" exhausted deposit cannot drop a bonus sample");
        cell.mined=0;
        check(drill.period(Production.STANDARD)==20 && drill.mine(Production.STANDARD,now)
            && drill.cargo.is(raw) && cell.left(Production.STANDARD,now)==9999, label+" Mk.I extracts raw Ti");
        world.removeBlock(ore.above(),false);
        drill=place(world,ore.above(),Industry.MINER2.get());
        check(drill.period(Production.STANDARD)==10 && drill.mine(Production.FREE,now) && drill.cargo.is(raw)
            && cell.mined==1, label+" Mk.II replacement and infinite mode preserve the debit");
        drill.cargo=new ItemStack(raw,64);
        check(!drill.mine(Production.STANDARD,now) && cell.mined==1, label+" blocked output preserves reserve");
        drill.cargo=ItemStack.EMPTY;
        var renew=new Production(1,20,false,false,true);
        check(!drill.mine(renew,now) && drill.mine(renew,now+OreCell.RECOVERY), label+" depletion and renewal");
    }

    private static void verifySealedVisor(ServerLevel world, ServerPlayer p) {
        var head=net.minecraft.world.entity.EquipmentSlot.HEAD;
        var oldHead=p.getItemBySlot(head);
        var oldHand=p.getOffhandItem();
        BlockPos sample=p.blockPosition().east(3);
        var previous=world.getBlockState(sample);
        try {
            world.setBlockAndUpdate(sample,Industry.TITANIUM.get().defaultBlockState());
            var helmet=BuiltInRegistries.ITEM.get(ResourceLocation.parse("stellaris:space_suit_helmet"));
            p.setItemSlot(head,new ItemStack(helmet));
            p.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(FieldKit.VISOR2.get()));
            var scan=VisorScan.scan(p,142);
            check(scan!=null && scan.radius()==96 && scan.hits().stream().anyMatch(hit ->
                hit.kind().equals("titanium") && hit.pos().equals(sample) && hit.remaining()==10_000)
                && p.getItemBySlot(head).is(helmet),"space helmet relays Mk.II visor, including titanium reserve");
            p.setItemSlot(head,new ItemStack(Items.IRON_HELMET));
            check(VisorScan.equipped(p)==null,"ordinary helmet cannot relay pocket visor");
        } finally {
            p.setItemSlot(head,oldHead);
            p.setItemInHand(InteractionHand.OFF_HAND,oldHand);
            world.setBlockAndUpdate(sample,previous);
        }
    }

    private static void verifyFreight(ServerLevel home, ServerPlayer player, ServerLevel moon, BlockPos dest,
                                      BlockPos from, java.util.UUID team) {
        var bp=plan.sencly.multiblock.MultiblockBlueprint.INTERSTELLAR_TOWER;
        placeBlueprint(home,dest,bp,null,null);
        placeBlueprint(moon,from,bp,null,null);
        var src=(LogisticsTower.TowerBE)moon.getBlockEntity(from);
        var dst=(LogisticsTower.TowerBE)home.getBlockEntity(dest);
        check(src.checkAndUpdate(moon).formed() && dst.checkAndUpdate(home).formed(),"Ti freight towers formed");
        src.rebindTeam(team); dst.rebindTeam(team);
        src.mode=LogisticsMath.Mode.SUPPLY;
        dst.mode=LogisticsMath.Mode.DEMAND;
        src.channel=dst.channel=16;
        // The whole probe runs inside one ServerTickEvent.Post, before newly placed towers get
        // their first block tick. Register both endpoints as the regular block tickers would.
        src.tickServer(moon);
        dst.tickServer(home);
        dst.energy=24_000;
        var raw=plan.sencly.stellaris.StellarisItems.RAW_TITANIUM.get();
        src.setItem(LogisticsTower.SLOT_VESSELS,new ItemStack(LogisticsTower.VESSEL.get()));
        dst.setItem(LogisticsTower.SLOT_FILTER,new ItemStack(raw));
        var hit=new BlockHitResult(Vec3.atCenterOf(dest),Direction.UP,dest,false);
        LogisticsTower.INTERSTELLAR.get().useItemOn(new ItemStack(Sencly.TERMINAL.get()),dst.getBlockState(),
            home,dest,player,InteractionHand.MAIN_HAND,hit);
        check(dst.bulkOnly,"terminal toggles cross-planet batching on demand tower");
        var status=new net.minecraft.nbt.CompoundTag();
        dst.writeJade(status);
        check(status.getInt("Peers")==1 && status.getBoolean("BulkOnly"),"Jade sees online source and bulk mode");
        src.setItem(0,new ItemStack(raw,10));
        src.setItem(1,new ItemStack(raw,5));
        src.setItem(2,new ItemStack(Items.COAL,64));
        LogisticsTower.dispatchWaitingTowers(home.getServer());
        check(dst.energy==24_000 && src.getItem(0).getCount()==10 && dst.getItem(0).isEmpty()
            && dst.titaniumReceived==0,"15 eligible samples plus unrelated cargo: no early dispatch");
        src.setItem(1,new ItemStack(raw,6));
        for(int i=1;i<6;i++) dst.setItem(i,new ItemStack(Items.STONE,64));
        dst.setItem(0,new ItemStack(raw,49));
        LogisticsTower.dispatchWaitingTowers(home.getServer());
        check(dst.energy==24_000 && src.getItem(1).getCount()==6 && dst.getItem(0).getCount()==49
            && dst.titaniumReceived==0,"15 free slots: no partial load, FE loss or manual credit");
        dst.setItem(0,new ItemStack(raw,48));
        LogisticsTower.dispatchWaitingTowers(home.getServer());
        check(dst.energy==12_000 && src.getItem(0).isEmpty() && src.getItem(1).isEmpty()
            && src.getItem(2).getCount()==64 && dst.getItem(0).getCount()==64 && dst.titaniumReceived==16
            && dst.tripsTotal==1,"mixed supply slots, one 16-Ti dispatch to home, one FE charge: trips="+dst.tripsTotal
                +" energy="+dst.energy+" credited="+dst.titaniumReceived+" in slot="+dst.getItem(0).getCount());
        var restored=new LogisticsTower.TowerBE(dest,dst.getBlockState());
        restored.loadAdditional(dst.saveWithoutMetadata(home.registryAccess()),home.registryAccess());
        check(restored.bulkOnly && restored.titaniumReceived==16 && restored.getItem(0).getCount()==64,
            "delivery record and batching survive NBT");
        restored.rebindTeam(java.util.UUID.randomUUID());
        check(!restored.bulkOnly && restored.titaniumReceived==0 && restored.getItem(0).getCount()==64,
            "tower rebind clears old team's receipt, preserves inventory");
        var file=ServerQuestFile.INSTANCE;
        var data=file.getNullableTeamData(team);
        var receipt=file.getTask(0x5300000000000822L);
        check(data!=null && receipt instanceof dev.ftb.mods.ftbquests.quest.task.CustomTask,
            "FTB custom receipt loaded for current team");
        FreightReceipt.sign(player,team);
        check(!data.isCompleted(receipt),"receipt blocked before prerequisite quests");
        // Only seed the two parents in this disposable integration world; the transfer above is real.
        data.setCompleted(0x5200000000000819L,new java.util.Date());
        data.setCompleted(0x5200000000000821L,new java.util.Date());
        data.clearCachedProgress();
        check(data.canStartTasks(receipt.getQuest()),"completed both shipment prerequisites");
        LogisticsTower.INTERSTELLAR.get().useWithoutItem(dst.getBlockState(),home,dest,player,hit);
        player.closeContainer();
        check(data.isCompleted(receipt) && data.getProgress(receipt)==1 && dst.getItem(0).getCount()==64,
            "owned demand tower signs FTB receipt without consuming shipment");
    }

    private static void verifyFabrication(ServerLevel world,ServerPlayer player) {
        var layouts=java.util.List.of(plan.sencly.multiblock.MultiblockBlueprint.INDUCTION_FURNACE,
            plan.sencly.multiblock.MultiblockBlueprint.LITHOGRAPHY_ARRAY,plan.sencly.multiblock.MultiblockBlueprint.ORBITAL_LINE);
        var prior=player.position();
        int tested=0;
        for (int station=0;station<3;station++) {
            var bp=layouts.get(station);
            BlockPos origin=line.offset(station*9,49,10);
            var second=plan.sencly.multiblock.MultiblockHost.toPos(origin.below());
            placeBlueprint(world,origin,bp,second,null);
            var cell=(Fabricator)world.getBlockEntity(origin);
            cell.bindIfNeeded(player);
            check(cell.checkAndUpdate(world).formed() && cell.lanes==2,bp.id()+" dual hatch formation");
            var jobs=Fabricator.recipes(world,station);
            cell.tick(world);
            player.teleportTo(world,origin.getX()+0.5,origin.getY(),origin.getZ()-32,0,0);
            check(!cell.control(player,2),"remote controls refused from 32 blocks");
            player.teleportTo(world,origin.getX()+0.5,origin.getY(),origin.getZ()-2.5,0,0);
            if(station==1) {
                cell.receiveMultiblockEnergy(800,false);
                for(int i=0;i<200;i++) cell.tick(world);
                check(cell.purity==200 && cell.energy==0,"powered cleanroom purge");
            }
            for(int j=0;j<jobs.size();j++) {
                var h=jobs.get(j);
                var recipe=h.value();
                var port=cell.multiblockItems();
                check(cell.control(player,2) && cell.shown==j,"lock order "+h.id());
                for(int i=0;i<recipe.inputs().size();i++)
                    check(port.insertItem(i,recipe.inputs().get(i).copy(),false).isEmpty(),"feed "+h.id()+" #"+i);
                if(recipe.hot()) {
                    cell.tick(world);
                    check(cell.status==Fabricator.Status.HEAT,"stellar smelting requires phase coils");
                    for (var slot:bp.slotsForTiers(1)) if (slot.role()==plan.sencly.multiblock.MultiblockBlueprint.Role.HEAT_COIL)
                        world.setBlockAndUpdate(origin.offset(slot.lx(),slot.ly(),slot.lz()),IndustrialWorks.PHASE_COIL.get().defaultBlockState());
                    check(cell.checkAndUpdate(world).formed() && cell.phase,"phase upgrade");
                }
                if (j==0 && station==0) {
                    for (int i=0;i<recipe.inputs().size();i++) port.insertItem(i,recipe.inputs().get(i).copy(),false);
                    cell.tick(world);
                    check(cell.status==Fabricator.Status.POWER && cell.progress==0 && cell.batch==2,"dual batch waits for power");
                    cell.receiveMultiblockEnergy(recipe.rate()*2,false);
                    cell.tick(world);
                    cell.tick(world);
                    check(cell.progress==1 && cell.energy==0 && !cell.getItem(0).isEmpty(),"power loss preserves order");
                    cell.setItem(8,new ItemStack(Items.DIRT));
                    cell.tick(world);
                    check(cell.status==Fabricator.Status.OUTPUT && cell.progress==1,"blocked output preserves order");
                    cell.setItem(8,ItemStack.EMPTY);
                }
                int factor=j==0 && station==0?2:1;
                for(int step=0;step<=recipe.ticks() && cell.getItem(8).isEmpty();step++) {
                    cell.receiveMultiblockEnergy(1000,false);
                    cell.tick(world);
                }
                var out=port.extractItem(8,64,false);
                check(out.is(recipe.result().getItem()) && out.getCount()==recipe.result().getCount()*factor
                    && cell.isEmpty(),"fabricated "+h.id()+" x"+factor+" status="+cell.status+" result="+out);
                tested++;
            }
        }
        player.teleportTo(world,prior.x,prior.y,prior.z,0,0);
        check(tested==22,"all counted fabrication recipes completed");
    }

    private static void verifyNewFrameworks(ServerLevel l, ServerPlayer p) {
        var recipes = l.getServer().getRecipeManager();
        // 1. Verify all fixed research_shaped, chemistry, power, logistics, starship & mid-game Dyson Swarm recipes actually loaded!
        for (String id : java.util.List.of(
                "sencly:solar_panel", "sencly:thermal_generator", "sencly:energy_exchanger", "sencly:energy_cell",
                "sencly:chem_casing", "sencly:chemical_reactor", "sencly:processor_from_wafer",
                "sencly_stellaris:starship", "sencly_stellaris:logistics_casing", "sencly_stellaris:planetary_tower",
                "sencly_stellaris:logistics_drone", "sencly_stellaris:interstellar_tower", "sencly_stellaris:logistics_vessel",
                "sencly_stellaris:stellaris_rocket_engine", "sencly_stellaris:stellaris_rocket_station",
                "sencly_stellaris:stellaris_rocket_launch_pad", "sencly_stellaris:stellaris_fuel_bucket_from_chem",
                "sencly_stellaris:graviton_lens", "sencly_stellaris:solar_sail",
                "sencly_stellaris:space_warper_from_gravity", "sencly_stellaris:dyson_casing",
                "sencly_stellaris:rail_ejector", "sencly_stellaris:ray_receiver",
                "sencly_stellaris:vertical_silo", "sencly_stellaris:carrier_rocket")) {
            check(recipes.byKey(ResourceLocation.parse(id)).isPresent(), "live recipe loaded: " + id);
        }
        // 1b. Verify all sencly_early_parts.js surface backups, Foundry & Electric Assembler batch recipes loaded!
        for (String name : java.util.List.of("surface_electrum", "wood_pulp_paper", "mud_sand_clay"))
            recipeType(l, name, "minecraft:crafting");
        for (String name : java.util.List.of("foundry_coal_steel", "foundry_charcoal_steel", "foundry_graphite_steel",
                "foundry_andesite_alloy", "foundry_steel_coils", "foundry_steel_frame"))
            recipeType(l, name, "oritech:foundry");
        for (String name : java.util.List.of("batch_machine_casing", "batch_research_glass", "batch_power_cable",
                "steel_vacuum_tube", "plastic_circuit", "wafer_micro_crystal", "electric_turbine", "electric_particle_container"))
            check(recipes.byKey(ResourceLocation.fromNamespaceAndPath("sencly",name)).isEmpty(),
                "obsolete assembly shortcut removed: "+name);
        // Verify covered deposit scan + compass + 4-coal Smelter/Refiner hand buffering!
        BlockPos covOre = line.north(14).west(6);
        l.setBlockAndUpdate(covOre, Industry.COPPER.get().defaultBlockState());
        l.setBlockAndUpdate(covOre.above(), Blocks.SNOW_BLOCK.defaultBlockState());
        var covScan = Industry.scan(l, covOre.south(10), 24, Production.STANDARD);
        check(covScan.containsKey(Industry.COPPER.get()) && Industry.compass(10, -10).equals("东北"),
            "Industry.scan detects snow-covered outcrop and compass resolves bearing");
        l.setBlockAndUpdate(covOre.above(), Blocks.AIR.defaultBlockState());
        l.setBlockAndUpdate(covOre, Blocks.AIR.defaultBlockState());
        BlockPos bufPos = line.north(14).west(4);
        var bufSmelter = (Smelter) place(l, bufPos, Industry.SMELTER.get());
        check(bufSmelter.loadStack(new ItemStack(Items.COAL, 6)) == 4 && bufSmelter.charge == 32
                && bufSmelter.loadStack(new ItemStack(Items.COAL, 1)) == 0,
            "Smelter hand-loads up to 4 coal (32 heat) safely");
        var bufRefiner = (Refiner) place(l, bufPos.east(), Industry.REFINER.get());
        check(bufRefiner.loadStack(new ItemStack(Items.CHARCOAL, 5)) == 4 && bufRefiner.charge == 32,
            "Refiner hand-loads up to 4 charcoal (32 heat) safely");
        l.setBlockAndUpdate(bufPos, Blocks.AIR.defaultBlockState());
        l.setBlockAndUpdate(bufPos.east(), Blocks.AIR.defaultBlockState());

        // 2. Verify KubeJS Stellaris compat script removed conflicting generators & early rocket core!
        for (String banned : java.util.List.of(
                "stellaris:misc/coal_generator", "stellaris:misc/solar_panel",
                "stellaris:misc/diesel_generator", "stellaris:misc/rocket_engine")) {
            check(recipes.byKey(ResourceLocation.parse(banned)).isEmpty(), "kubejs disabled conflicting recipe: " + banned);
        }

        // 3. Verify 3D star_space and external stellaris:moon dimensions loaded live!
        var spaceKey = plan.sencly.stellaris.StarshipEntity.STAR_SPACE_KEY;
        var moonKey = net.minecraft.resources.ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("stellaris:moon"));
        ServerLevel starSpace = l.getServer().getLevel(spaceKey);
        ServerLevel moon = l.getServer().getLevel(moonKey);
        check(starSpace != null, "live 3D star_space dimension loaded");
        check(moon != null, "live external stellaris:moon dimension loaded");

        var mars=l.getServer().getLevel(net.minecraft.resources.ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("stellaris:mars")));
        check(mars!=null, "live external stellaris:mars dimension loaded");
        verifyTitanium(moon);
        verifyTitanium(mars);
        verifySealedVisor(l,p);

        // 4. Live DSP-spire Planetary Logistics Station (PLS) direct 3x3 hub/shaft/dish/mast formation (no pedestal), team ownership, hatches & drone dispatch!
        var teamId = plan.sencly.research.Research.teamId(p);
        check(teamId != null, "FTB team id resolved for test player");
        BlockPos plsA = line.north(24);
        BlockPos plsB = line.north(24).east(12);
        var facing = plan.sencly.multiblock.MultiblockBlueprint.Facing.NORTH;
        placeBlueprint(l, plsA, plan.sencly.multiblock.MultiblockBlueprint.PLANETARY_TOWER, null, null);
        var ePos = facing.toWorld(plan.sencly.multiblock.MultiblockHost.toPos(plsB), -1, 0, 1);
        var iPos = facing.toWorld(plan.sencly.multiblock.MultiblockHost.toPos(plsB), 1, 0, 1);
        placeBlueprint(l, plsB, plan.sencly.multiblock.MultiblockBlueprint.PLANETARY_TOWER, ePos, iPos);
        var supPls = (LogisticsTower.TowerBE) l.getBlockEntity(plsA);
        var demPls = (LogisticsTower.TowerBE) l.getBlockEntity(plsB);
        check(supPls != null && demPls != null && supPls.checkAndUpdate(l).formed() && demPls.checkAndUpdate(l).formed(),
            "DSP-spire PLS multiblock towers formed live");
        supPls.rebindTeam(teamId);
        demPls.rebindTeam(teamId);
        var eCap = l.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK,
            plan.sencly.multiblock.MultiblockHost.toBlockPos(ePos), Direction.WEST);
        var iCap = l.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,
            plan.sencly.multiblock.MultiblockHost.toBlockPos(iPos), Direction.EAST);
        check(eCap != null && eCap.receiveEnergy(1500, false) == 1000 && iCap != null && iCap.getSlots() == 6,
            "DSP-spire PLS energy_hatch (1000 FE/t) & item_hatch bound");
        supPls.mode = LogisticsMath.Mode.SUPPLY; supPls.channel = 1; supPls.energy = 20_000;
        supPls.setItem(0, new ItemStack(Items.IRON_INGOT, 16));
        supPls.setItem(LogisticsTower.SLOT_DRONES, new ItemStack(LogisticsTower.DRONE.get(), 2));
        demPls.mode = LogisticsMath.Mode.DEMAND; demPls.channel = 1; demPls.energy = 20_000;
        supPls.tickServer(l); demPls.tickServer(l);
        LogisticsTower.dispatchWaitingTowers(l.getServer());
        check(demPls.getItem(0).is(Items.IRON_INGOT) && demPls.getItem(0).getCount() == 16 && supPls.getItem(0).isEmpty(),
            "DSP-spire PLS team-bound drone dispatch moved 16 items on channel #1");

        // 5. Live 7x7x8 Cross-Dimension ILS (stellaris:moon -> minecraft:overworld) with full/empty Energy Cell filter!
        BlockPos ilsMoonPos = new BlockPos(0, 120, 0);
        BlockPos ilsHomePos = line.north(40);
        moon.setChunkForced(0, 0, true);
        try {
            placeBlueprint(moon, ilsMoonPos, plan.sencly.multiblock.MultiblockBlueprint.INTERSTELLAR_TOWER, null, null);
            placeBlueprint(l, ilsHomePos, plan.sencly.multiblock.MultiblockBlueprint.INTERSTELLAR_TOWER, null, null);
            var moonIls = (LogisticsTower.TowerBE) moon.getBlockEntity(ilsMoonPos);
            var homeIls = (LogisticsTower.TowerBE) l.getBlockEntity(ilsHomePos);
            check(moonIls != null && homeIls != null && moonIls.checkAndUpdate(moon).formed() && homeIls.checkAndUpdate(l).formed(),
                "7x7x8 ILS towers formed across Moon & Overworld");
            moonIls.rebindTeam(teamId);
            homeIls.rebindTeam(teamId);
            ItemStack fullCell = new ItemStack(TieredPower.ENERGY_CELL.get());
            TieredPower.setCellEnergy(fullCell, TieredPower.CELL_CAP);
            ItemStack emptyCell = new ItemStack(TieredPower.ENERGY_CELL.get());
            moonIls.mode = LogisticsMath.Mode.SUPPLY; moonIls.channel = 2; moonIls.energy = 40_000;
            moonIls.setItem(0, emptyCell.copy());
            moonIls.setItem(1, fullCell.copy());
            moonIls.setItem(LogisticsTower.SLOT_VESSELS, new ItemStack(LogisticsTower.VESSEL.get(), 1));
            homeIls.mode = LogisticsMath.Mode.DEMAND; homeIls.channel = 2; homeIls.energy = 40_000;
            homeIls.setItem(LogisticsTower.SLOT_FILTER, fullCell.copy());
            moonIls.tickServer(moon); homeIls.tickServer(l);
            LogisticsTower.dispatchWaitingTowers(l.getServer());
            check(homeIls.getItem(0).is(TieredPower.ENERGY_CELL.get())
                    && TieredPower.getCellEnergy(homeIls.getItem(0)) == TieredPower.CELL_CAP
                    && moonIls.getItem(0).is(TieredPower.ENERGY_CELL.get())
                    && TieredPower.getCellEnergy(moonIls.getItem(0)) == 0
                    && moonIls.getItem(1).isEmpty(),
                "7x7x8 ILS cross-dim Moon->Overworld shipped ONLY full 200k FE cell, leaving empty cell on Moon");
            verifyFreight(l, p, moon, ilsHomePos.above(16), ilsMoonPos.above(16), teamId);
        } finally {
            moon.setChunkForced(0, 0, false);
        }

        // 6. Live DSP/GTNH notched-vessel Chemical Tower 3x Titanium Acid Leaching!
        BlockPos chemPos = line.north(24).west(10);
        placeBlueprint(l, chemPos, plan.sencly.multiblock.MultiblockBlueprint.CHEMICAL_TOWER, null, null);
        var chem = (ChemicalTower.ReactorBE) l.getBlockEntity(chemPos);
        check(chem != null && chem.checkAndUpdate(l).formed(), "notched-vessel + 3x3 column Chemical Tower formed live");
        chem.receiveEnergy(30_000, false);
        chem.setItem(0, new ItemStack(plan.sencly.stellaris.StellarisItems.RAW_TITANIUM.get(), 1));
        chem.setItem(1, new ItemStack(ChemicalTower.SULFURIC_ACID.get(), 1));
        chem.bind(p);
        chem.tickServer(l);
        check(chem.getItem(0).getCount()==1 && chem.getEnergyStored()==30_000,"locked chemistry retains both stock and power");
        // 6b. Live Mid-Game Team-Gated Purple & Green Matrix synthesis + WorkshopVisual WORKING state + 3x3 WrenchGrid!
        var purpleItem = MatrixManufacturer.item("sencly:routing_data");
        var greenItem = MatrixManufacturer.item("sencly:orbital_data");
        // Unlock team tech nodes up through gravity_matrix so audit-round15 team tech gate is live-verified!
        plan.sencly.research.Research.unlockTree(p, false);
        for (String nodeId : plan.sencly.research.ResearchTree.NODES.keySet()) {
            if (nodeId.equals("antimatter_engineering")) break;
            var cost = plan.sencly.research.ResearchTree.NODES.get(nodeId).cost();
            if (cost.power() > 0) p.getInventory().add(new ItemStack(MatrixManufacturer.item("sencly:power_data"), cost.power()));
            if (cost.material() > 0) p.getInventory().add(new ItemStack(MatrixManufacturer.item("sencly:material_data"), cost.material()));
            if (cost.fabrication() > 0) p.getInventory().add(new ItemStack(MatrixManufacturer.item("sencly:fabrication_data"), cost.fabrication()));
            if (cost.routing() > 0) p.getInventory().add(new ItemStack(purpleItem, cost.routing()));
            if (cost.orbital() > 0) p.getInventory().add(new ItemStack(greenItem, cost.orbital()));
            check(plan.sencly.research.Research.research(p, nodeId), "team tech unlocked live: " + nodeId);
        }
        for (int t = 0; t < 125; t++) chem.tickServer(l);
        check(chem.getItem(ChemicalTower.OUT_PRIMARY).is(plan.sencly.stellaris.StellarisItems.TITANIUM_DUST.get())
                && chem.getItem(ChemicalTower.OUT_PRIMARY).getCount() == 3
                && chem.getItem(ChemicalTower.OUT_BYPRODUCT).is(ChemicalTower.SULFUR_DUST.get()),
            "Chemical Tower GTNH acid-leach produced 3x titanium_dust + 1x sulfur_dust");

        verifyFabrication(l,p);
        BlockPos matPos = line.north(24).west(18);
        placeBlueprint(l, matPos, plan.sencly.multiblock.MultiblockBlueprint.MATRIX_TOWER, null, null);
        var lab = (MatrixManufacturer) l.getBlockEntity(matPos);
        check(lab != null && lab.checkAndUpdate(l).formed(), "DSP-lab style Matrix Tower formed for Purple/Green synthesis");
        lab.bindResearchTeam(p);
        lab.manufacturing = true;
        lab.receiveEnergy(30_000, false);
        lab.setItem(0, new ItemStack(plan.sencly.stellaris.StellarisItems.TITANIUM_ALLOY.get(), 1));
        lab.setItem(1, new ItemStack(MatrixManufacturer.item("sencly:nav_module"), 1));
        lab.setItem(2, new ItemStack(ChemicalTower.SILICON_WAFER.get(), 2));
        lab.setItem(3, new ItemStack(ChemicalTower.PLASTIC_SHEET.get(), 2));
        lab.tick();
        check(l.getBlockState(matPos).getValue(WorkshopVisual.WORKING), "Matrix Tower WORKING visual active during batch");
        for (int t = 0; t < 185; t++) lab.tick();
        check(lab.getItem(8).is(purpleItem) && lab.getItem(8).getCount() == 4,
            "Matrix Tower produced 4x Purple Information Matrix live");
        lab.setItem(8, ItemStack.EMPTY);
        lab.setItem(0, new ItemStack(purpleItem, 1));
        lab.setItem(1, new ItemStack(DysonSwarm.GRAVITON_LENS.get(), 1));
        lab.setItem(2, new ItemStack(MatrixManufacturer.item("sencly:casimir_crystal"), 1));
        lab.setItem(3, new ItemStack(MatrixManufacturer.item("sencly:nav_module"), 1));
        for (int t = 0; t < 225; t++) lab.tick();
        check(lab.getItem(8).is(greenItem) && lab.getItem(8).getCount() == 4,
            "Matrix Tower produced 4x Green Gravity Matrix live");

        // Live 3x3 Visual-Only Field Wrench Direction Grid verification!
        BlockPos wPos = line.north(16);
        var wBelt = place(l, wPos, Industry.BELT.get());
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FieldKit.WRENCH.get()));
        double wH = WrenchGrid.height(l.getBlockState(wPos));
        var wHit = new BlockHitResult(WrenchGrid.point(Direction.UP, wPos, 0.5, 0.125, 0, wH), Direction.UP, wPos, false);
        FieldKit.WRENCH.get().useOn(new net.minecraft.world.item.context.UseOnContext(p, InteractionHand.MAIN_HAND, wHit));
        check(wBelt.direction() == Direction.SOUTH, "3x3 WrenchGrid direct click pointed belt SOUTH");

        // 6c. Live 5x7x5 Rail / 7x7x5 Ray / 5x5x9 Silo Dyson Swarm + Dyson Sphere Shell: EM-Rail Ejector + Vertical Silo + Ray Receiver + Graviton Lens boost!
        BlockPos ejPos = new BlockPos(line.getX() + 24, 150, line.getZ() - 24);
        BlockPos rxPos = new BlockPos(line.getX() + 30, 150, line.getZ() - 24);
        BlockPos siloPos = new BlockPos(line.getX() + 36, 150, line.getZ() - 24);
        placeBlueprint(l, ejPos, plan.sencly.multiblock.MultiblockBlueprint.RAIL_EJECTOR, null, null);
        var rxHatch = facing.toWorld(plan.sencly.multiblock.MultiblockHost.toPos(rxPos), 1, -1, 1);
        placeBlueprint(l, rxPos, plan.sencly.multiblock.MultiblockBlueprint.RAY_RECEIVER, rxHatch, null);
        placeBlueprint(l, siloPos, plan.sencly.multiblock.MultiblockBlueprint.VERTICAL_SILO, null, null);
        var ej = (DysonSwarm.EjectorBE) l.getBlockEntity(ejPos);
        var rx = (DysonSwarm.ReceiverBE) l.getBlockEntity(rxPos);
        var silo = (DysonSwarm.SiloBE) l.getBlockEntity(siloPos);
        check(ej != null && rx != null && silo != null
                && ej.checkAndUpdate(l).formed() && rx.checkAndUpdate(l).formed() && silo.checkAndUpdate(l).formed()
                && ej.skyClear && rx.skyClear && silo.skyClear,
            "Dyson EM-Rail Ejector 5x7x5, Ray Receiver 7x7x5 & Vertical Launching Silo 5x5x9 formed live with open sky");
        int sailsBefore = DysonSwarm.getActiveSails(l.getServer());
        int nodesBefore = DysonSwarm.getActiveNodes(l.getServer());
        ej.receiveEnergy(20_000, false);
        ej.setItem(0, new ItemStack(DysonSwarm.SOLAR_SAIL.get(), 2));
        for (int t = 0; t < 45; t++) ej.tickServer(l);
        int sailsAfter = DysonSwarm.getActiveSails(l.getServer());
        check(sailsAfter == sailsBefore + 1 && ej.countSails() == 1,
            "5x7x5 EM-Rail Ejector launched 1 Solar Sail into star orbit (active=" + sailsAfter + ")");
        // Place Accumulators at front face AND outside base energy_hatch to prove both direct & hatch power export!
        l.setBlockAndUpdate(rxPos.north(), PowerGrid.ACCUMULATOR.get().defaultBlockState());
        BlockPos rxHatchBlock = plan.sencly.multiblock.MultiblockHost.toBlockPos(rxHatch);
        l.setBlockAndUpdate(rxHatchBlock.east(), PowerGrid.ACCUMULATOR.get().defaultBlockState());
        var acc = (PowerGrid.Bank) l.getBlockEntity(rxPos.north());
        var accHatch = (PowerGrid.Bank) l.getBlockEntity(rxHatchBlock.east());
        var rxHatchCap = l.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK, rxHatchBlock, Direction.EAST);
        check(rxHatchCap != null && rxHatchCap.canExtract() && !rxHatchCap.canReceive(),
            "7x7x5 Ray Receiver energy_hatch auto-switches to output dynamo mode");
        rx.tickServer(l);
        int stdOut = rx.lastOutput;
        check(stdOut == DysonMath.rayReceiverOutput(sailsAfter, nodesBefore, true, false)
                && acc != null && acc.getEnergyStored() > 0 && accHatch != null && accHatch.getEnergyStored() > 0,
            "7x7x5 Ray Receiver generated " + stdOut + " FE/t and fed both controller & base energy_hatch Accumulators");
        rx.setItem(0, new ItemStack(DysonSwarm.GRAVITON_LENS.get(), 1));
        rx.tickServer(l);
        check(rx.lastOutput == DysonMath.rayReceiverOutput(sailsAfter, nodesBefore, true, true) && rx.lensTicks > 0,
            "7x7x5 Ray Receiver Graviton Lens boosted output 1.5x to " + rx.lastOutput + " FE/t");
        // Launch 1 Small Carrier Rocket from 5x5x9 Vertical Launching Silo -> builds Dyson Sphere Shell Node & boosts Receiver!
        silo.receiveEnergy(64_000, false);
        silo.setItem(0, new ItemStack(DysonSwarm.CARRIER_ROCKET.get(), 2));
        for (int t = 0; t < 65; t++) silo.tickServer(l);
        int nodesAfter = DysonSwarm.getActiveNodes(l.getServer());
        check(nodesAfter == nodesBefore + 1 && silo.countRockets() == 1,
            "5x5x9 Vertical Launching Silo launched 1 Carrier Rocket into Dyson Sphere shell (nodes=" + nodesAfter + ")");
        rx.tickServer(l);
        check(rx.lastOutput == DysonMath.rayReceiverOutput(sailsAfter, nodesAfter, true, true),
            "7x7x5 Ray Receiver scaled up with new Dyson Sphere node to " + rx.lastOutput + " FE/t");
        // Verify physical Solar Orbital Observation Deck materializes cleanly in 3D star_space!
        plan.sencly.stellaris.StarshipEntity.ensureObservationDeck(starSpace);
        BlockPos deckFloor = new BlockPos(
            (int) Math.round(plan.sencly.stellaris.StarspaceMath.DECK_X),
            (int) Math.round(plan.sencly.stellaris.StarspaceMath.DECK_Y) - 1,
            (int) Math.round(plan.sencly.stellaris.StarspaceMath.DECK_Z));
        check(!starSpace.getBlockState(deckFloor).isAir(),
            "Solar Orbital Observation Deck physically materialized in 3D star_space at " + deckFloor);

        // 7. Live NMS Starship flight: Overworld -> climb past Y=380 -> 3D star_space -> Onboard Mining Laser + Space Warper Jump -> Moon re-entry!
        var ship = new plan.sencly.stellaris.StarshipEntity(l, line.getX() + 0.5, 386.0, line.getZ() + 0.5, 45f, 7777);
        check(l.addFreshEntity(ship) && ship.getFuel() == 7777, "NMS Starship spawned live in Overworld");
        ItemStack packed = plan.sencly.stellaris.StarshipItem.createWithFuel(ship.getFuel());
        check(plan.sencly.stellaris.StarshipItem.readFuel(packed) == 7777, "Starship item fuel NBT round-trip");

        p.teleportTo(l, ship.getX(), ship.getY(), ship.getZ(), 45f, -30f);
        check(p.startRiding(ship, true), "pilot boarded starship cockpit");
        ship.tick(); // Breaks past Y=380 -> transfers BOTH pilot & starship to sencly_stellaris:star_space!
        ServerPlayer inSpacePilot = l.getServer().getPlayerList().getPlayer(p.getUUID());
        check(inSpacePilot != null && inSpacePilot.serverLevel().dimension().equals(spaceKey)
                && inSpacePilot.getVehicle() instanceof plan.sencly.stellaris.StarshipEntity,
            "live seamless climb past Y=380 transferred pilot + starship into 3D star_space");

        var spaceShip = (plan.sencly.stellaris.StarshipEntity) inSpacePilot.getVehicle();
        // 7b. Live Onboard Mining Laser in 3D star_space: place moon_desh_ore asteroid ahead & laser-mine raw_titanium straight to inventory!
        BlockPos oreAhead = BlockPos.containing(spaceShip.getX(), spaceShip.getY() + 1.15, spaceShip.getZ() + 10.0);
        var deshOre = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("stellaris:moon_desh_ore"));
        starSpace.setBlockAndUpdate(oreAhead, deshOre.defaultBlockState());
        inSpacePilot.setYRot(0.0f);
        inSpacePilot.setXRot(0.0f);
        int tiBefore = inSpacePilot.getInventory().countItem(plan.sencly.stellaris.StellarisItems.RAW_TITANIUM.get());
        boolean mined = spaceShip.fireMiningLaser(inSpacePilot);
        int tiAfter = inSpacePilot.getInventory().countItem(plan.sencly.stellaris.StellarisItems.RAW_TITANIUM.get());
        check(mined && starSpace.getBlockState(oreAhead).isAir() && tiAfter > tiBefore,
            "Starship Onboard Mining Laser mined asteroid ore in star_space & beamed raw_titanium to cockpit");

        // 7c. Live Space Warper Hyperdrive Warp Jump toward Moon, then atmospheric re-entry!
        var bodies = plan.sencly.stellaris.StarshipNet.serverBodies(l.getServer());
        var moonBody = plan.sencly.stellaris.StarspaceMath.findByDimension(bodies, "stellaris:moon").orElseThrow();
        Vec3 toMoon = new Vec3(moonBody.x() - spaceShip.getX(), moonBody.y() - spaceShip.getY(), moonBody.z() - spaceShip.getZ()).normalize();
        float yawToMoon = (float) Math.toDegrees(Math.atan2(-toMoon.x, toMoon.z));
        float pitchToMoon = (float) Math.toDegrees(-Math.asin(net.minecraft.util.Mth.clamp(toMoon.y, -1.0, 1.0)));
        inSpacePilot.setYRot(yawToMoon);
        inSpacePilot.setXRot(pitchToMoon);
        boolean warped = spaceShip.hyperdriveWarp(inSpacePilot);
        double distAfterWarp = moonBody.distanceTo(spaceShip.getX(), spaceShip.getY(), spaceShip.getZ());
        check(warped && distAfterWarp <= moonBody.atmoRadius() + 50.0,
            "Starship Space Warper Hyperdrive jumped straight to Moon outer approach (" + Math.round(distAfterWarp) + "m)");

        // Wait out transitionCooldown and fly directly into Moon's atmospheric shell!
        spaceShip.setPos(moonBody.x(), moonBody.y(), moonBody.z());
        for (int t = 0; t < 72 && inSpacePilot.serverLevel().dimension().equals(spaceKey); t++) {
            spaceShip.setPos(moonBody.x(), moonBody.y(), moonBody.z());
            spaceShip.tick();
            inSpacePilot = l.getServer().getPlayerList().getPlayer(p.getUUID());
            if (inSpacePilot == null) break;
        }
        check(inSpacePilot != null && inSpacePilot.serverLevel().dimension().equals(moonKey)
                && inSpacePilot.getVehicle() instanceof plan.sencly.stellaris.StarshipEntity moonShip
                && moonShip.getReentryTicks() > 0 && moonShip.getY() >= 300.0,
            "live 3D star_space -> stellaris:moon atmospheric re-entry transferred pilot + starship with plasma reentry active");
        if (inSpacePilot.getVehicle() != null) {
            var v = inSpacePilot.getVehicle();
            inSpacePilot.stopRiding();
            v.discard();
        }
    }
}
