package flint.mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/** A short celebration of an actually completed large build; changes no inventory or blocks. */
final class FlintHouseReaction {
    private final FlintEntity f;
    private record Build(BlockPos origin,int width,int depth,int height,List<BlockPos> views) {
        boolean contains(BlockPos p){
            return p.getX()>=origin.getX()&&p.getX()<origin.getX()+width&&
                   p.getZ()>=origin.getZ()&&p.getZ()<origin.getZ()+depth;
        }
        int edgeDistanceSq(BlockPos p){
            int dx=Math.max(origin.getX()-p.getX(),p.getX()-(origin.getX()+width-1));
            int dz=Math.max(origin.getZ()-p.getZ(),p.getZ()-(origin.getZ()+depth-1));
            dx=Math.max(0,dx);dz=Math.max(0,dz);
            return dx*dx+dz*dz;
        }
    }
    private Build build;
    private BlockPos stand, view, start;
    private long deadline, stoodAt, nextThreat;
    private boolean admiring;

    FlintHouseReaction(FlintEntity f){this.f=f;}
    boolean active(){return build!=null;}

    private boolean danger(ServerWorld w,PlayerEntity owner){
        return !w.getEntitiesByClass(HostileEntity.class,f.getBoundingBox().union(owner.getBoundingBox()).expand(8),
            m->m.isAlive()&&(!(m instanceof SpiderEntity)||m.getTarget()==f||m.getTarget()==owner)
              &&(f.squaredDistanceTo(m)<=64&&f.canSee(m)||
                 owner.squaredDistanceTo(m)<=49&&owner.canSee(m))).isEmpty();
    }

    private boolean safe(ServerWorld w,BlockPos p,BlockPos from,Build house){
        if(p.getY()!=from.getY()||p.getSquaredDistance(from)>25||house.contains(p)||!FlintCover.footing(w,p))return false;
        if(!w.getBlockState(p).isAir()||!w.getBlockState(p.up()).isAir())return false;
        return w.getOtherEntities(f,f.getBoundingBox().offset(Vec3d.ofBottomCenter(p).subtract(f.getPos())),
            e->e instanceof LivingEntity&&e.isAlive()).isEmpty();
    }

    private boolean routeSafe(ServerWorld w,Path route,BlockPos from,Build house){
        if(route==null||!route.reachesTarget()||route.getLength()>10)return false;
        for(int i=route.getCurrentNodeIndex();i<route.getLength();i++){
            if(!safe(w,route.getNode(i).getBlockPos(),from,house))return false;
        }
        return true;
    }

    private boolean visible(ServerWorld w,Vec3d eyes,BlockPos target){
        if(!w.isChunkLoaded(target)||w.getBlockState(target).isAir())return false;
        BlockHitResult hit=w.raycast(new RaycastContext(eyes,Vec3d.ofCenter(target),
                RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,f));
        return hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(target);
    }

    void done(ServerWorld w,PlayerEntity owner,BlockPos origin,int width,int depth,int height,
              List<BlockPos> completed){
        if(active())cancel();
        if(!FlintConstruction.local(w)||!f.isOnGround()||f.hurtTime>0||danger(w,owner))return;
        var center=Vec3d.ofBottomCenter(origin).add(width*.5,height*.45,depth*.5);
        // A bounded sample across the plan includes roof, wall and floor targets.
        List<BlockPos> sample=new ArrayList<>(completed.stream().sorted(Comparator
            .comparingDouble((BlockPos p)->Vec3d.ofCenter(p).squaredDistanceTo(center))).limit(14).toList());
        sample.addAll(completed.stream().sorted(Comparator.<BlockPos>comparingInt(BlockPos::getY)
            .reversed()).limit(10).toList());
        sample.addAll(completed.stream().limit(8).toList());
        Build house=new Build(origin,width,depth,height,List.copyOf(sample));
        BlockPos from=f.getBlockPos();
        if(!safe(w,from,from,house))return;
        List<BlockPos> choices=new ArrayList<>();
        for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++){
            BlockPos p=from.add(x,0,z);
            double travel=f.squaredDistanceTo(Vec3d.ofBottomCenter(p));
            int edge=house.edgeDistanceSq(p);
            if(travel>=4&&travel<=16&&edge>=4&&edge<=16&&
               owner.squaredDistanceTo(Vec3d.ofBottomCenter(p))<=100&&safe(w,p,from,house))choices.add(p);
        }
        choices.sort(Comparator.<BlockPos>comparingDouble(p->Math.abs(
            f.squaredDistanceTo(Vec3d.ofBottomCenter(p))-8.0)).thenComparingInt(house::edgeDistanceSq));
        for(BlockPos p:choices.stream().limit(12).toList()){
            Vec3d eyes=Vec3d.ofBottomCenter(p).add(0,f.getEyeY()-f.getY(),0);
            BlockPos target=house.views.stream().filter(a->visible(w,eyes,a)).findFirst().orElse(null);
            if(target==null)continue;
            Path path=f.getNavigation().findPathTo(p,0);
            if(!routeSafe(w,path,from,house))continue;
            f.setSitting(false);
            if(!f.getNavigation().startMovingAlong(path,.82)){f.setSitting(true);continue;}
            build=house;stand=p;view=target;start=from;
            deadline=w.getTime()+68;nextThreat=w.getTime()+4;admiring=false;
            return;
        }
    }

    void cancel(){
        if(!active())return;
        f.getNavigation().stop();
        f.setSitting(true);
        build=null;stand=null;view=null;start=null;admiring=false;
    }

    boolean tick(ServerWorld w,PlayerEntity p,boolean allowed){
        if(!active())return false;
        long now=w.getTime();
        if(!allowed||p==null||!p.isAlive()||p.isSpectator()||p.getWorld()!=w||
            !FlintConstruction.local(w)||!f.isOnGround()||f.hurtTime>0||
            f.squaredDistanceTo(p)>100||now>=deadline||
            !safe(w,stand,start,build)||now>=nextThreat&&danger(w,p)){
            cancel();return false;
        }
        if(now>=nextThreat)nextThreat=now+4;
        if(!admiring){
            if(f.squaredDistanceTo(Vec3d.ofBottomCenter(stand))<=.75){
                if(!visible(w,f.getEyePos(),view)){cancel();return false;}
                f.getNavigation().stop();f.setSitting(true);
                stoodAt=now;deadline=now+42;admiring=true;
                f.housePleased();
            }else if(f.getNavigation().isIdle()||!routeSafe(w,f.getNavigation().getCurrentPath(),start,build)){
                cancel();return false;
            }else return true;
        }
        if(!visible(w,f.getEyePos(),view)){cancel();return false;}
        long beat=now-stoodAt;
        if(beat>=26)f.getLookControl().lookAt(p,45,30);
        else{
            Vec3d aim=Vec3d.ofCenter(view);
            // One small actual look-down-and-back beat, leaving all approved eye art intact.
            double nod=beat>=10&&beat<=21?Math.sin((beat-10)*Math.PI/11.0)*.72:0;
            f.getLookControl().lookAt(aim.x,aim.y-nod,aim.z,45,28);
        }
        return true;
    }
}
