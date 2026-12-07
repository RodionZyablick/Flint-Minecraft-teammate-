package flint.mod;

import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.LightType;

/** Contextual initiative while following. Never explores or digs on its own. */
final class FlintCave {
    private final FlintEntity flint;
    private boolean paused;
    private long lastSample=Long.MIN_VALUE, eligibleSince=-1, nextAttempt, nextRemark;
    private BlockPos lastLight;
    FlintCave(FlintEntity flint){this.flint=flint;}
    boolean paused(){return paused;}
    void pause(){paused=true;eligibleSince=-1;}
    void resume(){paused=false;eligibleSince=-1;}
    boolean tick(ServerWorld w,PlayerEntity owner){
        if(paused||!FlintConstruction.local(w)||!flint.commandAccess(owner)||owner.isCreative()
            ||!owner.getAbilities().allowModifyWorld||owner.isSneaking()||owner.isUsingItem()
            ||!owner.isOnGround()||!flint.isOnGround()){eligibleSince=-1;return false;}
        long tick=w.getTime();
        if((tick+flint.getId())%5!=0)return false;
        BlockPos here=owner.getBlockPos(), companion=flint.getBlockPos();
        if(lastSample!=tick-5)eligibleSince=-1;
        lastSample=tick;
        if(!closedDark(w,here)||!closedDark(w,companion)){
            eligibleSince=-1;return false;
        }
        // The existing mob cue does the warning. Don't talk over it or place a torch.
        if(!w.getEntitiesByClass(HostileEntity.class,flint.getBoundingBox().expand(8),
            h->h.isAlive()&&(flint.squaredDistanceTo(h)<=49||owner.squaredDistanceTo(h)<=49)
                &&(flint.canSee(h)||owner.canSee(h))).isEmpty()){
            eligibleSince=-1;return false;
        }
        if(eligibleSince<0)eligibleSince=tick;
        if(tick-eligibleSince<25||tick<nextAttempt||
            lastLight!=null&&lastLight.getSquaredDistance(here)<64)return false;
        nextAttempt=tick+80;
        var result=FlintTorch.tryPlace(w,owner,flint);
        if(result==FlintTorch.Result.LIT){
            lastLight=here.toImmutable();nextAttempt=tick+360;eligibleSince=-1;
            flint.homeLine(owner,"flint.cave.light");
            return true;
        }
        if(result==FlintTorch.Result.NO_TORCH&&tick>=nextRemark){
            nextRemark=tick+1200;
            flint.homeLine(owner,"flint.cave.dark");
        }
        return false;
    }
    private static boolean closedDark(ServerWorld w,BlockPos p){
        return w.isChunkLoaded(p)&&!w.isSkyVisible(p.up())
            &&w.getLightLevel(LightType.SKY,p)<=3&&w.getLightLevel(p)<=6;
    }
}
