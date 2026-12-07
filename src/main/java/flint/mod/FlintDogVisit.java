package flint.mod;

import java.util.Comparator;
import java.util.UUID;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;

/** A small grounded social beat; it never moves or modifies the dog. */
final class FlintDogVisit {
    static final int LENGTH=46;
    private final FlintEntity flint;
    private WolfEntity dog;
    private long started, nextSearch, nextVisit, sameDogUntil;
    private UUID lastDog;
    FlintDogVisit(FlintEntity flint){this.flint=flint;}
    boolean active(){return dog!=null;}
    void clear(){if(active()){dog=null;flint.dogPose(false);}}

    private boolean friendly(WolfEntity wolf,PlayerEntity owner){
        return wolf.isAlive()&&wolf.isTamed()&&wolf.isOwner(owner)&&wolf.isSitting()
            &&!wolf.hasAngerTime()&&wolf.getTarget()==null&&flint.squaredDistanceTo(wolf)>=1.2
            &&flint.squaredDistanceTo(wolf)<=12.25&&Math.abs(flint.getY()-wolf.getY())<.8
            &&flint.canSee(wolf);
    }
    private boolean unsafe(ServerWorld world,PlayerEntity owner){
        return !world.getEntitiesByClass(HostileEntity.class,flint.getBoundingBox().expand(8),
            mob->mob.isAlive()&&flint.squaredDistanceTo(mob)<=64&&(flint.canSee(mob)||owner.canSee(mob))).isEmpty();
    }
    boolean tick(ServerWorld world,PlayerEntity owner,boolean free){
        long now=world.getTime();
        if(!free||!FlintConstruction.local(world)||!flint.isOnGround()
            ||flint.squaredDistanceTo(owner)>16||owner.isSprinting()||!flint.canSee(owner)){
            clear();return false;
        }
        if(!active()){
            if(now<nextSearch||now<nextVisit||flint.age<50)return false;
            nextSearch=now+12;
            var candidate=world.getEntitiesByClass(WolfEntity.class,flint.getBoundingBox().expand(3.5),
                w->friendly(w,owner)&&(now>=sameDogUntil||!w.getUuid().equals(lastDog))).stream()
                .min(Comparator.comparingDouble(flint::squaredDistanceTo)).orElse(null);
            if(candidate==null||unsafe(world,owner))return false;
            dog=candidate;lastDog=dog.getUuid();started=now;
            nextVisit=now+900;sameDogUntil=now+2600;
            flint.startDogVisit(owner);
        }
        long phase=now-started;
        if(phase>=LENGTH||!friendly(dog,owner)||unsafe(world,owner)){
            clear();return false;
        }
        flint.getLookControl().lookAt(phase<32?dog:owner,55,32);
        return true;
    }
}
