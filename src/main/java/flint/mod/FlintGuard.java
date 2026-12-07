package flint.mod;

import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SwordItem;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;

/** Close defense only. No chase, target ownership, or ranged/combat AI. */
final class FlintGuard {
    private final FlintEntity flint;
    private final FlintLoadout loadout;
    private long nextHit, showUntil, nextLine;
    private ItemStack pose=ItemStack.EMPTY;
    FlintGuard(FlintEntity flint,FlintLoadout loadout){this.flint=flint;this.loadout=loadout;}
    void expire(long tick){if(tick>=showUntil)clearPose();}
    void clearPose(){
        if(!pose.isEmpty()&&flint.getMainHandStack()==pose)flint.equipStack(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        pose=ItemStack.EMPTY;
    }
    boolean respond(ServerWorld world,PlayerEntity owner){
        long now=world.getTime();
        if(now<nextHit||!FlintConstruction.local(world)||owner.isCreative()||owner.isSleeping()
            ||!flint.isOnGround()||flint.isTouchingWater()||flint.squaredDistanceTo(owner)>16
            ||!flint.getMainHandStack().isEmpty()||!owner.currentScreenHandler.equals(owner.playerScreenHandler))return false;
        ItemStack sword=loadout.getStack(4);
        if(!(sword.getItem() instanceof SwordItem))return false;
        ZombieEntity threat=null;
        double nearest=5.29;
        for(var mob:world.getEntitiesByClass(ZombieEntity.class,flint.getBoundingBox().expand(2.3),
            z->z.getType()==net.minecraft.entity.EntityType.ZOMBIE&&z.isAlive()&&!z.isBaby()&&z.getTarget()==owner&&!z.isOnFire())){
            double distance=flint.squaredDistanceTo(mob);
            if(distance>nearest||Math.abs(mob.getY()-flint.getY())>1||!flint.canSee(mob)
                ||mob.squaredDistanceTo(owner)>9||!owner.canSee(mob))continue;
            threat=mob;nearest=distance;
        }
        if(threat==null)return false;
        nextHit=now+20;
        ItemStack appearance=sword.copy();
        if(!threat.damage(flint.getDamageSources().mobAttack(flint),4f))return false;
        // This is the owner's real sword, not the temporary avatar pose.
        sword.damage(1,world,null,item->{});
        if(sword.isEmpty())loadout.setStack(4,ItemStack.EMPTY);
        loadout.markDirty();
        pose=appearance;
        showUntil=now+8;
        flint.equipStack(EquipmentSlot.MAINHAND,pose);
        flint.getLookControl().lookAt(threat,40,30);
        flint.swingHand(Hand.MAIN_HAND);
        if(now>=nextLine){nextLine=now+200;flint.homeLine(owner,"flint.guard.cover");}
        return true;
    }
}
