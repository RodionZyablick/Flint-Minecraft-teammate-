package flint.mod;

import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/** One bounded, abortable idle habit. Never opens, breaks or places anything. */
final class FlintCover {
    private final FlintEntity flint;
    private BlockPos spot;
    private Vec3d ownerAnchor;
    private long stillSince, nextSearch, stopAt, nextLine;
    private boolean sheltered;
    FlintCover(FlintEntity flint){this.flint=flint;}

    void cancel(){
        if(spot!=null&&!sheltered)flint.getNavigation().stop();
        spot=null;sheltered=false;ownerAnchor=null;
    }

    private static boolean open(ServerWorld w,BlockPos p){
        BlockState s=w.getBlockState(p);
        return s.getFluidState().isEmpty()&&s.getCollisionShape(w,p).isEmpty()
            &&!s.isOf(Blocks.POWDER_SNOW)&&!s.isOf(Blocks.SWEET_BERRY_BUSH)
            &&!s.isOf(Blocks.NETHER_PORTAL)&&!s.isOf(Blocks.END_PORTAL)&&!s.isOf(Blocks.END_GATEWAY)
            &&!s.isOf(Blocks.FIRE)&&!s.isOf(Blocks.SOUL_FIRE)&&!s.isOf(Blocks.WITHER_ROSE)
            &&!s.isOf(Blocks.POINTED_DRIPSTONE);
    }
    static boolean footing(ServerWorld w,BlockPos p){
        BlockPos floor=p.down(), upper=p.up();
        if(w.isOutOfHeightLimit(floor)||w.isOutOfHeightLimit(upper)||!w.isChunkLoaded(p)
            ||!w.getWorldBorder().contains(p))return false;
        var s=w.getBlockState(floor);
        return s.getFluidState().isEmpty()&&!s.isOf(Blocks.MAGMA_BLOCK)
            &&!s.isOf(Blocks.CAMPFIRE)&&!s.isOf(Blocks.SOUL_CAMPFIRE)
            &&s.isSideSolidFullSquare(w,floor,Direction.UP)&&open(w,p)&&open(w,upper);
    }
    private static boolean covered(ServerWorld w,BlockPos p) {
        if(!footing(w,p)||w.hasRain(p)||w.isSkyVisible(p.up()))return false;
        for(int dy=2;dy<=5;dy++){
            BlockPos roof=p.up(dy);
            if(w.getBlockState(roof).isSideSolidFullSquare(w,roof,Direction.DOWN))return true;
        }
        return false;
    }

    private Path route(ServerWorld w,BlockPos p,PlayerEntity owner){
        Path path=flint.getNavigation().findPathTo(p,0);
        if(path==null||!path.reachesTarget()||path.getLength()>11)return null;
        BlockPos origin=flint.getBlockPos();
        for(int i=0;i<path.getLength();i++){
            var node=path.getNode(i).getBlockPos();
            if(!footing(w,node)||node.getY()!=origin.getY()
                ||owner.squaredDistanceTo(Vec3d.ofBottomCenter(node))>36
                ||origin.getSquaredDistance(node)>25)return null;
        }
        return path;
    }

    /** True while this habit owns navigation; ordinary follow then waits its turn. */
    boolean tick(ServerWorld w,PlayerEntity p,boolean eligible){
        long now=w.getTime();
        if(!eligible||p==null||!p.isAlive()||p.isSpectator()||p.getWorld()!=w||
            p.isSprinting()||!w.isRaining()||flint.squaredDistanceTo(p)>36){
            cancel();return false;
        }
        if(ownerAnchor==null||p.getPos().squaredDistanceTo(ownerAnchor)>.64){
            cancel();ownerAnchor=p.getPos();stillSince=now;return false;
        }
        BlockPos here=flint.getBlockPos();
        if(spot!=null){
            if(!covered(w,spot)){cancel();return false;}
            if(sheltered){
                if(w.hasRain(here)){cancel();return false;}
                return true;
            }
            if(flint.isOnGround()&&here.equals(spot)&&!w.hasRain(here)){
                flint.getNavigation().stop();sheltered=true;
                if(now>=nextLine){flint.homeLine(p,"flint.cover.arrived");nextLine=now+400;}
                return true;
            }
            if(now>=stopAt||flint.getNavigation().isIdle()){cancel();return false;}
            return true;
        }
        if(now<nextSearch||now-stillSince<34||!flint.isOnGround()||!w.hasRain(here)
            ||flint.squaredDistanceTo(p)>25||!flint.canSee(p))return false;
        nextSearch=now+70;
        ArrayList<BlockPos> options=new ArrayList<>();
        for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++){
            if((x==0&&z==0)||x*x+z*z>16)continue;
            BlockPos to=here.add(x,0,z);
            if(p.squaredDistanceTo(Vec3d.ofBottomCenter(to))<=36&&covered(w,to))options.add(to);
        }
        options.sort(Comparator.<BlockPos>comparingDouble(here::getSquaredDistance)
            .thenComparingDouble(pos->p.squaredDistanceTo(Vec3d.ofBottomCenter(pos))));
        for(int i=0;i<Math.min(6,options.size());i++){
            BlockPos to=options.get(i);
            Path path=route(w,to,p);
            if(path==null)continue;
            flint.pauseFollowForCover();
            if(flint.getNavigation().startMovingAlong(path,1.13)){
                spot=to;stopAt=now+52;sheltered=false;
                return true;
            }
        }
        return false;
    }
}
