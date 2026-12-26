package flint.mod;

import static flint.mod.FlintSmoke.*;

import java.util.function.BooleanSupplier;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;

/** The "duty", "trust" and "life" scenarios: veins, trees and fishing; fights and other worlds; chat, friendship and games. */
final class FlintDays {
    private static final int FLOOR=-60;
    private FlintDays(){}

    private static void begin(){
        client(()->{MinecraftClient.getInstance().options.language="ru_ru";return null;}); // Only his own lines depend on it here.
        enter();
        server(()->{
            var s=MinecraftClient.getInstance().getServer();
            for(var w:s.getWorlds()){
                w.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false,s);w.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false,s);
                w.getGameRules().get(GameRules.DO_WEATHER_CYCLE).set(false,s);w.getGameRules().get(GameRules.DO_IMMEDIATE_RESPAWN).set(true,s);
            }
            s.setDifficulty(Difficulty.NORMAL,true);
            tough();
            return null;
        });
    }
    /** Not invulnerable: mobs ignore a player they cannot hurt. */
    private static void tough(){player().addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE,1000000,4,false,false));}

    static void duty(){
        begin();
        check("base damage is the player's own",Compat.damage(new ItemStack(Items.IRON_SWORD))==6&&Compat.damage(new ItemStack(Items.DIAMOND_AXE))==9);
        check("knows good food",Compat.nutrition(new ItemStack(Items.ROTTEN_FLESH))==0&&Compat.nutrition(new ItemStack(Items.MUSHROOM_STEW))==0
            &&Compat.nutrition(new ItemStack(Items.GOLDEN_APPLE))==0&&Compat.nutrition(new ItemStack(Items.BREAD))==5);
        // Mining
        fresh();
        server(()->{bag(Items.STONE_PICKAXE,1);for(int y=0;y<3;y++)for(int z=0;z<2;z++)set(3,y,z,Blocks.IRON_ORE);mine(0);return null;});
        soon("a beginner takes four blocks of a vein",30,()->!flint().gather().active()&&count(Items.RAW_IRON)==4);
        now("the pickaxe wears as in the owner's hands",()->flint().bag().getStack(0).getDamage()==4);
        fresh();
        server(()->{bag(Items.STONE_PICKAXE,1);set(3,0,0,Blocks.DIAMOND_ORE);mine(0);return null;});
        hold("refuses diamond with a stone pickaxe",30,()->!flint().gather().active()&&at(3,0,0).isOf(Blocks.DIAMOND_ORE));
        server(()->{bag(Items.IRON_PICKAXE,1);mine(0);return null;});
        soon("takes it with an iron one",25,()->count(Items.DIAMOND)==1);
        fresh();
        server(()->{bag(Items.STONE_PICKAXE,1);set(3,0,0,Blocks.IRON_ORE);set(3,1,0,Blocks.IRON_ORE);set(3,2,0,Blocks.LAVA);mine(0);return null;});
        soon("stops a vein next to lava",25,()->!flint().gather().active()&&count(Items.RAW_IRON)==1&&at(3,1,0).isOf(Blocks.IRON_ORE));
        // Trees
        fresh();
        server(()->{tree(true);arm(Items.IRON_AXE);bag(Items.OAK_SAPLING,1);return null;});
        tell("Флинт, сруби дерево");
        soon("fells a whole tree and plants a new one",35,()->!flint().gather().active()&&count(Items.OAK_LOG)==4&&at(5,0,0).isOf(Blocks.OAK_SAPLING));
        now("the axe wears",()->flint().loadout().getStack(4).getDamage()==4);
        fresh();
        server(()->{tree(false);arm(Items.IRON_AXE);return null;});
        tell("Флинт, сруби дерево");
        hold("leaves log buildings alone",50,()->!flint().gather().active()&&count(Items.OAK_LOG)==0);
        // Fishing
        fresh();
        server(()->{bag(Items.FISHING_ROD,1);for(var p:BlockPos.iterate(4,FLOOR-1,-1,7,FLOOR-1,2))world().setBlockState(p,Blocks.WATER.getDefaultState());return null;});
        tell("Флинт, порыбачь");
        soon("casts a line",5,()->flint().fishing().active()&&flint().getMainHandStack().isOf(Items.FISHING_ROD));
        shot("fishing");
        soon("catches something",35,()->bagged()>=2&&flint().bag().getStack(0).getDamage()==1);
        tell("Флинт, хватит");
        soon("packs the rod away",5,()->!flint().fishing().active()&&flint().getMainHandStack().isEmpty());
    }

    /** The "trust" scenario: protecting, healing and never getting lost. */
    static void trust(){
        begin();
        // Fights
        for(var type:java.util.List.of(EntityType.HUSK,EntityType.SPIDER)){
            fresh();
            var mob=server(()->{arm(Items.IRON_SWORD);return foe(type,5,player());});
            soon("defeats "+type.getUntranslatedName(),30,()->!mob.isAlive()&&flint().isAlive());
            now("the sword wears",()->flint().loadout().getStack(4).getDamage()>0);
        }
        fresh();
        now("the shield takes a hit from the front",()->{
            var f=flint();f.loadout().setStack(5,new ItemStack(Items.SHIELD));f.setHeadYaw(-90);
            var husk=foe(EntityType.HUSK,3,f);husk.setAiDisabled(true);
            return !f.damage(Compat.attackBy(husk),4)&&f.getHealth()==f.getMaxHealth()&&f.loadout().getStack(5).getDamage()>0;});
        fresh();
        var creeper=server(()->{arm(Items.IRON_SWORD);var c=foe(EntityType.CREEPER,3,player());c.setAiDisabled(true);return c;});
        hold("does not hit creepers",40,()->creeper.getHealth()==creeper.getMaxHealth());
        // Healing
        fresh();
        server(()->{flint().setHealth(10);bag(Items.BREAD,3);return null;});
        soon("eats and heals",12,()->flint().getHealth()>=20&&count(Items.BREAD)==1);
        // Staying together
        fresh();
        server(()->{move(60,0);return null;});
        soon("catches up after 60 blocks",6,()->near(6));
        server(()->{move(1500,0);return null;});
        soon("catches up after 1500 blocks",40,()->near(6));
        shown("the player sees him there");
        server(()->{move(0,0);return null;});
        soon("and back again",40,()->near(6));
        shown("the player sees him at home");
        fresh();
        server(()->{
            for(int x=12;x<=14;x++)for(int y=0;y<3;y++)for(int z=-1;z<=1;z++)set(x,y,z,x==13&&z==0&&y<2?Blocks.AIR:Blocks.GLASS);
            flint().refreshPositionAndAngles(13.5,FLOOR,.5,0,0);return null;});
        soon("gets out when walled in",12,()->near(7));
        fresh();
        server(()->{bag(Items.BREAD,7);
            var nether=MinecraftClient.getInstance().getServer().getWorld(World.NETHER);
            for(var p:BlockPos.iterate(-6,79,-6,6,84,6))nether.setBlockState(p,p.getY()==79?Blocks.STONE.getDefaultState():Blocks.AIR.getDefaultState());
            player().teleport(nether,.5,80,.5,0,0);return null;});
        soon("follows into the Nether with his bag",40,()->player().getWorld().getRegistryKey()==World.NETHER&&near(6)&&count(Items.BREAD)==7);
        shown("the player sees him in the Nether");
        server(()->{move(0,0);return null;});
        soon("follows back home",40,()->flint()!=null&&flint().getWorld()==world()&&near(6)&&count(Items.BREAD)==7);
        now("is never duplicated",()->{int n=0;for(var w:MinecraftClient.getInstance().getServer().getWorlds())n+=w.getEntitiesByType(FlintMod.flint(),f->true).size();return n==1;});
        server(()->{flint().setSitting(true);move(60,0);return null;});
        hold("stays where he was told to wait",40,()->flint().getX()<12);
    }

    static void life(){
        begin();
        check("knows more than 750 lines",FlintLines.total()>750);
        check("does not repeat himself",server(()->{
            var lines=new FlintLines();var seen=new java.util.HashSet<String>();
            for(int i=0;i<30;i++)if(!seen.add(lines.pick("calm",player().getRandom())))return false;
            return true;}));
        fresh();
        tell("Флинт, жди");
        soon("waits when told in chat",5,()->flint().isSitting());
        tell("Флинт, ко мне");
        soon("comes when called",5,()->!flint().isSitting());
        server(()->{bag(Items.STONE_PICKAXE,1);set(3,0,0,Blocks.IRON_ORE);return null;});
        tell("Флинт, добудь железо");
        soon("finds and mines iron on request",25,()->count(Items.RAW_IRON)==1);
        fresh();
        tell("Флинт, расскажи анекдот");
        soon("tells a joke over his head, with a happy face",6,()->!flint().says().isEmpty()&&flint().eyes()==FlintMind.Eye.JOY.id);
        server(()->{player().teleport(world(),-1.8,FLOOR,1.5,-90,-12);return null;});
        await("the player sees the words",6,FlintDays::words);
        shot("bubble");
        int before=server(()->flint().life().friendship());
        order(FlintControl.Action.PET);
        soon("petting makes friends",5,()->flint().life().friendship()>before&&flint().eyes()==FlintMind.Eye.HEART.id);
        shot("pet");
        server(()->{flint().damage(Compat.attackBy(player()),1);return null;});
        now("takes offence when struck",()->flint().life().mood()==FlintLife.Mood.OFFENDED&&flint().eyes()==FlintMind.Eye.ANGRY.id);
        sleep(600);
        tell("Флинт, прости меня");
        soon("forgives after an apology",5,()->flint().life().mood()!=FlintLife.Mood.OFFENDED);
        server(()->{player().setStackInHand(Hand.MAIN_HAND,new ItemStack(Items.SALMON,3));return null;});
        server(()->{flint().refreshPositionAndAngles(player().getX()+1.8,FLOOR,player().getZ(),90,0);return null;});
        now("accepts a fish",()->{flint().interactMob(player(),Hand.MAIN_HAND);return player().getMainHandStack().getCount()==2&&flint().life().remembers("gift");});
        server(()->{player().setStackInHand(Hand.MAIN_HAND,ItemStack.EMPTY);return null;});
        now("keeps it all in the save",()->{
            var saved=new NbtCompound();flint().life().write(saved);
            var copy=new FlintLife(flint());copy.read(saved);
            return copy.friendship()==flint().life().friendship()&&copy.remembers("gift");});
        // A nod is not the only way to answer.
        fresh();
        server(()->{flint().heart().question(player(),world().getTime());return null;});
        tell("да");
        soon("understands a typed yes",5,()->flint().heart().known()==1&&!flint().asking());
        sleep(1000);
        server(()->{flint().life().talkative(2);flint().silence();return null;});
        soon("starts talking by himself",75,()->!flint().says().isEmpty());
        fresh();
        server(()->{flint().life().talkative(1);return null;});
        soon("sits down beside an idle owner",20,()->flint().restPose()==1);
        aim();shot("sitting");
        server(()->{move(7,0);return null;});
        soon("gets up and follows",10,()->flint().restPose()==0&&near(5));
        // Hide and seek
        fresh();
        server(()->{for(int x:new int[]{7,10,13})for(int z=-3;z<=3;z++)for(int y=0;y<3;y++)if(z!=(x==10?-3:3))set(x,y,z,Blocks.STONE);return null;});
        tell("Флинт, давай поиграем в прятки");
        soon("goes and hides",25,()->flint().life().playing()&&flint().restPose()==1);
        hold("stays down in his hiding place",40,()->flint().life().playing()&&flint().restPose()==1);
        now("cannot be seen from there",()->!player().canSee(flint()));
        server(()->{for(var d:Direction.Type.HORIZONTAL){var p=flint().getBlockPos().offset(d);
            if(FlintCover.footing(world(),p)){player().teleport(world(),p.getX()+.5,p.getY(),p.getZ()+.5,0,0);break;}}return null;});
        soon("is found",5,()->!flint().life().playing()&&flint().life().mood()==FlintLife.Mood.HAPPY);
        // Losing the owner
        fresh();
        server(()->{flint().life().talkative(1);player().clearStatusEffects();player().kill();return null;});
        client(()->{MinecraftClient.getInstance().player.requestRespawn();return null;});
        soon("remembers the owner's death and greets them again",30,()->player().isAlive()&&flint()!=null&&flint().life().remembers("death")&&near(8)&&!flint().says().isEmpty());
    }

    // --- helpers; everything that touches the world runs on the server thread ---

    private static ServerPlayerEntity player(){return MinecraftClient.getInstance().getServer().getPlayerManager().getPlayerList().get(0);}
    private static FlintEntity last;
    private static boolean reported;
    private static FlintEntity flint(){
        for(var w:MinecraftClient.getInstance().getServer().getWorlds())
            for(var f:w.getEntitiesByType(FlintMod.flint(),f->f.isAlive()&&player().getUuid().equals(f.getOwnerUuid()))){last=f;return f;}
        if(last!=null&&!reported){reported=true;say("he is missing: removed "+last.getRemovalReason()+", health "+last.getHealth()+", at "+last.getPos()+" in "+last.getWorld().getRegistryKey().getValue()
            +", known by id "+(world().getEntity(last.getUuid())!=null)+", by whom "+last.getRecentDamageSource()+", owner at "+player().getPos()+", tick "+world().getTime()+", age "+last.age);}
        return null;
    }
    private static boolean near(double blocks){var f=flint();return f!=null&&f.getWorld()==player().getWorld()&&f.squaredDistanceTo(player())<=blocks*blocks;}
    private static int count(Item item){int n=0;for(int i=0;i<9;i++){var s=flint().bag().getStack(i);if(s.isOf(item))n+=s.getCount();}return n;}
    private static int bagged(){int n=0;for(int i=0;i<9;i++)if(!flint().bag().getStack(i).isEmpty())n++;return n;}
    private static void bag(Item item,int n){for(int i=0;i<9;i++)if(flint().bag().getStack(i).isEmpty()){flint().bag().setStack(i,new ItemStack(item,n));return;}}
    private static void arm(Item item){flint().loadout().setStack(4,new ItemStack(item));}
    private static void move(double x,double z){player().teleport(world(),x+.5,FLOOR,z+.5,-90,0);}
    private static void set(int x,int y,int z,Block block){world().setBlockState(new BlockPos(x,FLOOR+y,z),block.getDefaultState());}
    private static net.minecraft.block.BlockState at(int x,int y,int z){return world().getBlockState(new BlockPos(x,FLOOR+y,z));}
    private static void tree(boolean grown){
        set(5,-1,0,Blocks.DIRT);
        for(int y=0;y<4;y++)set(5,y,0,Blocks.OAK_LOG);
        for(var p:BlockPos.iterate(4,FLOOR+2,-1,6,FLOOR+4,1))if(world().isAir(p))
            world().setBlockState(p,Blocks.OAK_LEAVES.getDefaultState().with(net.minecraft.block.LeavesBlock.PERSISTENT,!grown).with(net.minecraft.block.LeavesBlock.DISTANCE,1));
    }
    private static MobEntity foe(EntityType<? extends MobEntity> type,double x,LivingEntity target){
        MobEntity mob=type.create(world());
        mob.refreshPositionAndAngles(x+.5,FLOOR,.5,90,0);
        world().spawnEntity(mob);
        mob.setTarget(target);
        return mob;
    }
    /** The same two steps as in play: pick the action on the wheel, then right-click the block. */
    private static void mine(int height){
        flint().gather().armResource(world(),player());
        var pos=new BlockPos(3,FLOOR+height,0);
        FlintGather.markResource(player(),world(),Hand.MAIN_HAND,new BlockHitResult(Vec3d.ofCenter(pos),Direction.WEST,pos,false));
    }
    /** Typed by the client, so signing and other chat mods take part. */
    private static void tell(String text){
        client(()->{
            //#if MC>=1.19.3
            MinecraftClient.getInstance().getNetworkHandler().sendChatMessage(text);
            //#else
            MinecraftClient.getInstance().player.sendChatMessage(text,null);
            //#endif
            return null;
        });
    }
    private static void aim(){
        sleep(300);
        client(()->{var mc=MinecraftClient.getInstance();var f=actor();var d=f.getPos().add(0,1.5,0).subtract(mc.player.getEyePos());
            mc.player.setYaw((float)Math.toDegrees(Math.atan2(-d.x,d.z)));mc.player.setPitch((float)-Math.toDegrees(Math.atan2(d.y,Math.hypot(d.x,d.z))));return null;});
    }
    /** Letters of the bubble's own colour on the screen, above the chat. */
    private static boolean words(){
        var mc=MinecraftClient.getInstance();
        int found=0;
        try(var image=net.minecraft.client.util.ScreenshotRecorder.takeScreenshot(mc.getFramebuffer())){
            for(int y=0;y<image.getHeight()/2;y++)for(int x=0;x<image.getWidth();x++){
                int c=image.getColor(x,y);
                if(Math.abs((c&255)-255)<4&&Math.abs((c>>8&255)-246)<4&&Math.abs((c>>16&255)-224)<4)found++;
            }
        }
        return found>60;
    }
    /** The "wild" scenario: real trees in a naturally generated forest. */
    static void wild(){
        begin();
        int[] felled={0};
        var seen=new java.util.HashSet<BlockPos>();
        server(()->{
            var found=world().locateBiome(b->b.matchesKey(net.minecraft.world.biome.BiomeKeys.FOREST),player().getBlockPos(),6400,32,64);
            var p=found.getFirst();
            for(var q:BlockPos.iterateOutwards(p,40,0,40)){
                world().getChunk(q);
                var top=new BlockPos(q.getX(),world().getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,q.getX(),q.getZ()),q.getZ());
                if(FlintCover.footing(world(),top)){player().teleport(world(),top.getX()+.5,top.getY(),top.getZ()+.5,0,0);break;}
            }
            return null;});
        sleep(6000);
        int tried=0;
        for(;tried<8;tried++){
            var tree=server(()->{
                for(var p:BlockPos.iterateOutwards(player().getBlockPos(),28,10,28)){
                    if(!world().getBlockState(p).isIn(net.minecraft.registry.tag.BlockTags.LOGS)||seen.contains(p))continue;
                    var logs=FlintTree.of(world(),p);
                    if(logs.isEmpty()){seen.add(p.toImmutable());continue;}
                    seen.addAll(logs);
                    var low=logs.get(0);
                    for(var s:BlockPos.iterateOutwards(low,3,2,3))if(s.getSquaredDistance(low)>=2&&FlintCover.footing(world(),s)){
                        player().teleport(world(),s.getX()+.5,s.getY(),s.getZ()+.5,0,0);return logs;}
                }
                return null;});
            if(tree==null)break;
            wait("beside the owner at a tree",15,()->near(8));
            server(()->{flint().life().talkative(0);flint().bag().clear();arm(Items.IRON_AXE);return null;});
            tell("Флинт, сруби дерево");
            sleep(700);
            wait("the work ends",30,()->flint()!=null&&!flint().gather().active());
            say(server(()->{
                int logs=0;for(int i=0;i<9;i++)if(flint().bag().getStack(i).isIn(net.minecraft.registry.tag.ItemTags.LOGS))logs+=flint().bag().getStack(i).getCount();
                if(logs>0)felled[0]++;
                return "tree of "+tree.size()+" at "+tree.get(0).toShortString()+": "+logs+" logs; owner "+player().getBlockPos().toShortString()+", flint "+flint().getBlockPos().toShortString()+", last line '"+lastLine+"'";}));
        }
        check("fells real trees ("+felled[0]+" of "+tried+")",tried>0&&felled[0]*4>=tried*3);
    }
    static volatile String lastLine="";
    /** Clean area, healthy following companion with an empty bag next to the owner. */
    private static void fresh(){
        server(()->{
            move(0,0);
            for(var p:BlockPos.iterate(-3,FLOOR,-4,16,FLOOR+5,4))if(!world().isAir(p))world().setBlockState(p,Blocks.AIR.getDefaultState());
            for(var p:BlockPos.iterate(3,FLOOR-1,-2,8,FLOOR-1,3))world().setBlockState(p,Blocks.GRASS_BLOCK.getDefaultState());
            for(var e:world().getEntitiesByClass(net.minecraft.entity.Entity.class,player().getBoundingBox().expand(70),e->!(e instanceof FlintEntity)&&e!=player()))e.discard();
            if(flint()!=null)flint().setSitting(false);
            return null;
        });
        wait("beside the owner",40,()->near(8));
        server(()->{
            var f=flint();
            f.dropWork((ServerWorld)f.getWorld());
            f.life().talkative(0);f.life().getUp(); // Nothing of his own accord while an exact scenario runs.
            f.bag().clear();f.setHealth(f.getMaxHealth());f.extinguish();
            f.loadout().setStack(4,ItemStack.EMPTY);f.loadout().setStack(5,ItemStack.EMPTY);
            f.prepareCatchUp();
            f.refreshPositionAndAngles(1.5,FLOOR,1.5,-90,0);
            return null;
        });
        sleep(300);
    }
    private static void now(String what,BooleanSupplier test){check(what,server(test::getAsBoolean));}
    private static void hold(String what,int ticks,BooleanSupplier test){
        for(int i=0;i<ticks;i+=5){if(!server(test::getAsBoolean))throw new IllegalStateException(what+": "+state());sleep(250);}
        say("ok "+what);
    }
    private static void wait(String what,int seconds,BooleanSupplier test){
        long end=System.nanoTime()+seconds*1_000_000_000L;
        while(!server(test::getAsBoolean)){
            if(System.nanoTime()>end)throw new IllegalStateException("timed out: "+what+": "+state());
            sleep(50);
        }
    }
    private static void soon(String what,int seconds,BooleanSupplier test){wait(what,seconds,test);say("ok "+what);}
    private static void shown(String what){
        await(what,10,()->{var f=actor();return f!=null&&f.squaredDistanceTo(MinecraftClient.getInstance().player)<64;});
    }
    private static String state(){
        return server(()->{var f=flint();return f==null?"no companion":"at "+f.getPos()+" health "+f.getHealth()+" gather "+f.gather().active()
            +" sitting "+f.isSitting()+" eyes "+f.eyes()+" says '"+f.says()+"' bag "+f.bag().getStack(0)+f.bag().getStack(1)+" player "+player().getPos();});
    }
}
