package flint.mod;

import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/** A narrow, deliberately conservative reaction to a 1×1 full-wall enclosure. */
final class FlintEnclosure {
    private static final Direction[] SIDES={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
    private final FlintEntity actor;
    private BlockPos cell;
    private long since,retry,nextLine;
    private boolean noticed, escaping;

    FlintEnclosure(FlintEntity actor){this.actor=actor;}
    boolean active(){return cell!=null;}
    void reset(boolean stopOwnRoute){
        if(escaping&&stopOwnRoute)actor.getNavigation().stop();
        if(noticed)actor.enclosureFace(false);
        cell=null;noticed=false;escaping=false;
    }

    private static boolean solid(ServerWorld w,BlockPos at,Direction towardActor){
        return w.isChunkLoaded(at)&&w.getBlockState(at).isSideSolidFullSquare(w,at,towardActor);
    }
    private static boolean enclosed(ServerWorld w,BlockPos at){
        if(!FlintCover.footing(w,at))return false;
        for(var d:SIDES){
            var wall=at.offset(d);
            if(!solid(w,wall,d.getOpposite())||!solid(w,wall.up(),d.getOpposite()))return false;
        }
        return true;
    }
    private Path exit(ServerWorld w,BlockPos original,Direction direction,int steps){
        var requested=original.offset(direction,steps);
        for(int i=1;i<=steps;i++)if(!FlintCover.footing(w,original.offset(direction,i)))return null;
        var path=actor.getNavigation().findPathTo(requested,0);
        if(path==null||!path.reachesTarget()||path.getLength()>5)return null;
        for(int i=0;i<path.getLength();i++){
            var node=path.getNode(i).getBlockPos();int delta=node.getManhattanDistance(original);
            if(node.getY()!=original.getY()||delta>steps||!node.equals(original.offset(direction,delta))
                ||!FlintCover.footing(w,node))return null;
        }
        return path;
    }
    private void relax(){
        reset(true);
        actor.enclosureRelief();
    }
    boolean tick(ServerWorld w,PlayerEntity owner){
        var at=actor.getBlockPos();
        long now=w.getTime();
        if(actor.squaredDistanceTo(owner)>64||!actor.isOnGround()||!FlintCover.footing(w,at)){
            reset(true);return false;
        }
        if(cell!=null&&!at.equals(cell)){
            // The only suggested route is a dry, flat, cardinal step; normal follow resumes outside.
            if(escaping&&at.getY()==cell.getY()&&at.getManhattanDistance(cell)==1){relax();return true;}
            reset(true);return false;
        }
        if(cell==null&&(now+actor.getId())%4!=0)return false;
        boolean boxed=enclosed(w,at);
        if(cell==null){
            if(!boxed)return false;
            cell=at.toImmutable();since=now;retry=now;
            actor.pauseForEnclosure();
        }
        if(!noticed){
            if(!boxed){reset(true);return false;}
            if(now-since<24)return true;
            noticed=true;
            actor.enclosureFace(true);
            if(now>=nextLine){
                actor.homeLine(owner,Text.translatable("flint.enclosure.help"));
                nextLine=now+240;
            }
        }
        if(boxed){
            if(escaping){actor.getNavigation().stop();escaping=false;}
            // A fixed target at eye height, not a repeating head animation.
            var wall=Vec3d.ofCenter(cell.north());
            actor.getLookControl().lookAt(wall.x,actor.getEyeY(),wall.z,18,12);
            return true;
        }
        if(escaping&&!actor.getNavigation().isIdle())return true;
        escaping=false;
        if(now>=retry){
            retry=now+8;
            for(int steps=2;steps>=1;steps--){
                for(var d:SIDES){
                    var p=exit(w,cell,d,steps);
                    if(p!=null&&actor.getNavigation().startMovingAlong(p,.85)){escaping=true;return true;}
                }
            }
        }
        return true;
    }
}
