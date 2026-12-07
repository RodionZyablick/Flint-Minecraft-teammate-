package flint.mod;

import java.util.Comparator;
import java.util.UUID;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

final class FlintDiscovery {
    private final FlintEntity f;
    private AnimalEntity animal;
    private Vec3d firstAnimalPos;
    private UUID lastAnimal;
    private Path chosen;
    private BlockPos goal;
    private long started,expires,nextTry,nextInvite,lastAnimalUntil;
    private boolean leading,showing;
    FlintDiscovery(FlintEntity flint){f=flint;}
    boolean active(){return animal!=null;}
    boolean holdsAnimalLine(PlayerEntity p,boolean free,MobEntity visible){
        double gap=f.squaredDistanceTo(p);
        return active()||f.getWorld().getTime()<nextInvite||
            free&&visible instanceof AnimalEntity a&&supported(a)&&gap>=6.75&&gap<=10.7&&p.getMainHandStack().isEmpty()&&p.getOffHandStack().isEmpty();
    }

    private static boolean supported(AnimalEntity a){
        var type=a.getType();
        return type==EntityType.COW||type==EntityType.PIG||type==EntityType.SHEEP||type==EntityType.CHICKEN;
    }
    private boolean danger(ServerWorld world,PlayerEntity p){
        return !world.getEntitiesByClass(HostileEntity.class,f.getBoundingBox().union(p.getBoundingBox()).expand(8),
            m->m.isAlive()&&(f.squaredDistanceTo(m)<=64&&f.canSee(m)||p.squaredDistanceTo(m)<=49&&p.canSee(m))).isEmpty();
    }
    private boolean routeSafe(ServerWorld w,Path route){
        if(route==null||!route.reachesTarget()||route.getLength()>10)return false;
        int height=f.getBlockY();
        for(int i=route.getCurrentNodeIndex();i<route.getLength();i++){
            var node=route.getNode(i).getBlockPos();
            if(node.getY()!=height||!FlintScout.dry(w,node))return false;
        }
        return true;
    }
    private Path plan(ServerWorld w,AnimalEntity a){
        var delta=a.getPos().subtract(f.getPos()).multiply(1,0,1);
        if(delta.lengthSquared()<16||delta.lengthSquared()>64||Math.abs(a.getY()-f.getY())>.6)return null;
        var stop=f.getPos().add(delta.normalize().multiply(Math.min(5,delta.length()-2.55)));
        BlockPos point=BlockPos.ofFloored(stop);
        if(point.equals(f.getBlockPos())||!FlintScout.dry(w,point))return null;
        Path path=f.getNavigation().findPathTo(point,0);
        return routeSafe(w,path)?path:null;
    }
    void cancel(){
        if(active()&&leading)f.getNavigation().stop();
        animal=null;chosen=null;goal=null;leading=false;showing=false;
        f.pointPose(0);
    }
    boolean tick(ServerWorld w,PlayerEntity p,boolean free){
        long now=w.getTime();
        double gap=f.squaredDistanceTo(p);
        if(!free||!FlintConstruction.local(w)||!f.isOnGround()){
            cancel();return false;
        }
        if(!active()){
            if(f.age<60||now<nextTry||now<nextInvite||gap<6.75||gap>10.7||p.isSprinting())return false;
            nextTry=now+10;
            if(!f.canSee(p)||!p.canSee(f)||!FlintScout.dry(w,f.getBlockPos())||danger(w,p))return false;
            var candidates=w.getEntitiesByClass(AnimalEntity.class,f.getBoundingBox().expand(8),
                a->a.isAlive()&&supported(a)&&f.canSee(a)
                &&(now>=lastAnimalUntil||!a.getUuid().equals(lastAnimal))).stream()
                    .sorted(Comparator.comparingDouble(f::squaredDistanceTo)).limit(6).toList();
            for(var candidate:candidates){
                var path=plan(w,candidate);
                if(path==null)continue;
                f.prepareDiscovery();
                animal=candidate;chosen=path;goal=path.getTarget();firstAnimalPos=candidate.getPos();
                started=now;expires=now+115;nextInvite=now+480;
                lastAnimal=candidate.getUuid();lastAnimalUntil=now+1200;
                f.homeLine(p,Text.translatable("flint.discovery.notice",candidate.getType().getName()));
                return true;
            }
            return false;
        }
        if(!animal.isAlive()||now>=expires||gap>(leading?25:19)||p.isSprinting()||danger(w,p)
            ||!f.canSee(animal)||animal.getPos().squaredDistanceTo(firstAnimalPos)>3.24){
            cancel();return false;
        }
        if(showing){
            if(now+24>=expires)f.getLookControl().lookAt(p,50,24);
            else f.getLookControl().lookAt(animal,50,24);
            return true;
        }
        if(leading){
            if(f.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(goal))<.85){
                f.getNavigation().stop();showing=true;expires=now+54;
                f.getLookControl().lookAt(animal,45,24);return true;
            }
            Path route=f.getNavigation().getCurrentPath();
            if(f.getNavigation().isIdle()||!routeSafe(w,route)){cancel();return false;}
            f.getLookControl().lookAt(animal,40,22);
            return true;
        }
        long since=now-started;
        boolean pointing=since>=9&&since<46;
        if(pointing){
            Vec3d offset=animal.getPos().subtract(f.getPos());
            Vec3d ownerOffset=p.getPos().subtract(f.getPos());
            f.pointPose(offset.z*ownerOffset.x-offset.x*ownerOffset.z>0?-1:1);
            float desired=(float)Math.toDegrees(Math.atan2(-offset.x,offset.z));
            float yaw=MathHelper.stepUnwrappedAngleTowards(f.getYaw(),desired,15);
            f.setYaw(yaw);f.bodyYaw=yaw;
            f.getLookControl().lookAt(animal,60,25);
        }else {f.pointPose(0);f.getLookControl().lookAt(p,45,30);}
        if(since>=12&&gap<=4.41&&p.isOnGround()&&f.canSee(p)&&p.canSee(f)){
            if(!routeSafe(w,chosen)||!f.getNavigation().startMovingAlong(chosen,.85)){cancel();return false;}
            leading=true;expires=now+95;f.pointPose(0);
        }
        return true;
    }
}
