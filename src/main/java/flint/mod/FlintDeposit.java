package flint.mod;

import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.enums.ChestType;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

final class FlintDeposit {
    private final FlintEntity actor;
    static final int REACH_TICKS=14, SETTLE_TICKS=8, POSE_TICKS=REACH_TICKS+SETTLE_TICKS;
    private long pending, timeout, grace, reachAt=-1;
    private boolean transferred;
    private boolean pickSlot;
    private ItemStack takeSample=ItemStack.EMPTY;
    private int takeSlot=-1;
    private BlockPos target, origin;
    private ChestBlockEntity identity;
    private boolean returning, wasSitting, movedItems;
    FlintDeposit(FlintEntity actor){this.actor=actor;step=new FlintStep(actor);}
    boolean active(){return target!=null;}

    void arm(ServerWorld w,PlayerEntity p,boolean take){
        if(active()||actor.hasJobOtherThanDeposit()){actor.homeLine(p,"flint.deposit.busy");return;}
        for(var f:w.getEntitiesByClass(FlintEntity.class,p.getBoundingBox().expand(14),f->f.isOwner(p)))f.deposit().clearPick();
        if(!take&&actor.bag().isEmpty()){actor.homeLine(p,"flint.deposit.empty");return;}
        pickSlot=take;
        pending=w.getTime()+300;
        actor.homeLine(p,take?"flint.chest_take.point":"flint.deposit.point");
    }
    static ActionResult mark(PlayerEntity p,World world,Hand hand,BlockHitResult hit){
        if(hand!=Hand.MAIN_HAND||!(world instanceof ServerWorld w)||!FlintConstruction.local(w)
            ||p.isCreative()||!p.isAlive()||p.isSpectator()||!w.getBlockState(hit.getBlockPos()).isOf(Blocks.CHEST))
            return ActionResult.PASS;
        for(var f:w.getEntitiesByClass(FlintEntity.class,p.getBoundingBox().expand(8),
            f->f.isAlive()&&f.isOwner(p)&&f.deposit().pending>w.getTime())){
            if(!Compat.reaches(p,hit.getBlockPos()))return ActionResult.PASS;
            f.deposit().markChest(w,p,hit.getBlockPos());
            return ActionResult.CONSUME;
        }
        return ActionResult.PASS;
    }
    private ChestBlockEntity chest(ServerWorld w,PlayerEntity p,BlockPos at){
        if(!w.isChunkLoaded(at)||!w.getWorldBorder().contains(at)||!p.getAbilities().allowModifyWorld
            ||!w.canPlayerModifyAt(p,at))return null;
        var state=w.getBlockState(at);
        if(!state.isOf(Blocks.CHEST)||state.get(ChestBlock.CHEST_TYPE)!=ChestType.SINGLE
            ||!(w.getBlockEntity(at) instanceof ChestBlockEntity c)||c.isRemoved())return null;
        if(w.getBlockState(at.up()).isSolidBlock(w,at.up()))return null;
        if(!w.getEntitiesByClass(net.minecraft.entity.passive.CatEntity.class,new net.minecraft.util.math.Box(at.up()),
            cat->cat.isInSittingPose()).isEmpty())return null;
        var nbt=Compat.toNbt(c);
        if(nbt.contains("LootTable")||nbt.contains("Lock")&&!nbt.getString("Lock").isEmpty())return null;
        return c;
    }
    private boolean sees(ServerWorld w,BlockPos at){
        var hit=w.raycast(new RaycastContext(actor.getEyePos(),Vec3d.ofCenter(at),
            RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,actor));
        return hit.getBlockPos().equals(at);
    }
    private Path route(ServerWorld w,BlockPos end){
        if(!FlintCover.footing(w,end))return null;
        var path=actor.getNavigation().findPathTo(end,0);
        if(path==null||!path.reachesTarget()||path.getLength()>22)return null;
        var start=actor.getBlockPos();
        for(int i=0;i<path.getLength();i++){
            var n=path.getNode(i).getBlockPos();
            if(!FlintCover.footing(w,n)||Math.abs(n.getY()-start.getY())>1||n.getSquaredDistance(start)>100)return null;
        }
        return path;
    }
    private void markChest(ServerWorld w,PlayerEntity p,BlockPos at){
        boolean choose=pickSlot;
        clearPick();
        if(active()||actor.hasJobOtherThanDeposit()){actor.homeLine(p,"flint.deposit.busy");return;}
        var c=chest(w,p,at);
        if(c==null||actor.squaredDistanceTo(Vec3d.ofCenter(at))>81||!actor.isOnGround()){
            actor.homeLine(p,"flint.deposit.unavailable");return;
        }
        if(!choose){start(w,p,at,c,-1,ItemStack.EMPTY);return;}
        if(!canPick(w,p,at,c))return;
        var snapshot=new net.minecraft.inventory.SimpleInventory(27);
        for(int i=0;i<27;i++)snapshot.setStack(i,c.getStack(i).copy());
        if(snapshot.isEmpty()){actor.homeLine(p,"flint.chest_take.empty");return;}
        long expires=w.getTime()+400;
        p.openHandledScreen(new net.minecraft.screen.SimpleNamedScreenHandlerFactory(
            (id,inv,user)->new FlintChestPicker(id,inv,snapshot,
                ()->w.getTime()<expires&&canPick(w,p,at,c),
                slot->start(w,p,at,c,slot,Compat.copyWithCount(snapshot.getStack(slot),1))),
            Text.translatable("flint.chest_take.title")));
    }
    private boolean canPick(ServerWorld w,PlayerEntity p,BlockPos at,ChestBlockEntity expected){
        if(!FlintConstruction.local(w)||!p.isAlive()||p.isCreative()||p.isSpectator()||p.getWorld()!=w
            ||!actor.isAlive()||!actor.isOwner(p)||actor.getWorld()!=w||actor.squaredDistanceTo(p)>64
            ||active()||actor.hasJobOtherThanDeposit()||!Compat.reaches(p,at)
            ||chest(w,p,at)!=expected)return false;
        var hit=w.raycast(new RaycastContext(p.getEyePos(),Vec3d.ofCenter(at),
            RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,p));
        return hit.getBlockPos().equals(at);
    }
    private Path beside(ServerWorld w,BlockPos at){
        Path chosen=null;
        for(var d:new Direction[]{Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST}){
            var found=route(w,at.offset(d));
            var owner=actor.getOwner(); // Not on the owner's own feet while another side is free.
            if(found!=null&&chosen!=null&&owner!=null&&owner.getBoundingBox().intersects(new net.minecraft.util.math.Box(at.offset(d))))continue;
            if(found!=null&&(chosen==null||found.getLength()<chosen.getLength()))chosen=found;
        }
        return chosen;
    }
    /** Pushed away or half a step short: walk up again, a few times at most. */
    private boolean again(ServerWorld w){
        if(transferred||++tries>4)return false;
        if(reachAt>=0){reachAt=-1;actor.depositPose(null);}
        grace=w.getTime()+10;
        var center=Vec3d.ofCenter(target);
        if(actor.squaredDistanceTo(center)<5){ // The last half step is not worth a path.
            var spots=new java.util.ArrayList<BlockPos>();
            for(var d:Direction.Type.HORIZONTAL)if(FlintCover.footing(w,target.offset(d)))spots.add(target.offset(d));
            if(step.start(spots)){grace=w.getTime()+20;return true;}
        }
        var path=beside(w,target);
        return path!=null&&actor.getNavigation().startMovingAlong(path,.95);
    }
    private int tries;
    private final FlintStep step;
    private void start(ServerWorld w,PlayerEntity p,BlockPos at,ChestBlockEntity c,int slot,ItemStack sample){
        if(slot>=0){
            if(!canPick(w,p,at,c))return;
            if(!matches(c,slot,sample)){actor.homeLine(p,"flint.chest_take.changed");return;}
            if(!actor.bag().canStoreWhole(sample)){actor.homeLine(p,"flint.chest_take.full");return;}
        }
        var before=actor.getBlockPos();
        boolean nearby=actor.squaredDistanceTo(Vec3d.ofCenter(at))<2.8&&sees(w,at);
        Path chosen=beside(w,at);
        if(!nearby&&chosen==null){actor.homeLine(p,"flint.deposit.no_path");return;}
        wasSitting=actor.isSitting();actor.prepareFetch();
        if(!nearby&&!actor.getNavigation().startMovingAlong(chosen,.95)){
            actor.setSitting(wasSitting);actor.homeLine(p,"flint.deposit.no_path");return;
        }
        target=at.toImmutable();origin=before.toImmutable();identity=c;returning=false;movedItems=false;
        transferred=false;reachAt=-1;tries=0;step.reset();takeSample=sample;takeSlot=slot;
        timeout=w.getTime()+180;grace=w.getTime()+10;
        actor.homeLine(p,sample.isEmpty()?"flint.deposit.go":"flint.chest_take.go");
    }
    boolean stop(PlayerEntity p,String key){
        //#if SMOKE
        if(active()&&key!=null)FlintSmoke.say("deposit ends "+key+" at "+actor.getPos()+" chest "+target+" tries "+tries+" reach "+reachAt+" owner "+(p==null?null:p.getPos()));
        //#endif
        boolean had=active()||pending>0;
        clearPick();
        if(active()){
            actor.getNavigation().stop();actor.depositPose(null);actor.setSitting(wasSitting);
            reachAt=-1;transferred=false;takeSample=ItemStack.EMPTY;takeSlot=-1;
            target=null;origin=null;identity=null;returning=false;movedItems=false;
        }
        if(had&&p!=null&&key!=null)actor.homeLine(p,key);
        return had;
    }
    private void arrived(PlayerEntity p){
        boolean acknowledge=movedItems;
        stop(p,null);
        if(acknowledge)actor.nodAfterDeposit(p);
    }
    void clearPick(){pending=0;pickSlot=false;}
    void expire(long tick){if(pending!=0&&pending<=tick)clearPick();}
    void tick(ServerWorld w,PlayerEntity p){
        if(!active())return;
        long now=w.getTime();
        if(p==null||!p.isAlive()||!actor.isOwner(p)||p.isSpectator()||p.isCreative()||p.getWorld()!=w
            ||!FlintConstruction.local(w)||now>=timeout||actor.squaredDistanceTo(p)>144){
            stop(p,returning?null:"flint.deposit.cancel");return;
        }
        if(returning){
            if(actor.squaredDistanceTo(Vec3d.ofBottomCenter(origin))<1.2)arrived(p);
            else if(now>=grace&&actor.getNavigation().isIdle())stop(p,null);
            return;
        }
        if(chest(w,p,target)!=identity){stop(p,transferred?null:"flint.deposit.unavailable");return;}
        var center=Vec3d.ofCenter(target);
        actor.getLookControl().lookAt(center.x,center.y,center.z,40,35);
        boolean canReach=actor.isOnGround()&&actor.squaredDistanceTo(center)<2.8&&sees(w,target);
        if(reachAt>=0&&!canReach){if(!again(w))stop(p,transferred?null:"flint.deposit.cancel");return;}
        if(canReach){
            if(reachAt<0){
                actor.getNavigation().stop();
                if(takeSample.isEmpty()&&actor.bag().isEmpty()){stop(p,"flint.deposit.empty");return;}
                reachAt=now;
                actor.depositPose(target);
                return;
            }
            long elapsed=now-reachAt;
            if(!transferred&&elapsed>=REACH_TICKS){
                // Reached only after the deliberate pose and this tick's chest/reach revalidation.
                transferred=true;
                if(!takeSample.isEmpty()){
                    int result=takeOne(actor.bag(),identity,takeSlot,takeSample);
                    movedItems=result==1;
                    actor.homeLine(p,result==1?Text.translatable("flint.chest_take.done",takeSample.getName()):
                        Text.translatable(result<0?"flint.chest_take.full":"flint.chest_take.missing"));
                }else{
                    int moved=transfer(actor.bag(),identity);
                    if(moved>0){
                        movedItems=true;
                        actor.homeLine(p,Text.translatable(actor.bag().isEmpty()?"flint.deposit.done":"flint.deposit.partial",moved));
                    }else actor.homeLine(p,actor.bag().isEmpty()?"flint.deposit.empty":"flint.deposit.full");
                }
            }
            if(elapsed<POSE_TICKS)return;
            actor.depositPose(null);
            returning=true;actor.getNavigation().stop();
            if(actor.squaredDistanceTo(Vec3d.ofBottomCenter(origin))<1.2){arrived(p);return;}
            Path back=route(w,origin);
            if(back==null||!actor.getNavigation().startMovingAlong(back,.95)){stop(p,null);return;}
            grace=now+10;timeout=now+160;return;
        }
        if(!step.tick()&&now>=grace&&actor.getNavigation().isIdle()&&!again(w))stop(p,"flint.deposit.no_path");
    }
    private static boolean matches(ChestBlockEntity chest,int slot,ItemStack sample){
        if(slot<0||slot>=chest.size()||sample.isEmpty())return false;
        var stack=chest.getStack(slot);
        return !stack.isEmpty()&&Compat.sameStack(stack,sample);
    }
    // Commit on the authoritative tick, after revalidating the exact selected slot.
    private static int takeOne(FlintBag bag,ChestBlockEntity chest,int slot,ItemStack sample){
        if(!matches(chest,slot,sample))return 0;
        var source=chest.getStack(slot);
        var piece=Compat.copyWithCount(source,1);
        if(!bag.canStoreWhole(piece)||bag.store(piece)!=1)return -1;
        chest.setStack(slot,source.getCount()==1?ItemStack.EMPTY:Compat.copyWithCount(source,source.getCount()-1));
        chest.markDirty();bag.markDirty();
        return 1;
    }
    static int transfer(net.minecraft.inventory.Inventory bag,net.minecraft.inventory.Inventory chest){
        int moved=0;
        for(int i=0;i<bag.size();i++){
            var src=bag.getStack(i);
            if(src.isEmpty())continue;
            for(int pass=0;pass<2&&!src.isEmpty();pass++){
                for(int j=0;j<chest.size()&&!src.isEmpty();j++){
                    var dst=chest.getStack(j);
                    if(!chest.isValid(j,src))continue;
                    if(pass==0&&(dst.isEmpty()||!Compat.sameStack(src,dst)))continue;
                    if(pass==1&&!dst.isEmpty())continue;
                    int max=Math.min(chest.getMaxCountPerStack(),src.getMaxCount());
                    int n=Math.min(src.getCount(),max-dst.getCount());
                    if(n<=0)continue;
                    chest.setStack(j,Compat.copyWithCount(src,dst.getCount()+n));
                    src.decrement(n);moved+=n;
                }
            }
            if(src.isEmpty())bag.setStack(i,ItemStack.EMPTY);
        }
        if(moved>0){bag.markDirty();chest.markDirty();}
        return moved;
    }
}
