package flint.mod;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;

/** Plays scripted scenarios in a throwaway flat world. Started by tools/gametest.py, never shipped. */
public final class FlintGameTest implements ClientModInitializer {
    private static final int FLOOR=-60;
    /** A naturally generated world instead of the flat one. */
    private static final boolean WILD=System.getProperty("flint.test","").matches("wild|stroll");
    private final List<String> report=new ArrayList<>();
    private boolean failed, launched, started;
    private MinecraftServer server;
    private ServerPlayerEntity player;

    /** Everything the companion has said above the hotbar since the last order. */
    private final List<String> said=java.util.Collections.synchronizedList(new ArrayList<>());

    @Override public void onInitializeClient(){
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((text,overlay)->{said.add(text.getString());System.out.println("[flint-said] "+text.getString());});
        Thread launcher=new Thread(()->{
            var mc=MinecraftClient.getInstance();
            while(mc==null||!(mc.currentScreen instanceof net.minecraft.client.gui.screen.TitleScreen)||mc.getOverlay()!=null){
                sleep(100);mc=MinecraftClient.getInstance();
            }
            var client=mc;
            client.execute(()->{
                if(launched)return;
                launched=true;
                var rules=new GameRules();
                rules.get(GameRules.DO_MOB_SPAWNING).set(WILD,null);
                rules.get(GameRules.DO_DAYLIGHT_CYCLE).set(false,null);
                rules.get(GameRules.DO_WEATHER_CYCLE).set(false,null);
                client.createIntegratedServerLoader().createAndStart("flint-test",
                    new LevelInfo("flint-test",GameMode.SURVIVAL,false,Difficulty.NORMAL,true,rules,DataConfiguration.SAFE_MODE),
                    new GeneratorOptions(Long.getLong("flint.seed",1),WILD,false),
                    r->r.get(RegistryKeys.WORLD_PRESET).entryOf(WILD?WorldPresets.DEFAULT:WorldPresets.FLAT).value().createDimensionsRegistryHolder(),
                    client.currentScreen);
            });
        },"flint-test-launcher");
        launcher.setDaemon(true);launcher.start();
        ServerTickEvents.END_SERVER_TICK.register(s->{
            if(started||s.getPlayerManager().getPlayerList().isEmpty())return;
            started=true;server=s;player=s.getPlayerManager().getPlayerList().getFirst();
            Thread runner=new Thread(this::run,"flint-test-runner");
            runner.setDaemon(true);runner.start();
        });
    }

