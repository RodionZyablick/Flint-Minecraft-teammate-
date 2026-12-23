package flint.mod;

import net.minecraft.block.Blocks;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.FishingRodItem;
import net.minecraft.item.ItemStack;
import net.minecraft.loot.LootTables;
import net.minecraft.loot.context.LootContextParameterSet;
import net.minecraft.loot.context.LootContextParameters;
import net.minecraft.loot.context.LootContextTypes;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/** Fishes from the shore with a real rod from the bag: vanilla loot, vanilla waiting time, real wear. */
final class FlintFishing {
    static final int MAX_CATCH=16;
    static final double OWNER_SQ=256;
    private final FlintEntity flint;
    private BlockPos water;
    private ItemStack rod=ItemStack.EMPTY,pose=ItemStack.EMPTY;
    private long biteAt;
    private int caught;

    FlintFishing(FlintEntity flint){this.flint=flint;}
    boolean active(){return water!=null;}

    private ItemStack findRod(){
        for(int i=0;i<flint.bag().size();i++){
            var stack=flint.bag().getStack(i);
            if(stack.getItem() instanceof FishingRodItem&&stack.getMaxDamage()-stack.getDamage()>1)return stack;
        }
        return ItemStack.EMPTY;
    }
    private static boolean surface(ServerWorld w,BlockPos p){
        return w.isChunkLoaded(p)&&w.getBlockState(p).isOf(Blocks.WATER)&&w.getFluidState(p).isOf(Fluids.WATER)
            &&w.getBlockState(p.up()).isAir();
    }
    private BlockPos findWater(ServerWorld w){
        for(var p:BlockPos.iterateOutwards(flint.getBlockPos(),5,3,5)){
            if(!surface(w,p)||flint.getBlockPos().getSquaredDistance(p)<4
                ||!surface(w,p.north())&&!surface(w,p.south())||!surface(w,p.east())&&!surface(w,p.west()))continue;
            var hit=w.raycast(new RaycastContext(flint.getEyePos(),Vec3d.ofCenter(p).add(0,.45,0),
                RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,flint));
            if(hit.getType()==HitResult.Type.MISS)return p.toImmutable();
        }
        return null;
    }

    void start(ServerWorld w,PlayerEntity owner){
        if(active())return;
        rod=findRod();
        if(rod.isEmpty()){flint.homeLine(owner,"flint.fish.rod");return;}
        BlockPos spot=flint.isTouchingWater()?null:findWater(w);
        if(spot==null){rod=ItemStack.EMPTY;flint.homeLine(owner,"flint.fish.water");return;}
        flint.prepareGather();
        water=spot;caught=0;
        pose=rod.copy();
        flint.equipStack(EquipmentSlot.MAINHAND,pose);
        flint.swingHand(Hand.MAIN_HAND);
        flint.playSound(SoundEvents.ENTITY_FISHING_BOBBER_THROW,.4f,.6f);
        cast(w);
        flint.homeLine(owner,"flint.fish.start");
    }
    private void cast(ServerWorld w){biteAt=w.getTime()+200+flint.getRandom().nextInt(300);}

    void tick(ServerWorld w,PlayerEntity owner){
        if(!active())return;
        if(owner==null||!owner.isAlive()||owner.getWorld()!=w||flint.squaredDistanceTo(owner)>OWNER_SQ
            ||flint.isTouchingWater()||flint.hurtTime>0||threatened(w,owner)){stop(owner,null);return;}
        // The owner may have taken the rod out of the bag.
        boolean carried=false;
        for(int i=0;i<flint.bag().size();i++)carried|=flint.bag().getStack(i)==rod;
        if(!carried||rod.isEmpty()){stop(owner,"flint.fish.rod");return;}
        if(!surface(w,water)){stop(owner,"flint.fish.water");return;}
        flint.getNavigation().stop();
        Vec3d float_=Vec3d.ofCenter(water).add(0,.45,0);
        flint.getLookControl().lookAt(float_.x,float_.y,float_.z,30,30);
        long left=biteAt-w.getTime();
        if(left%20==0)w.spawnParticles(left<=40?ParticleTypes.FISHING:ParticleTypes.BUBBLE,float_.x,float_.y,float_.z,left<=40?6:2,.12,0,.12,.02);
        // Never add to the bag while it is open on the owner's screen.
        if(left>0||owner.currentScreenHandler instanceof FlintLoadoutHandler)return;
        land(w,owner,float_);
    }

    private boolean threatened(ServerWorld w,PlayerEntity owner){
        return w.getTime()%10==0&&!w.getEntitiesByClass(MobEntity.class,flint.getBoundingBox().expand(12),
            m->m.isAlive()&&(m.getTarget()==owner||m.getTarget()==flint)).isEmpty();
    }

    private void land(ServerWorld w,PlayerEntity owner,Vec3d at){
        var context=new LootContextParameterSet.Builder(w).add(LootContextParameters.ORIGIN,at)
            .add(LootContextParameters.TOOL,rod).build(LootContextTypes.FISHING);
        var loot=w.getServer().getReloadableRegistries().getLootTable(LootTables.FISHING_GAMEPLAY).generateLoot(context);
        for(var stack:loot)if(!flint.bag().canStoreWhole(stack)){stop(owner,"flint.fish.full");return;}
        for(var stack:loot){
            Text name=stack.getName();
            flint.bag().store(stack);
            flint.homeLine(owner,Text.translatable("flint.fish.caught",name));
        }
        rod.damage(1,w,null,item->{});
        flint.bag().markDirty();
        flint.swingHand(Hand.MAIN_HAND);
        flint.playSound(SoundEvents.ENTITY_FISHING_BOBBER_SPLASH,.3f,1);
        w.spawnParticles(ParticleTypes.SPLASH,at.x,at.y,at.z,12,.2,.1,.2,.1);
        if(++caught>=MAX_CATCH||rod.isEmpty()||rod.getMaxDamage()-rod.getDamage()<=1){stop(owner,"flint.fish.done");return;}
        cast(w);
    }

    void stop(PlayerEntity owner,String line){
        if(!active())return;
        water=null;rod=ItemStack.EMPTY;
        if(flint.getMainHandStack()==pose)flint.equipStack(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        pose=ItemStack.EMPTY;
        if(owner!=null&&line!=null)flint.homeLine(owner,line);
    }
}
