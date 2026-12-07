package flint.mod;

import java.util.Comparator;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

/** Fetch a single real, explicitly pointed out stack in a local solo world. */
final class FlintFetch {
    private final FlintEntity flint;
    private ItemEntity target;
    private ItemStack expected=ItemStack.EMPTY;
    private BlockPos origin;
    private Vec3d firstPosition;
    private long deadline,rethink;
    private boolean returning,wasSitting;
    FlintFetch(FlintEntity f){flint=f;}
    boolean active(){return origin!=null;}

    private static boolean input(PlayerEntity p,Hand hand){
        return hand==Hand.MAIN_HAND&&p.isAlive()&&!p.isSpectator()&&p.isSneaking()&&
            p.getStackInHand(hand).isOf(Items.CHEST);
    }
    private static java.util.Optional<Pick> pick(PlayerEntity p,World w){
        var eye=p.getEyePos();
        var end=eye.add(p.getRotationVec(1).multiply(5.2));
        var block=w.raycast(new RaycastContext(eye,end,RaycastContext.ShapeType.COLLIDER,
            RaycastContext.FluidHandling.NONE,p));
        final Vec3d limit=block.getType()==HitResult.Type.BLOCK?block.getPos():end;
        return w.getEntitiesByClass(ItemEntity.class,p.getBoundingBox().expand(6),ItemEntity::isAlive)
            .stream().map(e->new Pick(e,e.getBoundingBox().expand(.17).raycast(eye,limit).orElse(null)))
            .filter(a->a.hit!=null).min(Comparator.comparingDouble(a->a.hit.squaredDistanceTo(eye)));
    }
    private static java.util.Optional<FlintEntity> companion(PlayerEntity p,World w){
        return w.getEntitiesByClass(FlintEntity.class,p.getBoundingBox().expand(8),
            f->f.isAlive()&&f.isOwner(p)&&f.squaredDistanceTo(p)<=64)
            .stream().min(Comparator.comparingDouble(p::squaredDistanceTo));
    }
    // Ask the client to send the normal use packet, but don't predict a chest placement.
    static boolean suppressPrediction(PlayerEntity p,World w,Hand h){
        return w.isClient&&input(p,h)&&pick(p,w).isPresent()&&companion(p,w).isPresent();
    }
    static boolean command(PlayerEntity p,World world,Hand hand) {
        if(!input(p,hand)||!(world instanceof ServerWorld w)||!FlintConstruction.local(w))return false;
        var drop=pick(p,w);
        if(drop.isEmpty())return false;
        var flint=companion(p,w);
        if(flint.isEmpty())return false;
        flint.get().fetch().start(w,p,drop.get().item);
        return true;
    }

    private record Pick(ItemEntity item,Vec3d hit){}
    private boolean stable(ServerWorld w,PlayerEntity p) {
        if(target==null||!target.isAlive()||target.getWorld()!=w||target.getOwner()!=p
            ||target.getPos().squaredDistanceTo(firstPosition)>2.25||flint.squaredDistanceTo(target)>100)return false;
        var stack=target.getStack();
        return ItemStack.areItemsAndComponentsEqual(stack,expected)&&stack.getCount()==expected.getCount();
    }
    private boolean sees(ServerWorld w,ItemEntity item){
        return w.raycast(new RaycastContext(flint.getEyePos(),item.getPos().add(0,.12,0),
            RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,flint)).getType()==HitResult.Type.MISS;
    }
    private Path route(ServerWorld w,BlockPos p){
        if(!FlintCover.footing(w,p))return null;
        var route=flint.getNavigation().findPathTo(p,0);
        if(route==null||!route.reachesTarget()||route.getLength()>22)return null;
        var here=flint.getBlockPos();
        for(int i=0;i<route.getLength();i++){
            var n=route.getNode(i).getBlockPos();
            if(!FlintCover.footing(w,n)||Math.abs(n.getY()-here.getY())>1||n.getSquaredDistance(here)>121)return null;
        }
        return route;
    }