    private void run(){
        try{
            check("arrives in a new Survival world",()->flint()!=null,400);
            on(()->{
                // Not invulnerable: mobs ignore a player they cannot hurt.
                player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.RESISTANCE,-1,4,false,false));
                player.getServerWorld().setTimeOfDay(18000);return null;});
            if(System.getProperty("flint.test","").equals("stroll"))stroll();
            else if(WILD)wild();
            else{
            damageValues();
            group("recovery",this::recovery);group("following",this::following);group("worlds",this::otherWorlds);
            group("guarding",this::guarding);group("mining",this::mining);
            group("talking",this::talking);group("fishing",this::fishing);group("felling",this::felling);group("looks",this::looks);group("living",this::living);
            }
        }catch(Throwable t){
            failed=true;report.add("ERROR "+t);t.printStackTrace();
        }
        report.add(failed?"RESULT FAIL":"RESULT PASS");
        try{Files.write(Path.of("flint-test-report.txt"),report);}catch(java.io.IOException e){e.printStackTrace();}
        // Vanilla can spin forever on "Saving worlds" if it stops while chunks are still being generated.
        ticks(100);
        var mc=MinecraftClient.getInstance();
        mc.execute(mc::scheduleStop);
    }

    private void group(String name,Runnable scenarios){
        String only=System.getProperty("flint.test","");
        if(only.isEmpty()||List.of(only.split(",")).contains(name))scenarios.run();
    }

    private void damageValues(){
        now("iron sword deals 6, diamond axe deals 9",()->FlintGuard.damage(new ItemStack(Items.IRON_SWORD))==6
            &&FlintGuard.damage(new ItemStack(Items.DIAMOND_AXE))==9);
        now("rotten flesh, stew and golden apples are not eaten",()->FlintRecovery.nutrition(new ItemStack(Items.ROTTEN_FLESH))==0
            &&FlintRecovery.nutrition(new ItemStack(Items.MUSHROOM_STEW))==0&&FlintRecovery.nutrition(new ItemStack(Items.GOLDEN_APPLE))==0
            &&FlintRecovery.nutrition(new ItemStack(Items.BREAD))==5);
    }

    private void recovery(){
        reset(0);
        on(()->{flint().setHealth(10);give(Items.BREAD,3);return null;});
        check("eats bread and heals",()->flint().getHealth()>=20&&count(Items.BREAD)==1,200);
        reset(0);
        on(()->{flint().setHealth(20);return null;});
        check("heals slowly without food",()->flint().getHealth()>=21,200);
        on(()->{flint().damage(flint().getDamageSources().generic(),2);give(Items.BREAD,1);return null;});
        hold("does not eat right after being hurt",()->count(Items.BREAD)==1,60);
        reset(0);
        on(()->{
            var w=player.getServerWorld();
            for(var p:BlockPos.iterate(9,FLOOR,-1,11,FLOOR+1,1))w.setBlockState(p,Blocks.LAVA.getDefaultState());
            flint().refreshPositionAndAngles(10.5,FLOOR,.5,0,0);return null;});
        check("jumps out of lava to the owner",()->flint()!=null&&near(6)&&!flint().isInLava()&&!flint().isOnFire(),60);
        hold("and lives",()->flint()!=null&&flint().getHealth()>0,40);
    }

    private void following(){
        reset(0);
        on(()->{move(60,0);return null;});
        check("catches up after 60 blocks",()->near(5),80);
        seen("catches up after 60 blocks");
        on(()->{move(1500,0);return null;});
        check("catches up after 1500 blocks",()->near(5),300);
        seen("catches up after 1500 blocks");
        on(()->{move(-1500,0);return null;});
        check("is found again when its chunk has unloaded",()->near(5),400);
        seen("is found again when its chunk has unloaded");
        reset(0);
        on(()->{
            var w=player.getServerWorld();
            var f=flint();
            var box=new BlockPos(13,FLOOR,0);
            for(var p:BlockPos.iterate(box.add(-1,0,-1),box.add(1,2,1)))
                w.setBlockState(p,p.getX()==13&&p.getZ()==0&&p.getY()<FLOOR+2?Blocks.AIR.getDefaultState():Blocks.GLASS.getDefaultState());
            f.refreshPositionAndAngles(13.5,FLOOR,.5,0,0);
            return null;
        });
        check("gets out when walled in",()->near(6),200);
        reset(0);
        on(()->{give(Items.WOODEN_PICKAXE,1);ore(Blocks.COAL_ORE,0,1,2);return order(0);});
        ticks(15);
        now("is at work",()->flint().gather().active());
        on(()->{move(1500,0);return null;});
        check("follows when the owner vanishes in the middle of a job",()->near(6),700);
        seen("follows when the owner vanishes in the middle of a job");
        reset(0);
        on(()->{flint().setSitting(true);move(60,0);return null;});
        hold("stays where it was told to wait",()->flint().getX()<10,60);
    }

    private void otherWorlds(){
        reset(0);
        on(()->{give(Items.BREAD,7);return null;});
        on(()->{
            var nether=server.getWorld(World.NETHER);
            for(var p:BlockPos.iterate(-6,79,-6,6,84,6))
                nether.setBlockState(p,p.getY()==79?Blocks.STONE.getDefaultState():Blocks.AIR.getDefaultState());
            player.teleport(nether,.5,80,.5,Set.of(),0,0);
            return null;
        });
        check("follows into the Nether with its bag",()->player.getWorld().getRegistryKey()==World.NETHER
            &&flint()!=null&&flint().getWorld()==player.getWorld()&&near(6)&&count(Items.BREAD)==7,200);
        seen("follows into the Nether with its bag");
        on(()->{move(0,0);return null;});
        check("follows back to the Overworld",()->flint()!=null&&flint().getWorld()==player.getWorld()&&near(6)
            &&count(Items.BREAD)==7,200);
        seen("follows back to the Overworld");
        now("is never duplicated",()->{
            int total=0;
            for(var w:server.getWorlds())total+=w.getEntitiesByType(FlintMod.FLINT,f->true).size();
            return total==1;
        });
    }

    private void guarding(){
        for(var type:List.of(EntityType.HUSK,EntityType.SKELETON,EntityType.SKELETON,EntityType.SPIDER)){
            reset(0);
            var mob=on(()->{arm(Items.IRON_SWORD);if(type==EntityType.SKELETON)flint().loadout().setStack(5,new ItemStack(Items.SHIELD));return foe(type,6,player);});
            // A kiting skeleton may escape: chasing it past the guard range would leave the owner alone.
            check((type==EntityType.SKELETON?"defeats or drives off ":"defeats ")+type.getUntranslatedName()+" attacking the owner",
                ()->flint().getHealth()>FlintGuard.RETREAT_HEALTH&&(!mob.isAlive()
                    ||type==EntityType.SKELETON&&mob.getHealth()<mob.getMaxHealth()&&mob.squaredDistanceTo(player)>FlintGuard.LEASH_SQ),400);
            report.add("     health left "+on(()->flint()==null?0:flint().getHealth())+", foe "+on(()->mob.getHealth()+" at "+Math.sqrt(mob.squaredDistanceTo(player))+" target "+mob.getTarget()));
            if(type==EntityType.SKELETON)now("the shield takes hits",()->flint().loadout().getStack(5).getDamage()>0);
            now("the sword wears out",()->flint().isAlive()&&weapon().getDamage()>0);
        }
        reset(0);
        var self=on(()->{arm(Items.IRON_AXE);return foe(EntityType.HUSK,4,flint());});
        check("defends itself with an axe",()->!self.isAlive(),300);
        reset(0);
        var creeper=on(()->{arm(Items.IRON_SWORD);var c=foe(EntityType.CREEPER,3,player);c.setAiDisabled(true);return c;});
        hold("does not hit creepers",()->creeper.getHealth()==creeper.getMaxHealth(),60);
        reset(0);
        var calm=on(()->{arm(Items.IRON_SWORD);var c=foe(EntityType.HUSK,3,null);c.setAiDisabled(true);return c;});
        hold("does not start fights",()->calm.getHealth()==calm.getMaxHealth(),60);
        reset(0);
        var far=on(()->{arm(Items.IRON_SWORD);flint().setSitting(true);var c=foe(EntityType.HUSK,6,player);c.setAiDisabled(true);c.setTarget(player);return c;});
        hold("does not chase while waiting",()->far.isAlive()&&Math.abs(flint().getX()-1.5)<1.5,60);
        on(()->{far.discard();return null;});
    }

    private void mining(){
        on(()->{player.getServerWorld().setTimeOfDay(6000);return null;});
        reset(0);
        on(()->{give(Items.STONE_PICKAXE,1);ore(Blocks.IRON_ORE,0,1,2);return order(0);});
        check("mines a three-block iron vein",()->!flint().gather().active()&&count(Items.RAW_IRON)==3,500);
        now("the pickaxe wears by three",()->flint().bag().getStack(0).getDamage()==3);
        reset(0);
        on(()->{give(Items.STONE_PICKAXE,1);ore(Blocks.DIAMOND_ORE,0);return order(0);});
        hold("refuses diamond with a stone pickaxe",()->!flint().gather().active()&&at(0).isOf(Blocks.DIAMOND_ORE),30);
        reset(0);
        on(()->{give(Items.IRON_PICKAXE,1);ore(Blocks.DEEPSLATE_DIAMOND_ORE,1);return order(1);});
        check("mines deepslate diamond at head height",()->count(Items.DIAMOND)==1,400);
        reset(0);
        on(()->{give(Items.IRON_PICKAXE,1);ore(Blocks.REDSTONE_ORE,0);var r=order(0);
            player.getServerWorld().setBlockState(orePos(0),at(0).with(net.minecraft.block.RedstoneOreBlock.LIT,true));return r;});
        check("mines redstone that lights up on touch",()->count(Items.REDSTONE)>=4,400);
        reset(0);
        on(()->{give(Items.IRON_PICKAXE,1);for(int i=1;i<9;i++)give(Items.WOODEN_SWORD,1);ore(Blocks.IRON_ORE,0);return order(0);});
        hold("leaves ore alone when the bag is full",()->at(0).isOf(Blocks.IRON_ORE),40);
        reset(0);
        on(()->{give(Items.STONE_PICKAXE,1);ore(Blocks.IRON_ORE,0,1);
            player.getServerWorld().setBlockState(orePos(1).up(),Blocks.LAVA.getDefaultState());return order(0);});
        check("stops the vein next to lava",()->!flint().gather().active()&&count(Items.RAW_IRON)==1,300);
        now("the block under lava is untouched",()->at(1).isOf(Blocks.IRON_ORE));
        reset(0);
    }

    private void talking(){
        now("understands orders by name only",()->intent("Флинт, жди тут")==FlintSpeech.Intent.WAIT
            &&intent("флинт ко мне!")==FlintSpeech.Intent.COME&&intent("Flint, follow me")==FlintSpeech.Intent.FOLLOW
            &&intent("Флинт, добудь уголь")==FlintSpeech.Intent.ORE&&FlintSpeech.parse("Флинт, найди железо",null).ore()==Items.RAW_IRON
            &&intent("Флинт, сруби дерево")==FlintSpeech.Intent.WOOD&&intent("Флинт, порыбачь")==FlintSpeech.Intent.FISH
            &&intent("Флинт, абракадабра")==FlintSpeech.Intent.UNKNOWN&&intent("Флинт, вернись домой")==FlintSpeech.Intent.HOME&&intent("Флинт!")==FlintSpeech.Intent.STATUS
            &&FlintSpeech.parse("жди меня",null)==null&&FlintSpeech.parse("флинтлок лучше",null)==null
            &&FlintSpeech.parse("Мурзик, стоп","Мурзик").intent()==FlintSpeech.Intent.STOP);
        reset(0);
        chat("Флинт, жди");
        check("waits when told in chat",()->flint().isSitting(),60);
        on(()->{move(60,0);return null;});
        hold("keeps waiting far away",()->flint().getX()<10,40);
        chat("Флинт, ко мне");
        check("comes from afar when called",()->near(6)&&!flint().isSitting(),100);
        seen("comes from afar when called");
        reset(0);
        on(()->{flint().setSitting(true);flint().refreshPositionAndAngles(10.5,FLOOR,.5,0,0);return null;});
        chat("Флинт, за мной");
        check("hears an order from ten blocks",()->!flint().isSitting()&&near(5),160);
        reset(0);
        on(()->{give(Items.STONE_PICKAXE,1);ore(Blocks.IRON_ORE,0,1);return null;});
        chat("Флинт, добудь железо");
        check("finds and mines iron on request",()->count(Items.RAW_IRON)==2,400);
        reset(0);
        on(()->{give(Items.STONE_PICKAXE,1);player.getServerWorld().setBlockState(new BlockPos(11,FLOOR,0),Blocks.IRON_ORE.getDefaultState());return null;});
        chat("Флинт, найди железо");
        hold("only points at ore out of the owner's reach",()->!flint().gather().active()&&count(Items.RAW_IRON)==0,60);
        now("tells directions apart",()->FlintSeek.side(player,player.getEyePos().add(5,0,0)).equals("ahead")
            &&FlintSeek.side(player,player.getEyePos().add(-5,0,0)).equals("behind")
            &&FlintSeek.side(player,player.getEyePos().add(0,0,5)).equals("right")
            &&FlintSeek.side(player,player.getEyePos().add(0,0,-5)).equals("left"));
        reset(0);
        on(()->{give(Items.DIAMOND_PICKAXE,1);ore(Blocks.ANCIENT_DEBRIS,0);return order(0);});
        check("mines ore known only from the shared tag",()->count(Items.ANCIENT_DEBRIS)==1,400);
        reset(0);
    }

    private void fishing(){
        reset(0);
        chat("Флинт, порыбачь");
        hold("does not fish without a rod",()->!flint().fishing().active(),30);
        on(()->{give(Items.FISHING_ROD,1);
            for(var p:BlockPos.iterate(4,FLOOR-1,-1,7,FLOOR-1,2))player.getServerWorld().setBlockState(p,Blocks.WATER.getDefaultState());return null;});
        chat("Флинт, порыбачь");
        check("casts a line",()->flint().fishing().active()&&flint().getMainHandStack().isOf(Items.FISHING_ROD),60);
        check("catches something and wears the rod",()->bagged()==2&&flint().bag().getStack(0).getDamage()==1,560);
        chat("Флинт, хватит");
        check("packs the rod away",()->!flint().fishing().active()&&flint().getMainHandStack().isEmpty(),60);
        chat("Флинт, порыбачь");
        check("starts again",()->flint().fishing().active(),60);
        on(()->{move(60,0);return null;});
        check("drops the line and follows when the owner leaves",()->!flint().fishing().active()&&near(6),120);
        on(()->{for(var p:BlockPos.iterate(4,FLOOR-1,-1,7,FLOOR-1,2))server.getOverworld().setBlockState(p,Blocks.GRASS_BLOCK.getDefaultState());return null;});
        reset(0);
    }

    private void felling(){
        reset(0);
        on(()->{tree(true);arm(Items.IRON_AXE);give(Items.OAK_SAPLING,1);return null;});
        chat("Флинт, сруби дерево");
        check("fells the whole tree",()->!flint().gather().active()&&count(Items.OAK_LOG)==4,500);
        now("plants a new one and wears the axe",()->player.getServerWorld().getBlockState(new BlockPos(5,FLOOR,0)).isOf(Blocks.OAK_SAPLING)
            &&weapon().getDamage()==4);
        reset(0);
        on(()->{tree(false);arm(Items.IRON_AXE);return null;});
        chat("Флинт, сруби дерево");
        hold("leaves log buildings alone",()->!flint().gather().active()&&count(Items.OAK_LOG)==0,60);
        reset(0);
    }

    /** Leaves pictures for a person to check that the companion is drawn properly beside rendering mods. */
    private void looks(){
        reset(0);
        on(()->{player.getServerWorld().setTimeOfDay(6000);arm(Items.IRON_SWORD);give(Items.FISHING_ROD,1);
            flint().loadout().setStack(0,new ItemStack(Items.IRON_HELMET));flint().loadout().setStack(5,new ItemStack(Items.SHIELD));
            flint().setSitting(true);flint().refreshPositionAndAngles(3.2,FLOOR,.5,90,0);return null;});
        ticks(60);
        on(()->{flint().speak(player,"Мечтаю о доме с камином, подоконником и бочкой рыбы.",false);return null;});
        ticks(10);shot("flint.png");
        client(()->{var w=MinecraftClient.getInstance().world;var f=w.getEntityById(flint().getId());
            var line=new StringBuilder("     sky light at him "+f.getBlockPos()+":");
            for(int dy=-1;dy<4;dy++)line.append(' ').append(w.getLightLevel(net.minecraft.world.LightType.SKY,f.getBlockPos().up(dy)));
            line.append(", four blocks aside ").append(w.getLightLevel(net.minecraft.world.LightType.SKY,f.getBlockPos().add(4,1,4))).append(", on the server ")
                .append(on(()->player.getServerWorld().getLightLevel(net.minecraft.world.LightType.SKY,flint().getBlockPos().up())));
            report.add(line.toString());});
        now("sits while waiting",()->flint().restPose()==1);
        on(()->{player.openHandledScreen(new net.minecraft.screen.SimpleNamedScreenHandlerFactory(
            (id,inv,user)->new FlintLoadoutHandler(id,inv,flint().loadout()),net.minecraft.text.Text.translatable("flint.menu.loadout")));return null;});
        ticks(20);shot("bag.png");
        // The server's "close" must reach the client first, or it would close the wheel instead of the bag.
        on(()->{player.closeHandledScreen();return null;});
        record("the bag closes",await(()->MinecraftClient.getInstance().currentScreen==null,60));
        ticks(5);
        boolean open=true;
        for(int i=0;i<10;i++){
            client(()->MinecraftClient.getInstance().setScreen(new FlintActionScreen((FlintEntity)MinecraftClient.getInstance().world.getEntityById(flint().getId()))));
            ticks(20);
            boolean now=MinecraftClient.getInstance().currentScreen instanceof FlintActionScreen;
            if(!now)client(()->{var mc=MinecraftClient.getInstance();var p=mc.player;
                var f=(FlintEntity)mc.world.getEntityById(flint().getId());
                report.add("     wheel closed: screen "+mc.currentScreen+" entity "+f+" removed "+(f==null||f.isRemoved())+" alive "+(f!=null&&f.isAlive())+" health "+(f==null?0:f.getHealth())
                    +" owner "+(f!=null&&f.isOwner(p))+" dist "+(f==null?0:f.squaredDistanceTo(p))+" reach "+(f!=null&&p.canInteractWithEntity(f,0))+" see "+(f!=null&&p.canSee(f))
                    +" me "+p.getPos()+" focused "+mc.isWindowFocused());});
            open&=now;
        }
        shot("wheel.png");
        record("the wheel stays open, ten times in a row",open);
        client(()->MinecraftClient.getInstance().setScreen(null));
        on(()->{flint().loadout().setStack(0,ItemStack.EMPTY);return null;});
        reset(0);
    }
    /** Where the player sees the companion, which is not always where the server has it. */
    private void seen(String after){
        record("the player sees it: "+after,await(()->{
            var mc=MinecraftClient.getInstance();var f=flint();
            if(f==null||mc.world==null)return false;
            var shown=mc.world.getEntityById(f.getId());
            return shown!=null&&shown.getPos().squaredDistanceTo(f.getPos())<9;},100));
    }
    private void client(Runnable work){MinecraftClient.getInstance().submit(work).join();}
    private void shot(String name){
        client(()->{var mc=MinecraftClient.getInstance();
            net.minecraft.client.util.ScreenshotRecorder.saveScreenshot(mc.runDirectory,name,mc.getFramebuffer(),text->{});});
    }
    private static FlintSpeech.Intent intent(String said){return FlintSpeech.parse(said,null).intent();}
    /** Typed by the client, so signing and other chat mods take part. */
    private void chat(String text){said.clear();client(()->MinecraftClient.getInstance().getNetworkHandler().sendChatMessage(text));}
    private int bagged(){int n=0;for(int i=0;i<9;i++)if(!flint().bag().getStack(i).isEmpty())n++;return n;}
    private void tree(boolean grown){
        var w=player.getServerWorld();
        w.setBlockState(new BlockPos(5,FLOOR-1,0),Blocks.DIRT.getDefaultState());
        for(int y=0;y<4;y++)w.setBlockState(new BlockPos(5,FLOOR+y,0),Blocks.OAK_LOG.getDefaultState());
        for(var p:BlockPos.iterate(4,FLOOR+2,-1,6,FLOOR+4,1))if(w.isAir(p))
            w.setBlockState(p,Blocks.OAK_LEAVES.getDefaultState().with(net.minecraft.block.LeavesBlock.PERSISTENT,!grown).with(net.minecraft.block.LeavesBlock.DISTANCE,1));
    }

    private void living(){
        reset(0);
        now("knows more than 750 lines ("+FlintLines.total()+")",()->FlintLines.total()>750);
        now("does not repeat himself",()->{
            var lines=new FlintLines();var seen=new java.util.HashSet<String>();
            for(int i=0;i<30;i++)if(!seen.add(lines.pick("calm",player.getRandom())))return false;
            return true;});
        now("speaks to a Russian player",()->flint().life().speaks());
        chat("Флинт, расскажи анекдот");
        check("tells a joke in chat and over his head",()->!said.isEmpty()&&!flint().says().isEmpty()&&said.getLast().contains(flint().says()),80);
        ticks(40);shot("bubble.png");
        int before=on(()->flint().life().friendship());
        now("petting makes friends",()->{flint().act(player.getServerWorld(),player,FlintControl.Action.PET);return flint().life().friendship()>before&&flint().life().mood()==FlintLife.Mood.HAPPY;});
        on(()->{flint().damage(player.getDamageSources().playerAttack(player),1);return null;});
        now("takes offence when struck",()->flint().life().mood()==FlintLife.Mood.OFFENDED);
        ticks(10);
        chat("Флинт, прости меня");
        check("forgives after an apology",()->flint().life().mood()!=FlintLife.Mood.OFFENDED&&!said.isEmpty(),80);
        ticks(10);
        on(()->{player.setStackInHand(Hand.MAIN_HAND,new ItemStack(Items.SALMON,3));return null;});
        now("accepts a fish",()->{
            flint().interactMob(player,Hand.MAIN_HAND);
            return player.getMainHandStack().getCount()==2&&flint().life().remembers("gift");});
        now("then opens the bag as before",()->{
            flint().interactMob(player,Hand.MAIN_HAND);
            boolean open=player.currentScreenHandler instanceof FlintLoadoutHandler;player.closeHandledScreen();
            return open&&player.getMainHandStack().getCount()==2;});
        on(()->{player.setStackInHand(Hand.MAIN_HAND,ItemStack.EMPTY);return null;});
        now("keeps it all in the save",()->{
            var saved=new net.minecraft.nbt.NbtCompound();flint().life().write(saved);
            var copy=new FlintLife(flint());copy.read(saved);
            return copy.friendship()==flint().life().friendship()&&copy.remembers("gift")&&copy.remembers("pet");});
        // Asked by himself, answered without his name.
        ticks(100);
        check("falls silent",()->flint().says().isEmpty(),200);
        said.clear();
        on(()->{flint().life().talkative(2);return null;});
        check("starts talking by himself",()->!flint().says().isEmpty()&&!said.isEmpty(),1300);
        reset(0);
        on(()->{flint().life().talkative(1);return null;});
        check("sits down beside an idle owner",()->flint().restPose()==1,400);
        ticks(10);shot("sitting.png");
        on(()->{move(6,0);return null;});
        check("gets up and follows",()->flint().restPose()==0&&near(5),160);
        reset(0);
        on(()->{
            var w=player.getServerWorld();
            // Low walls to hide behind, inside the area that is cleaned up afterwards.
            for(int x:new int[]{7,10,13})for(int z=-3;z<=3;z++)for(int y=0;y<3;y++)
                if(z!=(x==10?-3:3))w.setBlockState(new BlockPos(x,FLOOR+y,z),Blocks.STONE.getDefaultState());
            return null;});
        chat("Флинт, давай поиграем в прятки");
        check("goes and hides",()->flint().life().playing()&&flint().restPose()==1,400);
        now("cannot be seen from where the owner stands",()->!player.canSee(flint()));
        on(()->{var f=flint();for(var d:Direction.Type.HORIZONTAL){var p=f.getBlockPos().offset(d);
            if(FlintCover.footing(player.getServerWorld(),p)){player.teleport(player.getServerWorld(),p.getX()+.5,p.getY(),p.getZ()+.5,Set.of(),0,0);break;}}return null;});
        check("is found",()->!flint().life().playing()&&flint().life().mood()==FlintLife.Mood.HAPPY,60);
        reset(0);
        on(()->{flint().life().talkative(1);player.setHealth(20);
            player.removeStatusEffect(net.minecraft.entity.effect.StatusEffects.RESISTANCE);player.kill();return null;});
        client(()->MinecraftClient.getInstance().player.requestRespawn());
        check("the owner respawns",()->{player=server.getPlayerManager().getPlayerList().getFirst();return player.isAlive();},100);
        check("remembers the death and is glad to see the owner",()->flint()!=null&&flint().life().remembers("death")&&near(8)&&!flint().says().isEmpty(),500);
        on(()->{player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(net.minecraft.entity.effect.StatusEffects.RESISTANCE,-1,4,false,false));return null;});
        reset(0);
    }

    // --- a normal world: terrain, trees, caves and mobs nobody has prepared ---

    /** Nobody gives any orders: what does he do and say by himself through a day? */
    private void stroll(){
        on(()->{server.getTickManager().setTickRate(60);server.setDifficulty(Difficulty.PEACEFUL,true);return null;});
        int spoken=0;String last="";
        int[] hours={500,3000,6000,12200,15000,18000};
        for(int part=0;part<hours.length;part++){
            int hour=hours[part];boolean rain=part==2;
            on(()->{var w=player.getServerWorld();w.setTimeOfDay(24000L*2+hour);w.setWeather(rain?0:6000,rain?6000:0,rain,false);return null;});
            System.out.println("[flint-said] --- hour "+hour+(rain?" rain":""));
            for(int i=0;i<130;i++){
                boolean pause=i>90;
                on(()->{
                    if(pause)return null;
                    var w=player.getServerWorld();int x=player.getBlockX()+1,z=player.getBlockZ();
                    w.getChunk(x>>4,z>>4);
                    int y=w.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,x,z);
                    if(FlintCover.footing(w,new BlockPos(x,y,z)))player.teleport(w,x+.5,y,z+.5,Set.of(),-90,0);
                    else go(net.minecraft.world.biome.BiomeKeys.PLAINS,w);
                    return null;});
                ticks(pause?20:6);
                String says=on(()->flint()==null?"":flint().says());
                if(!says.isEmpty()&&!says.equals(last)){spoken++;last=says;}
            }
            if(part==3)shot("evening.png");
        }
        record("speaks by himself through the day ("+spoken+" lines)",spoken>=8);
        record("is still there",on(()->flint()!=null));
    }
    private void go(net.minecraft.registry.RegistryKey<net.minecraft.world.biome.Biome> biome,ServerWorld w){
        var found=w.locateBiome(b->b.matchesKey(biome),player.getBlockPos().add(400,0,0),6400,32,64);
        if(found==null)return;
        for(var q:BlockPos.iterateOutwards(found.getFirst(),40,0,40)){
            w.getChunk(q);
            var top=q.withY(w.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,q.getX(),q.getZ()));
            if(FlintCover.footing(w,top)){player.teleport(w,top.getX()+.5,top.getY(),top.getZ()+.5,Set.of(),-90,0);return;}
        }
    }

    private void wild(){
        on(()->{player.getServerWorld().setTimeOfDay(1000);return null;});
        shot("wild-start.png");
        // A walk of 160 blocks over whatever is there, one block every five ticks.
        var start=on(()->player.getBlockPos());
        int lost=0;double widest=0;
        for(int i=1;i<=160;i++){
            int x=start.getX()+i;
            on(()->{
                var w=player.getServerWorld();
                w.getChunk(x>>4,start.getZ()>>4);
                player.teleport(w,x+.5,w.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,x,start.getZ()),start.getZ()+.5,Set.of(),-90,0);
                return null;});
            ticks(5);
            if(on(()->player.isTouchingWater())){report.add("     reached water after "+i+" blocks");break;}
            double gap=on(()->flint()==null?999:Math.sqrt(flint().squaredDistanceTo(player)));
            widest=Math.max(widest,gap);if(gap>24)lost++;
        }
        report.add("     widest gap "+(int)widest+", steps further than 24 blocks: "+lost);
        record("keeps up on a walk over real terrain",lost<=8);
        go(net.minecraft.world.biome.BiomeKeys.FOREST);
        check("is beside the owner after the walk",()->near(12),200);
        on(()->{server.setDifficulty(Difficulty.PEACEFUL,true);return null;});
        trees();shore();caves();night();
    }

    private void trees(){
        go(net.minecraft.world.biome.BiomeKeys.FOREST);
        int felled=0,tried=0;
        var seen=new java.util.HashSet<BlockPos>();
        for(int n=0;n<5;n++){
            var tree=on(()->{
                var w=player.getServerWorld();
                for(var p:BlockPos.iterateOutwards(player.getBlockPos(),28,10,28)){
                    if(!w.getBlockState(p).isIn(net.minecraft.registry.tag.BlockTags.LOGS)||seen.contains(p))continue;
                    var logs=FlintTree.of(w,p);
                    if(logs.isEmpty()){seen.add(p.toImmutable());continue;}
                    seen.addAll(logs);
                    if(stand(w,logs.getFirst(),3))return logs;
                }
                return null;});
            if(tree==null)break;
            check("comes to a tree",()->near(8),200);
            on(()->{flint().bag().clear();arm(Items.IRON_AXE);return null;});
            tried++;
            chat("Флинт, сруби дерево");
            ticks(20);
            await(()->!flint().gather().active(),500);
            int left=on(()->(int)tree.stream().filter(p->player.getServerWorld().getBlockState(p).isIn(net.minecraft.registry.tag.BlockTags.LOGS)).count());
            int logs=on(()->{int c=0;for(int i=0;i<9;i++)if(flint().bag().getStack(i).isIn(net.minecraft.registry.tag.ItemTags.LOGS))c+=flint().bag().getStack(i).getCount();return c;});
            report.add("     tree of "+tree.size()+" logs: in the bag "+logs+", left standing "+left+" at "+tree.getFirst().toShortString()+", owner "+on(()->player.getBlockPos().toShortString())+", flint "+on(()->flint().getBlockPos().toShortString())+" "+said);
            if(logs>0)felled++;
        }
        shot("wild-forest.png");
        record("fells real trees ("+felled+" of "+tried+")",tried>0&&felled*2>tried);
    }

    private void shore(){
        go(net.minecraft.world.biome.BiomeKeys.RIVER);
        boolean ok=false;
        var used=new java.util.HashSet<BlockPos>();
        for(int n=0;n<4&&!ok;n++){
            boolean found=on(()->{
                var w=player.getServerWorld();
                for(var p:BlockPos.iterateOutwards(player.getBlockPos(),40,12,40)){
                    if(!w.getBlockState(p).isOf(Blocks.WATER)||!w.isAir(p.up())||used.stream().anyMatch(u->u.getSquaredDistance(p)<64))continue;
                    if(stand(w,p.up(),2)){used.add(p.toImmutable());return true;}
                }
                return false;});
            if(!found)break;
            await(()->near(5),200);
            on(()->{flint().bag().clear();give(Items.FISHING_ROD,1);return null;});
            chat("Флинт, порыбачь");
            ok=await(()->flint().fishing().active(),40);
        }
        record("fishes from a real shore",ok);
        shot("wild-shore.png");
        chat("Флинт, хватит");ticks(10);
    }

    private void caves(){
        int mined=0,tried=0;
        var used=new java.util.HashSet<BlockPos>();
        for(int n=0;n<8;n++){
            var ore=on(()->{
                var w=player.getServerWorld();
                int cx=player.getBlockX(),cz=player.getBlockZ();
                for(int r=0;r<=48;r++)for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++){
                    if(Math.max(Math.abs(x),Math.abs(z))!=r)continue;
                    for(int y=50;y>-50;y--){
                        var p=new BlockPos(cx+x,y,cz+z);
                        if(FlintGather.product(w.getBlockState(p))==null||used.stream().anyMatch(u->u.getSquaredDistance(p)<100))continue;
                        for(var d:Direction.Type.HORIZONTAL)if(FlintCover.footing(w,p.offset(d))&&!w.isSkyVisible(p)&&stand(w,p,2)){
                            used.add(p);return p;}
                    }
                }
                return null;});
            if(ore==null)break;
            tried++;
            if(!await(()->near(6),300)){report.add("     did not reach the owner in the cave at "+ore);continue;}
            on(()->{flint().bag().clear();give(Items.IRON_PICKAXE,1);return null;});
            chat("Флинт, найди руду");
            ticks(20);
            await(()->!flint().gather().active(),400);
            int got=on(this::bagged)-1;
            report.add("     cave at "+ore.toShortString()+": "+(got>0?"mined "+on(()->flint().bag().getStack(1)):"only looked")+" "+said);
            if(got>0)mined++;
            if(n==0)shot("wild-cave.png");
        }
        record("mines ore in real caves ("+mined+" of "+tried+")",tried>0&&mined*2>=tried);
    }

    private void night(){
        go(net.minecraft.world.biome.BiomeKeys.PLAINS);
        on(()->{
            server.setDifficulty(Difficulty.NORMAL,true);
            player.getServerWorld().setTimeOfDay(15000);
            flint().bag().clear();flint().setHealth(flint().getMaxHealth());give(Items.BREAD,16);arm(Items.IRON_SWORD);
            var gear=flint().loadout();
            gear.setStack(0,new ItemStack(Items.IRON_HELMET));gear.setStack(1,new ItemStack(Items.IRON_CHESTPLATE));
            gear.setStack(2,new ItemStack(Items.IRON_LEGGINGS));gear.setStack(3,new ItemStack(Items.IRON_BOOTS));gear.setStack(5,new ItemStack(Items.SHIELD));
            return null;});
        var id=on(()->flint().getUuid());
        float lowest=99;
        for(int i=0;i<60;i++){ticks(20);lowest=Math.min(lowest,on(()->flint()==null?0f:flint().getHealth()));}
        float low=lowest;
        report.add("     lowest health "+low+", sword wear "+on(()->flint()==null?-1:weapon().getDamage()));
        record("lives through a minute of night on the surface",low>0&&on(()->flint()!=null&&flint().getUuid().equals(id)));
    }

    private void go(net.minecraft.registry.RegistryKey<net.minecraft.world.biome.Biome> biome){
        on(()->{
            var w=player.getServerWorld();
            var found=w.locateBiome(b->b.matchesKey(biome),player.getBlockPos(),6400,32,64);
            if(found==null)return null;
            var p=found.getFirst();
            w.getChunk(p);
            for(var q:BlockPos.iterateOutwards(p,40,0,40)){
                w.getChunk(q);
                var top=q.withY(w.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,q.getX(),q.getZ()));
                if(!FlintCover.footing(w,top))continue; // Not into the water.
                player.teleport(w,top.getX()+.5,top.getY(),top.getZ()+.5,Set.of(),0,0);
                break;
            }
            return null;});
        ticks(100); // Let the surroundings generate.
        await(()->near(12),300);
    }
    /** Puts the owner on firm ground close to the block and turns them to it. */
    private boolean stand(ServerWorld w,BlockPos near,int range){
        for(var p:BlockPos.iterateOutwards(near,range,2,range)){
            if(p.getSquaredDistance(near)<2||!FlintCover.footing(w,p))continue;
            var eye=new Vec3d(p.getX()+.5,p.getY()+1.62,p.getZ()+.5);
            var look=Vec3d.ofCenter(near).subtract(eye);
            float yaw=(float)Math.toDegrees(Math.atan2(-look.x,look.z)),pitch=(float)-Math.toDegrees(Math.atan2(look.y,Math.hypot(look.x,look.z)));
            player.teleport(w,p.getX()+.5,p.getY(),p.getZ()+.5,Set.of(),yaw,pitch);
            return true;
        }
        return false;
    }

    // --- helpers; everything that touches the world runs on the server thread ---

    private FlintEntity flint(){
        for(var w:server.getWorlds())
            for(var f:w.getEntitiesByType(FlintMod.FLINT,f->f.isAlive()&&player.getUuid().equals(f.getOwnerUuid())))return f;
        return null;
    }
    private boolean near(double blocks){var f=flint();return f!=null&&f.getWorld()==player.getWorld()&&f.squaredDistanceTo(player)<=blocks*blocks;}
    private int count(Item item){int n=0;for(int i=0;i<9;i++){var s=flint().bag().getStack(i);if(s.isOf(item))n+=s.getCount();}return n;}
    private void give(Item item,int n){for(int i=0;i<9;i++)if(flint().bag().getStack(i).isEmpty()){flint().bag().setStack(i,new ItemStack(item,n));return;}}
    private void arm(Item item){new FlintLoadoutProbe(flint()).weapon(new ItemStack(item));}
    private ItemStack weapon(){return new FlintLoadoutProbe(flint()).weapon();}
    private void move(double x,double z){
        player.teleport(server.getOverworld(),x+.5,FLOOR,z+.5,Set.of(),-90,0);
    }
    private MobEntity foe(EntityType<? extends MobEntity> type,double x,net.minecraft.entity.LivingEntity target){
        var w=player.getServerWorld();
        MobEntity mob=type.create(w);
        mob.refreshPositionAndAngles(x+.5,FLOOR,.5,90,0);
        if(type==EntityType.SKELETON)mob.equipStack(net.minecraft.entity.EquipmentSlot.MAINHAND,new ItemStack(Items.BOW));
        w.spawnEntity(mob);
        if(target!=null)mob.setTarget(target);
        return mob;
    }
    private static BlockPos orePos(int height){return new BlockPos(3,FLOOR+height,0);}
    private net.minecraft.block.BlockState at(int height){return player.getServerWorld().getBlockState(orePos(height));}
    private void ore(net.minecraft.block.Block block,int... heights){for(int h:heights)player.getServerWorld().setBlockState(orePos(h),block.getDefaultState());}
    /** The same two steps as in play: pick the action on the wheel, then right-click the block. */
    private ActionResult order(int height){
        var w=player.getServerWorld();
        flint().gather().armResource(w,player);
        return FlintGather.markResource(player,w,Hand.MAIN_HAND,
            new BlockHitResult(Vec3d.ofCenter(orePos(height)),Direction.WEST,orePos(height),false));
    }
    /** Clean area, healthy following companion with an empty bag next to the owner. */
    private void reset(double x){
        on(()->{
            move(x,0);
            var w=server.getOverworld();
            for(var p:BlockPos.iterate(-3,FLOOR,-4,16,FLOOR+5,4))if(!w.isAir(p))w.setBlockState(p,Blocks.AIR.getDefaultState());
            for(var e:w.getEntitiesByClass(net.minecraft.entity.Entity.class,new net.minecraft.util.math.Box(-60,FLOOR-3,-60,80,FLOOR+20,60),
                e->!(e instanceof FlintEntity)&&e!=player))e.discard();
            var f=flint();
            f.setSitting(false);
            return null;
        });
        await(()->near(8),400);
        on(()->{
            var f=flint();
            if(f.gather().active())f.gather().stop(server.getOverworld(),player,null);
            f.life().talkative(0);f.life().endGame();f.life().getUp(); // Nothing of his own accord while an exact scenario runs.
            f.bag().clear();f.setHealth(f.getMaxHealth());f.extinguish();
            new FlintLoadoutProbe(f).weapon(ItemStack.EMPTY);f.loadout().setStack(5,ItemStack.EMPTY);
            f.prepareCatchUp();
            f.refreshPositionAndAngles(1.5,FLOOR,1.5,-90,0);
            return null;
        });
        ticks(5);
    }
    private void now(String name,Callable<Boolean> test){record(name,on(test));}
    private void check(String name,BooleanSupplier test,int limit){record(name,await(test,limit));}
    private void hold(String name,BooleanSupplier test,int duration){
        boolean ok=true;
        for(int i=0;i<duration&&ok;i+=5){ok=on(test::getAsBoolean);ticks(5);}
        record(name,ok);
    }
    private void record(String name,boolean ok){
        if(!ok)failed=true;
        String detail=ok?"":" | "+on(()->{var f=flint();return f==null?"no companion":"at "+f.getPos()+" health "+f.getHealth()+" gather "+f.gather().active()+" bag "+f.bag().getStack(0)+f.bag().getStack(1)+" player "+player.getPos();});
        report.add((ok?"PASS ":"FAIL ")+name+detail);
        System.out.println("[flint-test] "+report.getLast());
    }
    private boolean await(BooleanSupplier test,int limit){
        for(int i=0;i<limit;i+=5){if(on(test::getAsBoolean))return true;ticks(5);}
        return on(test::getAsBoolean);
    }
    private void ticks(int n){
        int end=server.getTicks()+n;
        while(server.getTicks()<end&&server.isRunning())sleep(10);
    }
    private <T> T on(Callable<T> work){
        return server.submit(()->{try{return work.call();}catch(Exception e){throw new RuntimeException(e);}}).join();
    }
    private static void sleep(long ms){try{Thread.sleep(ms);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
}
