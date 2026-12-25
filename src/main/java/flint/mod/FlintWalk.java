package flint.mod;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

final class FlintWalk {
    private final FlintEntity flint;
    private boolean guiding, waitingForPlayer, following;
    private int ticks, nextPlan, retry, progressAt, sprintTicks;
    private Vec3d anchor, previousOwner, heading;
    private int travelEnd, formationSide, yieldUntil, nextYield, nextBuildingCheck;
    private BlockPos followGoal;
    private int farSince=-1, misses;
    private static final double WAIT_DISTANCE_SQ=36, RESUME_DISTANCE_SQ=16;
    FlintWalk(FlintEntity f){flint=f;}
    boolean guiding(){return guiding;}
    private static double toHome(FlintEntity f,BlockPos p){return f.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(p));}
    boolean start(BlockPos home){
        if(toHome(flint,home)<2.25)return false;
        flint.getNavigation().stop();
        final Path p=flint.getNavigation().findPathTo(home,0);
        if(p==null||!p.reachesTarget()||!flint.getNavigation().startMovingAlong(p,.9))return false;
        guiding=true;following=false; waitingForPlayer=false;yieldUntil=0;followGoal=null;
        retry=0;anchor=flint.getPos();progressAt=ticks;nextPlan=ticks+12;
        flint.getNavigation().setSpeed(.9);
        return true;
    }
    void stop(){
        if(guiding||following)flint.getNavigation().stop();
        flint.setSprinting(false);farSince=-1;
        guiding=false;following=false;waitingForPlayer=false;yieldUntil=0;followGoal=null;
    }
    private void finish(PlayerEntity owner,String line){
        stop();flint.finishGuide(owner,line);
    }
    void tick(PlayerEntity owner,BlockPos home,boolean same){
        ticks++;
        if(owner==null||!owner.isAlive()||owner.isSpectator()||owner.getWorld()!=flint.getWorld()){
            if(guiding){stop();flint.finishGuide(null,null);}else stop();
            return;
        }
        double gap=flint.squaredDistanceTo(owner);
        sprintTicks=owner.isSprinting()&&gap>9&&gap<=144?Math.min(12,sprintTicks+1):0;
        if(guiding){
            if(!same||home==null||!flint.getWorld().isChunkLoaded(home)){
                finish(owner,"flint.home.blocked");return;
            }
            if(gap>WAIT_DISTANCE_SQ&&!waitingForPlayer){
                flint.getNavigation().stop();waitingForPlayer=true;
                flint.homeLine(owner,"flint.home.wait_player");
            }
            if(waitingForPlayer&&gap>RESUME_DISTANCE_SQ){
                flint.getLookControl().lookAt(owner,30,25);return;
            }
            if(waitingForPlayer){
                waitingForPlayer=false;nextPlan=ticks;retry=0;
                progressAt=ticks;anchor=flint.getPos(); flint.homeLine(owner,"flint.home.resume");
            }
            if(toHome(flint,home)<2.25){finish(owner,"flint.home.arrived");return;}
            if(flint.getPos().squaredDistanceTo(anchor)>.36){anchor=flint.getPos();progressAt=ticks;retry=0;}
            if(ticks>=nextPlan&&(flint.getNavigation().isIdle()||ticks-progressAt>45)){
                if(ticks-progressAt>45)flint.getNavigation().stop();
                Path route=flint.getNavigation().findPathTo(home,0);
                if(route!=null&&route.reachesTarget()&&flint.getNavigation().startMovingAlong(route,.9)&&retry<2){
                    retry++;progressAt=ticks;
                }else{finish(owner,"flint.home.blocked");return;}
                nextPlan=ticks+18;
            }
            return;
        }
        follow(owner,gap);
    }

    private void follow(PlayerEntity owner,double gap){
        Vec3d now=owner.getPos();
        Vec3d delta=previousOwner==null?Vec3d.ZERO:now.subtract(previousOwner).multiply(1,0,1);
        previousOwner=now;
        if(delta.lengthSquared()>.0016&&delta.lengthSquared()<2.25){
            Vec3d direction=delta.normalize();
            if(heading==null||heading.dotProduct(direction)<.5){
                heading=direction;formationSide=0;
            }else heading=heading.multiply(.65).add(direction.multiply(.35)).normalize();
            travelEnd=ticks+11;
        }
        if(flint.isSitting()){
            if(following)stop();
            return;
        }
        if(!(flint.getWorld() instanceof ServerWorld world))return;
        // Left far behind for two seconds: turn up behind the owner instead of staying lost.
        if(gap>256){
            if(farSince<0)farSince=ticks;
            else if(ticks-farSince>=40&&ticks%10==0&&catchUp(world,owner)){stop();return;}
        }else farSince=-1;
        if(gap>576){
            if(following)stop();
            return;
        }
        if(ticks<yieldUntil&&following&&!flint.getNavigation().isIdle())return;
        if(ticks>=nextYield && tryYield(world,owner,gap))return;

        // Sprinting itself makes him 30% faster, so these are a stroll, a brisk walk and a real run beside a running owner.
        boolean run=sprintTicks>=6||gap>81;
        double pace=run?1.12:gap>20?1.24:1.02;
        if(following)flint.getNavigation().setSpeed(pace);
        flint.setSprinting(run&&following&&!flint.getNavigation().isIdle());
        boolean alongside=heading!=null&&ticks<travelEnd&&gap<=49&&!owner.isSprinting()
            &&owner.isOnGround()&&Math.abs(flint.getY()-owner.getY())<1.1;
        if(ticks<nextPlan)return;
        if(alongside){
            nextPlan=ticks+6;
            if(trySide(world,owner,pace))return;
        }
        if(gap<=5.0){if(following)stop();return;}
        if(!following&&gap<11.0)return;
        nextPlan=ticks+11+Math.min(40,misses*8);followGoal=null;
        Path p=flint.getNavigation().findPathTo(owner,1);
        if(p!=null&&p.reachesTarget()&&flint.getNavigation().startMovingAlong(p,pace)){following=true;misses=0;}
        else{misses++;if(following)stop();}
    }
    private boolean catchUp(ServerWorld w,PlayerEntity owner){
        if(!owner.isOnGround()||owner.hasVehicle()||flint.hasVehicle()||flint.isLeashed())return false;
        var look=owner.getRotationVec(1).multiply(1,0,1).normalize();
        var center=owner.getBlockPos();
        BlockPos best=null;double score=Double.MAX_VALUE;
        for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++)for(int y=-1;y<=1;y++){
            int far=x*x+z*z;
            if(far<6||far>25)continue;
            // Prefer out of sight, then close by.
            double s=far+(look.x*x+look.z*z>0?100:0)+Math.abs(y);
            if(s>=score)continue;
            var pos=center.add(x,y,z);
            if(!FlintCover.footing(w,pos)||!w.isAir(pos)||!w.isAir(pos.up()))continue;
            best=pos;score=s;
        }
        if(best==null)return false;
        flint.getNavigation().stop();
        flint.refreshPositionAndAngles(best.getX()+.5,best.getY(),best.getZ()+.5,flint.getYaw(),flint.getPitch());
        flint.setVelocity(Vec3d.ZERO);
        return true;
    }
    private static Vec3d side(Vec3d heading){return new Vec3d(heading.z,0,-heading.x);}

    private boolean trySide(ServerWorld w,PlayerEntity owner,double pace){
        var side=side(heading);
        var center=owner.getPos();
        if(formationSide==0){
            formationSide=flint.getPos().subtract(center).dotProduct(side)>=0?1:-1;
        }
        for(int sign:new int[]{formationSide,-formationSide}){
            var offset=side.multiply(sign*1.65);
            var between=BlockPos.ofFloored(center.add(side.multiply(sign*.85)));
            var onSide=BlockPos.ofFloored(center.add(offset));
            var beside=BlockPos.ofFloored(center.add(offset).subtract(heading.multiply(.4)));
            var ahead=BlockPos.ofFloored(center.add(offset).add(heading.multiply(.95)));
            // One-block gaps and single-file corridors never qualify.
            if(!FlintCover.footing(w,between)||!FlintCover.footing(w,onSide)||!FlintCover.footing(w,beside)||!FlintCover.footing(w,ahead))continue;
            if(flint.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(beside))<.46){
                if(following)stop();formationSide=sign;return true;
            }
            if(following&&beside.equals(followGoal)&&!flint.getNavigation().isIdle()){
                formationSide=sign;return true;
            }
            if(startLocal(w,beside,pace)){formationSide=sign;return true;}
        }
        return false;
    }

    private boolean tryYield(ServerWorld world,PlayerEntity owner,double gap){
        if(gap>13||ticks%3!=0||!owner.isOnGround()||!flint.isOnGround())return false;
        var relative=flint.getPos().subtract(owner.getPos()).multiply(1,0,1);
        boolean approaching=heading!=null&&ticks<travelEnd&&relative.dotProduct(heading)>.26
            &&relative.dotProduct(heading)<2.9&&Math.abs(relative.dotProduct(side(heading)))<.68
            &&Math.abs(flint.getY()-owner.getY())<.8;
        Vec3d aim=null;
        BlockPos place=null;
        if(ticks>=nextBuildingCheck&&owner.getMainHandStack().getItem() instanceof BlockItem
            &&!owner.getMainHandStack().isOf(Items.CHEST)){
            nextBuildingCheck=ticks+6;
            if(owner.raycast(4.5,1,false) instanceof BlockHitResult hit&&hit.getType()==HitResult.Type.BLOCK
                &&Compat.reaches(owner,hit.getBlockPos())){
                var intended=hit.getBlockPos().offset(hit.getSide());
                if(world.getBlockState(intended).isAir()&&flint.getBoundingBox().intersects(new Box(intended))){
                    place=intended;
                    aim=owner.getRotationVec(1).multiply(1,0,1).normalize();
                    if(aim.lengthSquared()<.5)aim=new Vec3d(0,0,1);
                }
            }
        }
        if(!approaching&&place==null)return false;
        if(aim==null)aim=heading;
        Vec3d away=side(aim);
        for(int multiplier:new int[]{formationSide==0?1:formationSide,formationSide==0?-1:-formationSide}){
            var target=BlockPos.ofFloored(flint.getPos().add(away.multiply(multiplier*1.35)));
            if(yieldOption(world,owner,target,place))return true;
        }
        if(approaching&&place==null){
            // In the doorway, step through before the player, never sideways into a wall.
            var forward=BlockPos.ofFloored(flint.getPos().add(aim.multiply(1.35)));
            if(yieldOption(world,owner,forward,null))return true;
        }
        return false;
    }

    private boolean yieldOption(ServerWorld w,PlayerEntity owner,BlockPos target,BlockPos place){
        if(target.equals(flint.getBlockPos())||target.equals(place)||
            owner.squaredDistanceTo(Vec3d.ofBottomCenter(target))<1.14)return false;
        if(!startLocal(w,target,1.02))return false;
        yieldUntil=ticks+16;nextYield=ticks+31;nextPlan=ticks+16;
        return true;
    }

    private boolean startLocal(ServerWorld world,BlockPos target,double pace){
        if(!FlintCover.footing(world,target))return false;
        var path=flint.getNavigation().findPathTo(target,0);
        if(path==null||!path.reachesTarget()||path.getLength()>13)return false;
        for(int i=0;i<path.getLength();i++){
            var node=path.getNode(i).getBlockPos();
            if(Math.abs(node.getY()-flint.getBlockY())>1||!FlintCover.footing(world,node))return false;
        }
        if(!flint.getNavigation().startMovingAlong(path,pace))return false;
        following=true;followGoal=target;return true;
    }
}
