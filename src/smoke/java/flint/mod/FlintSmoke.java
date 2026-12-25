package flint.mod;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;
//#if MC>=1.19.3
import net.minecraft.registry.RegistryKeys;
//#endif

/**
 * End-to-end check of a real client and its integrated server; compiled only with -Psmoke and never released.
 * Creates a flat Survival world, plays through Flint's main features, prints FLINT_SMOKE lines and exits.
 */
final class FlintSmoke {
    private static final MinecraftClient MC=MinecraftClient.getInstance();
    private static BlockPos base;
    private FlintSmoke(){}

    static void start(){
        var thread=new Thread(()->{
            try{
                switch(String.valueOf(System.getenv("FLINT_SCENARIO"))){
                    case "stress" -> FlintStress.run();
                    case "duty" -> FlintDays.duty();
                    case "trust" -> FlintDays.trust();
                    case "wild" -> FlintDays.wild();
                    case "life" -> FlintDays.life();
                    case "together" -> {enter();companionship();}
                    default -> run();
                }
                say("PASS");}
            catch(Throwable e){say("FAIL "+e);e.printStackTrace();try{shot("fail");}catch(Throwable ignored){}}
            MC.scheduleStop();
        },"flint-smoke");
        thread.setDaemon(true);
        thread.start();
    }
    static void say(String s){
        if(s.startsWith("says "))FlintDays.lastLine=s.length()>200?s.substring(0,200):s;
        System.out.println("FLINT_SMOKE "+s);
        try{java.nio.file.Files.writeString(MC.runDirectory.toPath().resolve("smoke-result.txt"),s+"\n",
            java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);}
        catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
    }
    static <T> T client(Supplier<T> s){return MC.submit(s).join();}
    static <T> T server(Supplier<T> s){return MC.getServer().submit(s).join();}
    static void check(String what,boolean ok){if(!ok)throw new IllegalStateException(what);say("ok "+what);}
    static void await(String what,int seconds,BooleanSupplier onClient){
        long end=System.nanoTime()+seconds*1_000_000_000L;
        while(!client(onClient::getAsBoolean)){
            if(System.nanoTime()>end)throw new IllegalStateException("timed out: "+what);
            sleep(50);
        }
        say("ok "+what);
    }
    static void sleep(long ms){try{Thread.sleep(ms);}catch(InterruptedException e){throw new RuntimeException(e);}}
    static void shot(String name){sleep(400);snap(name);}
    private static void snap(String name){
        client(()->{
            try(var image=net.minecraft.client.util.ScreenshotRecorder.takeScreenshot(MC.getFramebuffer())){
                image.writeTo(new java.io.File(MC.runDirectory,"smoke-"+name+".png"));
            }catch(java.io.IOException e){throw new RuntimeException(e);}
            return null;
        });
    }
    static ServerWorld world(){return MC.getServer().getOverworld();}
    static FlintEntity actor(){
        for(var e:MC.world.getEntities())if(e instanceof FlintEntity f&&f.isAlive()&&f.isOwner(MC.player))return f;
        return null;
    }
    /** Server thread only; must not ask the client thread, which may be waiting for this very answer. */
    static FlintEntity serverActor(){
        var p=MC.getServer().getPlayerManager().getPlayerList().get(0);
        return world().getEntitiesByClass(FlintEntity.class,p.getBoundingBox().expand(48),f->f.isAlive()&&f.isOwner(p)).get(0);
    }
    static void order(FlintControl.Action action){sleep(400);client(()->{FlintActionScreen.send(actor(),action);return null;});}
    /** Turns the player to a point and presses the real "use" key, so every loader sees an ordinary click. */
    private static void use(Supplier<Vec3d> at,BooleanSupplier aimed){
        await("aimed at the target",15,()->{
            var d=at.get().subtract(MC.player.getEyePos());
            MC.player.setYaw((float)Math.toDegrees(Math.atan2(-d.x,d.z)));
            MC.player.setPitch((float)-Math.toDegrees(Math.atan2(d.y,Math.hypot(d.x,d.z))));
            if(!aimed.getAsBoolean())return false;
            net.minecraft.client.option.KeyBinding.onKeyPressed(InputUtil.fromTranslationKey(MC.options.useKey.getBoundKeyTranslationKey()));
            return true;
        });
    }
    private static void click(BlockPos pos){
        sleep(300);
        use(()->Vec3d.ofCenter(pos),()->MC.crosshairTarget instanceof BlockHitResult hit&&hit.getBlockPos().equals(pos));
    }
    private static void clickFlint(){
        use(()->actor().getPos().add(0,1.2,0),()->MC.crosshairTarget instanceof EntityHitResult hit&&hit.getEntity()==actor());
    }
    static void put(BlockPos pos,net.minecraft.block.Block block){server(()->world().setBlockState(pos,block.getDefaultState()));}
    static int carried(Item item){return server(()->serverActor().bag().count(item));}
    static void give(int slot,Item item,int count){server(()->{serverActor().bag().setStack(slot,new ItemStack(item,count));return null;});}
    private static void press(int key){client(()->MC.currentScreen.keyPressed(key,0,0));}

