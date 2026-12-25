package flint.mod;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Loader-neutral content and interaction rules. The Fabric/Forge/NeoForge entrypoints only forward events here. */
public final class FlintMod {
    private static EntityType<FlintEntity> flint;
    private static Item egg;
    private FlintMod(){}

    public static Identifier id(String path){return Compat.id("flint",path);}

    /** Created on first use, which every loader performs while its registries are still open. */
    public static EntityType<FlintEntity> flint(){
        if(flint==null){
            var builder=EntityType.Builder.<FlintEntity>create(FlintEntity::new,SpawnGroup.CREATURE);
            //#if MC>=1.20.5
            builder.dimensions(0.6f,1.8f);
            //#else
            builder.setDimensions(0.6f,1.8f);
            //#endif
            flint=builder.maxTrackingRange(8).build("flint:companion");
        }
        return flint;
    }
    public static Item egg(){
        if(egg==null){
            var settings=new Item.Settings();
            //#if MC<1.19.3
            settings.group(net.minecraft.item.ItemGroup.MISC);
            //#endif
            egg=new SpawnEggItem(flint(),0x222326,0xDFDDDC,settings);
        }
        return egg;
    }

    /** Forwarded by a mixin after a player placed a block. */
    public static void placed(World w,PlayerEntity p,BlockPos pos){
        if(p==null||!(w instanceof net.minecraft.server.world.ServerWorld s))return;
        FlintGuardrail.run("watching a placed block",()->FlintRhythm.placed(s,p,pos));
        FlintGuardrail.run("watching the owner build",()->FlintLife.built(s,p));
    }
    // What the loaders report; each is guarded, so a mistake here never reaches the game.
    static void serverTick(net.minecraft.server.MinecraftServer server){
        FlintArrival.tick(server);
        FlintGuardrail.run("catching up",()->FlintCatchUp.tick(server));
    }
    static void broke(World w,PlayerEntity p,BlockPos pos,net.minecraft.block.BlockState state){
        if(p!=null&&w instanceof net.minecraft.server.world.ServerWorld s)FlintGuardrail.run("watching a broken block",()->FlintLife.broke(s,p,pos,state));
    }
    static void died(net.minecraft.entity.LivingEntity victim,net.minecraft.entity.damage.DamageSource source){
        FlintGuardrail.run("noticing a death",()->FlintLife.someoneDied(victim,source));
    }
    static void chat(net.minecraft.server.network.ServerPlayerEntity sender,String said){
        // Answer after the message itself has reached the chat.
        sender.server.execute(()->FlintGuardrail.run("listening to the chat",()->FlintSpeech.hear(sender,said)));
    }

    /** First handler that answers wins, in the same order on every loader. */
    static ActionResult useBlock(PlayerEntity p,World w,Hand h,BlockHitResult hit){
        return FlintGuardrail.get("a click on a block",ActionResult.PASS,()->answerBlock(p,w,h,hit));
    }
    static ActionResult useItem(PlayerEntity p,World w,Hand h){
        return FlintGuardrail.get("an item use",ActionResult.PASS,()->answerItem(p,w,h));
    }
    private static ActionResult answerBlock(PlayerEntity p,World w,Hand h,BlockHitResult hit){
        var result=FlintDeposit.mark(p,w,h,hit);
        if(result==ActionResult.PASS)result=FlintFetch.suppressPrediction(p,w,h)?ActionResult.SUCCESS
            :FlintFetch.command(p,w,h)?ActionResult.CONSUME:ActionResult.PASS;
        if(result==ActionResult.PASS)result=FlintConstruction.bookOnBlock(p,w,h,hit);
        if(result==ActionResult.PASS)result=FlintConstruction.markFence(p,w,h,hit);
        if(result==ActionResult.PASS)result=FlintGather.markResource(p,w,h,hit);
        if(result==ActionResult.PASS)result=FlintGather.mark(p,w,h,hit);
        if(result==ActionResult.PASS)result=FlintGather.markWheat(p,w,h,hit);
        if(result==ActionResult.PASS&&FlintScout.recallNear(p,w,h))result=ActionResult.CONSUME;
        return result;
    }
    private static ActionResult answerItem(PlayerEntity p,World w,Hand h){
        if(FlintFetch.suppressPrediction(p,w,h))return ActionResult.SUCCESS;
        if(FlintFetch.command(p,w,h))return ActionResult.CONSUME;
        var result=FlintConstruction.bookInAir(p,w,h);
        if(result==ActionResult.PASS&&FlintScout.recallNear(p,w,h))result=ActionResult.CONSUME;
        return result;
    }
}