    private void start(ServerWorld w,PlayerEntity p,ItemEntity i){
        if(active()||flint.deposit().active()||flint.scouting()||flint.gather().active()||flint.construction().active()||
            flint.midHop()||flint.isGuidingHome()){flint.homeLine(p,"flint.fetch.busy");return;}
        if(i.getOwner()!=p){flint.homeLine(p,"flint.fetch.not_yours");return;}
        if(!i.isOnGround()||flint.squaredDistanceTo(i)>100||!sees(w,i)||!flint.isOnGround()){
            flint.homeLine(p,"flint.fetch.no_path");return;
        }
        if(!flint.bag().canStoreWhole(i.getStack())){flint.homeLine(p,"flint.fetch.full");return;}
        Path path=route(w,i.getBlockPos());
        if(path==null){flint.homeLine(p,"flint.fetch.no_path");return;}
        wasSitting=flint.isSitting();
        flint.prepareFetch();
        if(!flint.getNavigation().startMovingAlong(path,1.02)){
            flint.setSitting(wasSitting);flint.homeLine(p,"flint.fetch.no_path");return;
        }
        origin=flint.getBlockPos();target=i;firstPosition=i.getPos();expected=i.getStack().copy();
        long now=w.getTime();deadline=now+135;rethink=now+9;returning=false;
        flint.homeLine(p,"flint.fetch.go");
    }
    void stop(PlayerEntity p,String explicit){
        if(!active())return;
        flint.getNavigation().stop();flint.setSitting(wasSitting);
        if(p!=null){
            if(returning&&explicit==null)flint.homeLine(p,Text.translatable("flint.fetch.done",expected.getName(),expected.getCount()));
            else flint.homeLine(p,returning?"flint.fetch.in_bag":explicit==null?"flint.fetch.changed":explicit);
        }
        origin=null;target=null;expected=ItemStack.EMPTY;returning=false;
    }
    void tick(ServerWorld w,PlayerEntity p){
        if(!active())return;
        if(p==null||!p.isAlive()||p.isSpectator()||p.getWorld()!=w||!FlintConstruction.local(w)){
            stop(null,null);return;
        }
        long now=w.getTime();
        if(flint.squaredDistanceTo(p)>144||now>=deadline){stop(p,"flint.fetch.changed");return;}
        if(returning){
            if(flint.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(origin))<1.20){stop(p,null);return;}
            if(flint.getNavigation().isIdle()&&now>=rethink){stop(p,"flint.fetch.no_path");}
            return;
        }
        if(!stable(w,p)){stop(p,"flint.fetch.changed");return;}
        flint.getLookControl().lookAt(target.getX(),target.getY()+.12,target.getZ(),30,35);
        if(flint.isOnGround()&&target.isOnGround()&&flint.squaredDistanceTo(target)<1.1&&sees(w,target)){
            if(!flint.bag().canStoreWhole(expected)){stop(p,"flint.fetch.full");return;}
            // Server thread; the actual entity's unchanged stack has just been revalidated.
            flint.bag().store(expected);
            flint.sendPickup(target,expected.getCount());
            flint.swingHand(Hand.MAIN_HAND);
            target.discard();target=null;returning=true;flint.getNavigation().stop();
            if(flint.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(origin))<1.20){stop(p,null);return;}
            Path back=route(w,origin);
            if(back==null||!flint.getNavigation().startMovingAlong(back,1.02)){stop(p,"flint.fetch.no_path");return;}
            deadline=now+140;rethink=now+8;
            return;
        }
        if(now>=rethink&&flint.getNavigation().isIdle()){
            rethink=now+11;
            Path path=route(w,target.getBlockPos());
            if(path==null||!flint.getNavigation().startMovingAlong(path,1.02))stop(p,"flint.fetch.no_path");
        }
    }
}