    static void enter(){
        await("title screen",240,()->MC.getOverlay()==null&&MC.currentScreen!=null);
        sleep(1000);
        client(()->{MC.options.pauseOnLostFocus=false;createWorld();return null;});
        await("world joined",120,()->MC.player!=null&&MC.world!=null&&MC.currentScreen==null);
        await("Flint arrives on his own",60,()->actor()!=null);
    }
    private static void run(){
        enter();
        await("close enough to command",20,()->FlintActionScreen.valid(actor(),MC));
        var uuid=client(()->actor().getUuid());
        base=client(()->MC.player.getBlockPos());
        client(()->{MC.player.setPitch(15);var d=actor().getPos().subtract(MC.player.getPos());
            MC.player.setYaw((float)Math.toDegrees(Math.atan2(-d.x,d.z)));return null;});
        shot("arrival");

        // The same gesture a player makes: sneak and use the entity.
        client(()->{MC.options.sneakKey.setPressed(true);return null;});
        sleep(500);
        clickFlint();
        await("action wheel opens",5,()->MC.currentScreen instanceof FlintActionScreen);
        client(()->{MC.options.sneakKey.setPressed(false);return null;});
        shot("wheel");
        client(()->{MC.setScreen(null);return null;});

        order(FlintControl.Action.MINER);
        await("miner training turns on",5,()->actor().minerActive());
        give(0,Items.STONE_PICKAXE,1);
        var coal=server(()->oreSpot());
        put(coal,Blocks.COAL_ORE);
        sleep(400); // Orders closer together than a hand can give them are ignored.
        // Walk the wheel with the keyboard: Work, then Collect.
        client(()->{MC.setScreen(new FlintActionScreen(actor()));return null;});
        press(InputUtil.GLFW_KEY_RIGHT);press(InputUtil.GLFW_KEY_RIGHT);press(InputUtil.GLFW_KEY_ENTER);
        press(InputUtil.GLFW_KEY_RIGHT);press(InputUtil.GLFW_KEY_RIGHT);press(InputUtil.GLFW_KEY_ENTER);
        click(coal);
        await("coal mined and miner experience gained",25,()->actor().minerXp()==3);
        check("coal in the backpack",carried(Items.COAL)==1);
        var iron=server(()->oreSpot());
        put(iron,Blocks.DEEPSLATE_IRON_ORE);
        order(FlintControl.Action.PICK_RESOURCE);
        click(iron);
        await("iron mined",35,()->actor().minerXp()==6);
        check("raw iron in the backpack",carried(Items.RAW_IRON)==1);

        client(()->{MC.setScreen(new FlintWheelScreen(actor(),null));return null;});
        press(InputUtil.GLFW_KEY_LEFT);
        shot("skills");
        client(()->{MC.setScreen(null);return null;});

        give(3,Items.OAK_PLANKS,2);
        order(FlintControl.Action.CRAFT_STICKS);
        sleep(700);
        check("sticks crafted",carried(Items.STICK)==4&&carried(Items.OAK_PLANKS)==0);
        order(FlintControl.Action.CRAFT_TORCH);
        sleep(700);
        check("torches crafted",carried(Items.TORCH)==4&&carried(Items.STICK)==3);

        clickFlint();
        await("backpack opens",5,()->MC.player.currentScreenHandler!=MC.player.playerScreenHandler&&MC.currentScreen!=null);
        sleep(500);
        check("backpack contents reach the client",client(()->MC.player.currentScreenHandler.getSlot(9).getStack().isOf(Items.STONE_PICKAXE)));
        shot("backpack");
        client(()->{MC.player.closeHandledScreen();return null;});

        var chest=server(()->oreSpot());
        put(chest,Blocks.CHEST);
        client(()->{MC.player.getInventory().selectedSlot=0;return null;});
        order(FlintControl.Action.DEPOSIT);
        server(()->{ // He may be standing right in front of the chest.
            var me=MC.getServer().getPlayerManager().getPlayerList().get(0).getPos();var away=me.subtract(Vec3d.ofBottomCenter(chest)).normalize().multiply(1.5);
            serverActor().refreshPositionAndAngles(me.x+away.x,me.y,me.z+away.z,0,0);return null;});
        click(chest);
        await("chest lid follows Flint's hands",25,()->MC.world.getBlockEntity(chest) instanceof ChestBlockEntity c&&c.getAnimationProgress(1f)>.3f);
        await("deposit reaches the chest",25,()->server(()->{
            var c=(ChestBlockEntity)world().getBlockEntity(chest);
            for(int i=0;i<27;i++)if(!c.getStack(i).isEmpty())return true;
            return false;
        }));
        sleep(1500);

        give(8,Items.EMERALD,5);
        check("saved data survives a reload",server(()->{
            var saved=new NbtCompound();
            serverActor().writeNbt(saved);
            var copy=FlintMod.flint().create(world());
            copy.readNbt(saved);
            return copy.bag().count(Items.EMERALD)==5&&copy.minerXp()==6&&copy.minerActive()&&copy.isTamed();
        }));

        server(()->{serverActor().kill();return null;});
        await("death noticed",10,()->actor()==null);
        await("Flint returns after death",40,()->actor()!=null&&actor().getUuid().equals(uuid));
        await("experience kept after death",5,()->actor().minerXp()==6);
        shot("return");
    }
    private static void look(float yaw,float pitch){client(()->{MC.player.setYaw(yaw);MC.player.setPitch(pitch);return null;});sleep(110);}
    private static void nod(){sleep(300);for(int i=0;i<3;i++){look(0,8);look(0,18);look(0,28);look(0,18);}}
    private static void shake(){sleep(300);for(int i=0;i<3;i++){look(-14,10);look(0,10);look(14,10);look(0,10);}}
    private static void face(String name,FlintMind.Eye eye){
        server(()->{var f=serverActor();f.heart().silence();f.feel(eye,60);return null;});
        sleep(700); // He turns to the owner first.
        await(name+" reaches the client",5,()->actor().eyes()==eye.id);
        client(()->{var d=actor().getPos().add(0,.2,0).subtract(MC.player.getPos());
            MC.player.setYaw((float)Math.toDegrees(Math.atan2(-d.x,d.z)));MC.player.setPitch(8);return null;});
        check(name+" is shown to the owner's face",server(()->{
            var f=serverActor();var p=MC.getServer().getPlayerManager().getPlayerList().get(0);var d=p.getPos().subtract(f.getPos());
            return f.canSee(p)&&Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees((float)Math.toDegrees(Math.atan2(-d.x,d.z))-f.bodyYaw))<30;
        }));
        shot("face-"+name);
        for(int i=1;i<=6&&"film".equals(System.getenv("FLINT_FILM"));i++){sleep(60);snap("film-"+name+"-"+i);}
        check(name+" keeps looking at the owner",client(()->{
            var f=actor();var d=MC.player.getPos().subtract(f.getPos());
            return Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees((float)Math.toDegrees(Math.atan2(-d.x,d.z))-f.headYaw))<30;
        }));
    }
    /** The "together" scenario: building together, gestures, questions, stories, catching up and surviving an internal error. */
    private static void companionship(){
        var cell=client(()->MC.player.getBlockPos());
        server(()->{
            for(var p:BlockPos.iterate(cell.add(-6,0,-6),cell.add(16,3,8)))world().setBlockState(p,Blocks.AIR.getDefaultState());
            var p=MC.getServer().getPlayerManager().getPlayerList().get(0);
            p.networkHandler.requestTeleport(cell.getX()+.5,cell.getY(),cell.getZ()+.5,0,0);
            p.getInventory().setStack(1,new ItemStack(Items.COBBLESTONE,40));
            var f=serverActor();f.life().talkative(0);f.refreshPositionAndAngles(cell.getX()-1.5,cell.getY(),cell.getZ()-1.5,0,0);f.setSitting(true);
            return null;
        });
        client(()->{MC.player.getInventory().selectedSlot=1;return null;});
        sleep(900);
        for(int i=-1;i<3;i++){
            var ground=cell.add(i,-1,2);
            var above=ground.up();
            sleep(300);
            use(()->Vec3d.ofCenter(ground).add(.3,.5,0),()->MC.crosshairTarget instanceof BlockHitResult hit&&hit.getBlockPos().equals(ground));
            await("block "+(i+2)+" of the pattern",5,()->MC.world.getBlockState(above).isOf(Blocks.COBBLESTONE));
        }
        server(()->{serverActor().setSitting(false);return null;});
        await("Flint recognizes the rhythm",10,()->server(()->serverActor().rhythm().asking()));
        shot("rhythm");
        nod();
        await("a nod starts him",5,()->server(()->serverActor().rhythm().active()));
        await("eight more blocks in the same row",45,()->java.util.stream.IntStream.range(3,11).allMatch(i->MC.world.getBlockState(cell.add(i,0,2)).isOf(Blocks.COBBLESTONE)));
        shot("rhythm-done");
        check("he used the owner's own blocks",server(()->MC.getServer().getPlayerManager().getPlayerList().get(0).getInventory().count(Items.COBBLESTONE)==28));
        await("he offers to go on",15,()->server(()->serverActor().rhythm().asking()));
        shake();
        await("a shake declines",5,()->!server(()->serverActor().rhythm().asking()));
        sleep(700);
        check("nothing else was placed",client(()->MC.world.getBlockState(cell.add(11,0,2)).isAir()));

        server(()->{var p=MC.getServer().getPlayerManager().getPlayerList().get(0);
            var f=serverActor();f.getNavigation().stop();f.refreshPositionAndAngles(p.getX()+.6,p.getY(),p.getZ()-2.2,0,0);return f.heart().question(p,world().getTime());});
        nod();
        await("the answer is remembered",5,()->server(()->serverActor().heart().known()==1));
        check("the answer survives a reload",server(()->{
            var saved=new NbtCompound();serverActor().writeNbt(saved);
            var copy=FlintMod.flint().create(world());copy.readNbt(saved);
            return copy.heart().known()==1;
        }));
        order(FlintControl.Action.STORY);
        await("a story starts",5,()->server(()->serverActor().heart().telling()));
        for(var eye:FlintMind.Eye.values())if(eye.strong())face(eye.name().toLowerCase(java.util.Locale.ROOT),eye);

        FlintStress.sabotage=true;
        await("an internal error is caught",5,()->!FlintStress.sabotage);
        sleep(11000);
        check("Flint goes on after it",client(()->actor()!=null));
        server(()->{var f=serverActor();f.setSitting(false);
            f.refreshPositionAndAngles(cell.getX()+.5,cell.getY(),cell.getZ()-21.5,0,0);return null;});
        await("he catches up from far away",20,()->actor()!=null&&actor().squaredDistanceTo(MC.player)<40);

        server(()->{
            var p=MC.getServer().getPlayerManager().getPlayerList().get(0);
            p.networkHandler.requestTeleport(cell.getX()+.5,cell.getY(),cell.getZ()-7.5,180,0);
            serverActor().refreshPositionAndAngles(cell.getX()+1.5,cell.getY(),cell.getZ()-3.5,0,0);return null;});
        sleep(700);
        client(()->{MC.player.setYaw(180);MC.player.setPitch(0);MC.options.forwardKey.setPressed(true);MC.options.sprintKey.setPressed(true);return null;});
        await("he runs with a running owner",8,()->actor().isSprinting());
        sleep(900);
        client(()->{MC.options.forwardKey.setPressed(false);MC.options.sprintKey.setPressed(false);MC.player.setYaw(0);return null;});
        shot("run");
        await("he comes back within reach",15,()->FlintActionScreen.valid(actor(),MC)&&actor().squaredDistanceTo(MC.player)<9);
        client(()->{MC.setScreen(new FlintActionScreen(actor()));return null;});
        shot("mark");
        check("the wheel stays open",client(()->MC.currentScreen instanceof FlintActionScreen));
    }
    private static final java.util.Set<BlockPos> USED=new java.util.HashSet<>();
    /** An empty level cell next to both of them, never the same twice: one place gives experience only once. */
    private static BlockPos oreSpot(){
        var w=world();var f=serverActor();
        var player=MC.getServer().getPlayerManager().getPlayerList().get(0);
        for(var p:BlockPos.iterateOutwards(player.getBlockPos(),3,0,3)){
            if(USED.contains(p)||p.getSquaredDistance(player.getPos())<2.5||p.getSquaredDistance(f.getPos())<2.5||!w.isAir(p)||!w.isAir(p.up())
                ||p.getY()!=f.getBlockY()||!w.getBlockState(p.down()).isOf(Blocks.GRASS_BLOCK)||!Compat.reaches(player,p))continue;
            USED.add(p.toImmutable());
            return p.toImmutable();
        }
        throw new IllegalStateException("no free cell");
    }
    static void createWorld(){
        var options=MC.options;
        options.getViewDistance().setValue(4);
        boolean wild="wild".equals(System.getenv("FLINT_SCENARIO"));
        long seed=wild&&System.getenv("FLINT_SEED")!=null?Long.parseLong(System.getenv("FLINT_SEED")):1;
        var name="smoke-"+System.currentTimeMillis();
        //#if MC>=1.19.3
        var info=new LevelInfo(name,GameMode.SURVIVAL,false,Difficulty.PEACEFUL,false,new GameRules(),net.minecraft.resource.DataConfiguration.SAFE_MODE);
        java.util.function.Function<net.minecraft.registry.DynamicRegistryManager,net.minecraft.world.dimension.DimensionOptionsRegistryHolder> flat=
            r->r.get(RegistryKeys.WORLD_PRESET).entryOf(wild?WorldPresets.DEFAULT:WorldPresets.FLAT).value().createDimensionsRegistryHolder();
        //#endif
        //#if MC>=1.20.3
        MC.createIntegratedServerLoader().createAndStart(name,info,new GeneratorOptions(seed,wild,false),flat,MC.currentScreen);
        //#elseif MC>=1.19.3
        MC.createIntegratedServerLoader().createAndStart(name,info,new GeneratorOptions(seed,wild,false),flat);
        //#else
        var info=new LevelInfo(name,GameMode.SURVIVAL,false,Difficulty.PEACEFUL,false,new GameRules(),net.minecraft.resource.DataPackSettings.SAFE_MODE);
        var registries=net.minecraft.util.registry.DynamicRegistryManager.createAndLoad().toImmutable();
        MC.createIntegratedServerLoader().createAndStart(name,info,registries,
            registries.get(net.minecraft.util.registry.Registry.WORLD_PRESET_KEY).entryOf(wild?WorldPresets.DEFAULT:WorldPresets.FLAT).value().createGeneratorOptions(seed,wild,false));
        //#endif
    }
}
