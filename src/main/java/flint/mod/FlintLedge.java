package flint.mod;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/** A short visible-footing check, not a map survey or a guarantee against falling. */
final class FlintLedge {
    private static final double[] PROBES={.8,1.25,1.7,2.15,2.6,3.0};
    private Vec3d previous;
    void reset(){previous=null;}
    Vec3d spot(ServerWorld w,FlintEntity flint,PlayerEntity p) {
        var at=p.getPos();
        var prior=previous;
        previous=at;
        if(!p.isOnGround()||p.hasVehicle()||p.getAbilities().flying||p.isCreative()||
            flint.squaredDistanceTo(p)>36||!flint.canSee(p))return null;
        BlockPos feet=p.getBlockPos(), under=feet.down();
        if(!w.isChunkLoaded(feet)||!w.getBlockState(under).isSideSolidFullSquare(w,under,Direction.UP))
            return null;
        var toward=p.getRotationVec(1).multiply(1,0,1).normalize();
        if(toward.lengthSquared()<.5)return null;
        boolean advances=prior!=null&&at.subtract(prior).dotProduct(toward)>.055;
        if(!advances&&p.getPitch()<8)return null;
        BlockPos last=feet;
        for(double d:PROBES){
            BlockPos q=BlockPos.ofFloored(at.x+toward.x*d,feet.getY(),at.z+toward.z*d);
            if(q.equals(last))continue;
            last=q;
            if(!w.isChunkLoaded(q)||!w.getWorldBorder().contains(q)||w.isOutOfHeightLimit(q.down(4)))return null;
            if(!walkableAir(w,q)||!walkableAir(w,q.up()))return null;
            boolean shaft=true;
            for(int y=1;y<=4;y++)if(!w.getBlockState(q.down(y)).isAir()){shaft=false;break;}
            if(!shaft)continue;
            Vec3d mouth=Vec3d.ofBottomCenter(q).add(0,.30,0);
            if(canSee(w,flint.getEyePos(),mouth,flint)&&canSee(w,p.getEyePos(),mouth,p))
                return mouth;
            return null;
        }
        return null;
    }
    private static boolean walkableAir(ServerWorld w,BlockPos p) {
        var s=w.getBlockState(p);
        return s.getFluidState().isEmpty()&&s.getCollisionShape(w,p).isEmpty();
    }
    private static boolean canSee(ServerWorld w,Vec3d eyes,Vec3d point,net.minecraft.entity.Entity actor){
        return w.raycast(new RaycastContext(eyes,point,RaycastContext.ShapeType.COLLIDER,
            RaycastContext.FluidHandling.NONE,actor)).getType()==HitResult.Type.MISS;
    }
}
