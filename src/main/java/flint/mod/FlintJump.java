package flint.mod;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/** Actual one-block ditch jump: a shallow dry fallback, visible landing and safe run-out are mandatory. */
final class FlintJump {
    private final FlintEntity flint;
    private Plan plan;
    private long ready, launched, nextTry, nextLine, recoverUntil;
    private boolean inAir;
    private record Plan(BlockPos start,Direction direction,BlockPos land,BlockPos runout){}
    FlintJump(FlintEntity flint){this.flint=flint;}
    boolean airborne(){return inAir;}

    void cancelPrep(){
        if(!inAir&&plan!=null){plan=null;flint.hopPose(0);}
        if(recoverUntil>0){flint.getNavigation().stop();recoverUntil=0;}
    }

    void abort(){inAir=false;cancelPrep();plan=null;flint.hopPose(0);}

    private static boolean airColumn(ServerWorld w,BlockPos p){
        if(w.isOutOfHeightLimit(p.up(3))||!w.isChunkLoaded(p)||!w.getWorldBorder().contains(p))return false;
        for(int i=0;i<=3;i++){
            var state=w.getBlockState(p.up(i));
            if(!state.isAir()||!state.getFluidState().isEmpty())return false;
        }
        return true;
    }
    private static boolean safe(ServerWorld w,Plan plan) {
        var start=plan.start;var hole=start.offset(plan.direction);
        // A fall here lands on ordinary, dry, solid footing one block below.
        return FlintCover.footing(w,start)&&airColumn(w,start)&&airColumn(w,hole)&&
            w.getBlockState(hole.down()).isAir()&&FlintCover.footing(w,hole.down())&&
            FlintCover.footing(w,plan.land)&&airColumn(w,plan.land)&&
            FlintCover.footing(w,plan.runout)&&airColumn(w,plan.runout);
    }
    private Plan nearby(ServerWorld w,PlayerEntity p) {
        if(!flint.isOnGround()||!p.isOnGround()||p.hasVehicle()||p.getAbilities().flying||
            flint.squaredDistanceTo(p)<3.35||flint.squaredDistanceTo(p)>29||!flint.canSee(p))return null;
        BlockPos start=flint.getBlockPos();
        if(flint.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(start))>.18)return null;
        Vec3d delta=p.getPos().subtract(flint.getPos());
        if(Math.abs(delta.y)>.58)return null;
        Direction d;
        if(Math.abs(delta.x)>Math.abs(delta.z)){
            if(Math.abs(delta.z)>.70)return null;
            d=delta.x>0?Direction.EAST:Direction.WEST;
        }else{
            if(Math.abs(delta.x)>.70)return null;
            d=delta.z>0?Direction.SOUTH:Direction.NORTH;
        }
        BlockPos land=start.offset(d,2), runout=start.offset(d,3);
        var result=new Plan(start,d,land,runout);
        if(!safe(w,result)||!p.getBlockPos().isWithinDistance(land,2.1))return null;
        var across=Vec3d.ofBottomCenter(land).add(0,.7,0);
        if(w.raycast(new RaycastContext(flint.getEyePos(),across,RaycastContext.ShapeType.COLLIDER,
            RaycastContext.FluidHandling.NONE,flint)).getType()!=HitResult.Type.MISS)return null;
        return result;
    }

    /** Owns pose and normal navigation until the genuine game-physics landing. */
    boolean tryJump(ServerWorld w,PlayerEntity p,boolean allowed){
        long now=w.getTime();
        if(!allowed){cancelPrep();return false;}
        if(recoverUntil>0){
            if(now<recoverUntil&&!flint.getNavigation().isIdle())return true;
            cancelPrep();
        }
        if(plan!=null){
            Plan still=nearby(w,p);
            if(!plan.equals(still)){cancelPrep();nextTry=now+12;return false;}
            var point=Vec3d.ofBottomCenter(plan.land);
            flint.getLookControl().lookAt(point.x,point.y+.3,point.z,34,24);
            if(now>=ready){
                var dir=plan.direction;
                flint.launchHop(dir.getOffsetX(),dir.getOffsetZ(),dir.asRotation());
                launched=now;inAir=true;flint.hopPose(2);
            }
            return true;
        }
        if(now<nextTry)return false;
        nextTry=now+5;
        plan=nearby(w,p);
        if(plan==null)return false;
        flint.pauseOrdinaryForHop();
        flint.hopPose(1);ready=now+7;
        return true;
    }

    void airTick(ServerWorld w,PlayerEntity p){
        long now=w.getTime();
        if(now-launched<4)return;
        if(!flint.isOnGround()&&now-launched<28&&!flint.isTouchingWater())return;
        boolean reached=flint.isOnGround()&&flint.getBlockPos().getY()==plan.land.getY()&&
            flint.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(plan.land))<1.21;
        var ended=plan;
        inAir=false;plan=null;flint.hopPose(0);nextTry=now+30;
        if(!reached&&flint.isOnGround()&&flint.getBlockY()==ended.land.getY()-1
            &&safe(w,ended)){
            var escape=flint.getNavigation().findPathTo(ended.land,0);
            if(escape!=null&&escape.reachesTarget()&&flint.getNavigation().startMovingAlong(escape,1.02))
                recoverUntil=now+35;
        }
        if(reached&&p!=null&&p.isAlive()&&flint.squaredDistanceTo(p)<36&&now>=nextLine){
            flint.homeLine(p,"flint.jump.landed");nextLine=now+150;
        }
    }
}
