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
            try{run();say("PASS");}
            catch(Throwable e){say("FAIL "+e);e.printStackTrace();try{shot("fail");}catch(Throwable ignored){}}
            MC.scheduleStop();
        },"flint-smoke");
        thread.setDaemon(true);
        thread.start();
    }
    static void say(String s){
        System.out.println("FLINT_SMOKE "+s);
        try{java.nio.file.Files.writeString(MC.runDirectory.toPath().resolve("smoke-result.txt"),s+"\n",
            java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);}
        catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
    }
    private static <T> T client(Supplier<T> s){return MC.submit(s).join();}
    private static <T> T server(Supplier<T> s){return MC.getServer().submit(s).join();}
    private static void check(String what,boolean ok){if(!ok)throw new IllegalStateException(what);say("ok "+what);}
    private static void await(String what,int seconds,BooleanSupplier onClient){
        long end=System.nanoTime()+seconds*1_000_000_000L;
        while(!client(onClient::getAsBoolean)){
            if(System.nanoTime()>end)throw new IllegalStateException("timed out: "+what);
            sleep(50);
        }
        say("ok "+what);
    }
    private static void sleep(long ms){try{Thread.sleep(ms);}catch(InterruptedException e){throw new RuntimeException(e);}}
    private static void shot(String name){
        sleep(400);
        client(()->{
            try(var image=net.minecraft.client.util.ScreenshotRecorder.takeScreenshot(MC.getFramebuffer())){
                image.writeTo(new java.io.File(MC.runDirectory,"smoke-"+name+".png"));
            }catch(java.io.IOException e){throw new RuntimeException(e);}
            return null;
        });
    }
    private static ServerWorld world(){return MC.getServer().getOverworld();}
    private static FlintEntity actor(){
        for(var e:MC.world.getEntities())if(e instanceof FlintEntity f&&f.isAlive()&&f.isOwner(MC.player))return f;
        return null;
    }
    private static FlintEntity serverActor(){return (FlintEntity)world().getEntity(client(FlintSmoke::actor).getUuid());}
    private static void order(FlintControl.Action action){sleep(400);client(()->{FlintActionScreen.send(actor(),action);return null;});}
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
    private static void put(BlockPos pos,net.minecraft.block.Block block){server(()->world().setBlockState(pos,block.getDefaultState()));}
    private static int carried(Item item){return server(()->serverActor().bag().count(item));}
    private static void give(int slot,Item item,int count){server(()->{serverActor().bag().setStack(slot,new ItemStack(item,count));return null;});}
    private static void press(int key){client(()->MC.currentScreen.keyPressed(key,0,0));}

    private static void run(){
        await("title screen",240,()->MC.getOverlay()==null&&MC.currentScreen!=null);
        sleep(1000);
        client(()->{MC.options.pauseOnLostFocus=false;createWorld();return null;});
        await("world joined",120,()->MC.player!=null&&MC.world!=null&&MC.currentScreen==null);
        await("Flint arrives on his own",60,()->actor()!=null);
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
        put(coal,Blocks.IRON_ORE);
        order(FlintControl.Action.PICK_RESOURCE);
        click(coal);
        sleep(1500);
        check("untrained Flint refuses iron",server(()->world().getBlockState(coal).isOf(Blocks.IRON_ORE)&&!serverActor().gather().active()));
        put(coal,Blocks.COAL_ORE);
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
    private static void createWorld(){
        var options=MC.options;
        options.getViewDistance().setValue(4);
        var name="smoke-"+System.currentTimeMillis();
        //#if MC>=1.19.3
        var info=new LevelInfo(name,GameMode.SURVIVAL,false,Difficulty.PEACEFUL,false,new GameRules(),net.minecraft.resource.DataConfiguration.SAFE_MODE);
        java.util.function.Function<net.minecraft.registry.DynamicRegistryManager,net.minecraft.world.dimension.DimensionOptionsRegistryHolder> flat=
            r->r.get(RegistryKeys.WORLD_PRESET).entryOf(WorldPresets.FLAT).value().createDimensionsRegistryHolder();
        //#endif
        //#if MC>=1.20.3
        MC.createIntegratedServerLoader().createAndStart(name,info,new GeneratorOptions(1,false,false),flat,MC.currentScreen);
        //#elseif MC>=1.19.3
        MC.createIntegratedServerLoader().createAndStart(name,info,new GeneratorOptions(1,false,false),flat);
        //#else
        var info=new LevelInfo(name,GameMode.SURVIVAL,false,Difficulty.PEACEFUL,false,new GameRules(),net.minecraft.resource.DataPackSettings.SAFE_MODE);
        var registries=net.minecraft.util.registry.DynamicRegistryManager.createAndLoad().toImmutable();
        MC.createIntegratedServerLoader().createAndStart(name,info,registries,
            registries.get(net.minecraft.util.registry.Registry.WORLD_PRESET_KEY).entryOf(WorldPresets.FLAT).value().createGeneratorOptions(1,false,false));
        //#endif
    }
}
