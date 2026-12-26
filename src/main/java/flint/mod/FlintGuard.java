package flint.mod;

import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ShieldItem;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

/**
 * Defends the owner and itself from mobs that are already attacking either of them.
 * Never starts a fight, and never strays far from the owner to finish one.
 */
final class FlintGuard {
    /** Neither the companion nor the threat may be further than this from the owner. */
    static final double LEASH_SQ=121;
    static final float RETREAT_HEALTH=8;
    private static final double REACH_SQ=7.3;
    private static final int SHIELD_RECOVERY=25;
    private final FlintEntity flint;
    private final FlintLoadout loadout;
    private long shieldReady;
    private long nextHit, showUntil, nextLine, nextPath;
    private boolean approaching;
    private ItemStack pose=ItemStack.EMPTY;

    FlintGuard(FlintEntity flint,FlintLoadout loadout){this.flint=flint;this.loadout=loadout;}
    void expire(long tick){if(tick>=showUntil)clearPose();}
    void clearPose(){
        if(!pose.isEmpty()&&flint.getMainHandStack()==pose)flint.equipStack(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        pose=ItemStack.EMPTY;
    }
    private void halt(){
        if(approaching)flint.getNavigation().stop();
        approaching=false;
    }
    /** One hit from the front, then a short recovery. The shield wears as it would for a player. */
    boolean block(ServerWorld world,DamageSource source,float amount){
        ItemStack shield=loadout.getStack(5);
        Vec3d from=source.getPosition();
        if(!(shield.getItem() instanceof ShieldItem)||amount<=0||from==null||!flint.isAlive()
            ||world.getTime()<shieldReady||Compat.bypassesShield(source)
            ||flint.isInvulnerableTo(source))return false;
        Vec3d facing=Vec3d.fromPolar(0,flint.getHeadYaw());
        if(from.subtract(flint.getPos()).multiply(1,0,1).normalize().dotProduct(facing)<=0)return false;
        shieldReady=world.getTime()+SHIELD_RECOVERY;
        if(amount>=3){
            Compat.wear(shield,world,1+(int)amount);
            if(shield.isEmpty())loadout.setStack(5,ItemStack.EMPTY);
            loadout.markDirty();
        }
        flint.playSound(shield.isEmpty()?SoundEvents.ITEM_SHIELD_BREAK:SoundEvents.ITEM_SHIELD_BLOCK,.8f,1);
        return true;
    }
    static boolean weapon(ItemStack stack){return Compat.sword(stack)||Compat.axe(stack);}

    /** Creepers are left alone: a melee hit only brings the blast closer to the owner. */
    private boolean threatens(MobEntity mob,PlayerEntity owner){
        return mob instanceof Monster&&!(mob instanceof CreeperEntity)&&!(mob instanceof WardenEntity)
            &&mob.isAlive()&&(mob.getTarget()==owner||mob.getTarget()==flint);
    }

    private MobEntity threat(ServerWorld world,PlayerEntity owner){
        MobEntity best=null;
        double nearest=Double.MAX_VALUE;
        for(var mob:world.getEntitiesByClass(MobEntity.class,owner.getBoundingBox().expand(11),m->threatens(m,owner))){
            double distance=flint.squaredDistanceTo(mob);
            if(distance>=nearest||mob.squaredDistanceTo(owner)>LEASH_SQ||!flint.canSee(mob))continue;
            best=mob;nearest=distance;
        }
        return best;
    }

    /** True while a fight owns movement. With mobile false it only hits what is already in reach. */
    boolean respond(ServerWorld world,PlayerEntity owner,boolean mobile){
        long now=world.getTime();
        ItemStack weapon=loadout.getStack(4);
        // Do not touch the weapon while the owner is moving it on the equipment screen.
        if(!weapon(weapon)||!FlintConstruction.local(world)||owner.isCreative()
            ||flint.isTouchingWater()||flint.squaredDistanceTo(owner)>LEASH_SQ
            ||owner.currentScreenHandler instanceof FlintLoadoutHandler){halt();return false;}
        MobEntity threat=threat(world,owner);
        if(threat==null){halt();return false;}
        flint.getLookControl().lookAt(threat,40,30);
        double reach=REACH_SQ+threat.getWidth()*threat.getWidth();
        if(flint.squaredDistanceTo(threat)<=reach){
            halt();
            if(now>=nextHit&&flint.isOnGround()&&(flint.getMainHandStack().isEmpty()||flint.getMainHandStack()==pose))
                strike(world,owner,threat,weapon,now);
            return true;
        }
        if(!mobile||flint.getHealth()<=RETREAT_HEALTH){halt();return false;}
        if(now>=nextPath||flint.getNavigation().isIdle()){
            nextPath=now+5;
            var path=flint.getNavigation().findPathTo(threat,1);
            if(path==null||!path.reachesTarget()||path.getLength()>18
                ||!flint.getNavigation().startMovingAlong(path,1.45)){halt();return false;}
            approaching=true;
        }
        return approaching;
    }

    private void strike(ServerWorld world,PlayerEntity owner,MobEntity threat,ItemStack weapon,long now){
        boolean axe=Compat.axe(weapon);
        nextHit=now+(axe?24:16);
        ItemStack appearance=weapon.copy();
        if(!Compat.strike(world,flint,threat,weapon))return;
        // This is the owner's real weapon, not the temporary avatar pose.
        Compat.wear(weapon,world,axe?2:1);
        if(weapon.isEmpty())loadout.setStack(4,ItemStack.EMPTY);
        loadout.markDirty();
        clearPose();
        pose=appearance;
        showUntil=now+8;
        flint.equipStack(EquipmentSlot.MAINHAND,pose);
        flint.swingHand(Hand.MAIN_HAND);
        if(now>=nextLine){nextLine=now+200;flint.homeLine(owner,"flint.guard.cover");}
    }
}
