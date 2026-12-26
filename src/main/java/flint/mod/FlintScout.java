package flint.mod;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.Comparator;

final class FlintScout {
    private static final int LEG_TICKS=145;
    private final FlintEntity flint;
    private enum Leg { OUT, LOOK, BACK }
    private Leg leg;
    private BlockPos base, goal;
    private boolean sat, recall;
    private long expires, lookUntil, nextLook;
    private Text sight;

    FlintScout(FlintEntity flint){this.flint=flint;}
    boolean active(){return leg!=null;}

    static boolean recallNear(PlayerEntity p,net.minecraft.world.World w,net.minecraft.util.Hand h){
        if(h!=net.minecraft.util.Hand.MAIN_HAND||!p.isAlive()||p.isSpectator()||!p.isSneaking()
            ||!p.getStackInHand(h).isOf(Items.SPYGLASS)||!(w instanceof ServerWorld s)
            ||!FlintConstruction.local(s))return false;
        var nearest=w.getEntitiesByClass(FlintEntity.class,p.getBoundingBox().expand(12),
            f->f.isAlive()&&f.isOwner(p)&&f.scouting()&&f.squaredDistanceTo(p)<=144)
            .stream().min(Comparator.comparingDouble(p::squaredDistanceTo));
        nearest.ifPresent(f->f.scoutRecall(s,p));
        return nearest.isPresent();
    }

    private static boolean safeAir(ServerWorld w,BlockPos p){
        BlockState s=w.getBlockState(p);
        return s.getFluidState().isEmpty()&&s.getCollisionShape(w,p).isEmpty()
            &&!s.isOf(Blocks.POWDER_SNOW)&&!s.isOf(Blocks.SWEET_BERRY_BUSH)
            &&!s.isOf(Blocks.NETHER_PORTAL)&&!s.isOf(Blocks.END_PORTAL)
            &&!s.isOf(Blocks.FIRE)&&!s.isOf(Blocks.SOUL_FIRE);
    }

    static boolean dry(ServerWorld w,BlockPos p){
        BlockPos under=p.down(), head=p.up();
        if(w.isOutOfHeightLimit(under)||w.isOutOfHeightLimit(head)||!w.isChunkLoaded(p)
            ||!w.getWorldBorder().contains(p))return false;
        var floor=w.getBlockState(under);
        return floor.getFluidState().isEmpty()&&!floor.isOf(Blocks.MAGMA_BLOCK)
            &&floor.isSideSolidFullSquare(w,under,Direction.UP)&&safeAir(w,p)&&safeAir(w,head);
    }

    private Path route(ServerWorld w,BlockPos to){
        if(!dry(w,to))return null;
        Path path=flint.getNavigation().findPathTo(to,0);
        if(path==null||!path.reachesTarget()||path.getLength()>16)return null;
        int lastY=flint.getBlockY();
        for(int i=0;i<path.getLength();i++){
            var node=path.getNode(i).getBlockPos();
            if(Math.abs(node.getY()-lastY)>1||!dry(w,node))return null;
            lastY=node.getY();
        }
        return path;
    }

    void request(ServerWorld w,PlayerEntity player){
        if(!FlintConstruction.local(w)||!flint.isOwner(player))return;
        if(active()){
            if(leg!=Leg.BACK){
                recall=true;sight=null;flint.homeLine(player,"flint.scout.recall");
                headBack(w,player);
            }
            return;
        }
        if(flint.gather().active()||flint.construction().active()||flint.midHop()||flint.isGuidingHome()||flint.fetching()){
            flint.homeLine(player,"flint.scout.busy");return;
        }
        if(!flint.isOnGround()||!dry(w,flint.getBlockPos())){
            flint.homeLine(player,"flint.scout.no_path");return;
        }
        BlockPos start=flint.getBlockPos();
        Direction forward=player.getHorizontalFacing();
        for(int distance:new int[]{6,5,4})for(int dy:new int[]{0,1,-1}){
            var point=start.offset(forward,distance).add(0,dy,0);
            if(player.squaredDistanceTo(Vec3d.ofBottomCenter(point))>100)continue;
            Path p=route(w,point);
            if(p==null)continue;
            sat=flint.isSitting();flint.prepareScout();
            if(!flint.getNavigation().startMovingAlong(p,.92)){
                flint.setSitting(sat);continue;
            }
            base=start;goal=point;leg=Leg.OUT;recall=false;sight=null;
            expires=w.getTime()+LEG_TICKS;nextLook=w.getTime()+10;
            flint.equipStack(EquipmentSlot.MAINHAND,new ItemStack(Items.SPYGLASS));
            flint.homeLine(player,"flint.scout.go");
            return;
        }
        flint.homeLine(player,"flint.scout.no_path");
    }

    private boolean at(BlockPos p){
        return flint.isOnGround()&&flint.getBlockPos().equals(p)
            &&flint.getPos().squaredDistanceTo(Vec3d.ofBottomCenter(p))<.9;
    }

    private void headBack(ServerWorld w,PlayerEntity owner){
        flint.getNavigation().stop();
        if(at(base)){arrive(owner);return;}
        Path back=route(w,base);
        if(back==null||!flint.getNavigation().startMovingAlong(back,.98)){
            finish(owner,Text.translatable("flint.scout.return_blocked"));return;
        }
        goal=base;leg=Leg.BACK;expires=w.getTime()+LEG_TICKS;
    }

    private void arrive(PlayerEntity p){
        var report=recall?Text.translatable("flint.scout.back")
            :sight==null?Text.translatable("flint.scout.clear"):sight;
        finish(p,report);
    }

    void abandon(){if(active())finish(null,null);}
    private void finish(PlayerEntity p,Text text){
        leg=null;base=null;goal=null;sight=null;
        flint.getNavigation().stop();flint.setSitting(sat);
        flint.equipStack(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        if(p!=null&&text!=null&&flint.squaredDistanceTo(p)<=196)p.sendMessage(text,false);
    }

    void abort(){if(active())finish(null,null);}

    void tick(ServerWorld w,PlayerEntity p){
        if(!active())return;
        if(p==null||!p.isAlive()||p.isSpectator()||p.getWorld()!=w||!FlintConstruction.local(w)){
            finish(null,null);return;
        }
        long now=w.getTime();
        if(leg==Leg.BACK){
            if(at(base))arrive(p);
            else if(now>=expires||!dry(w,base)||flint.getNavigation().isIdle())
                finish(p,Text.translatable("flint.scout.return_blocked"));
            return;
        }
        if(flint.squaredDistanceTo(p)>144){
            recall=true;headBack(w,p);return;
        }
        if(now>=nextLook){
            nextLook=now+10;
            var seen=w.getEntitiesByClass(HostileEntity.class,flint.getBoundingBox().expand(7),
                m->m.isAlive()&&flint.squaredDistanceTo(m)<=49&&flint.canSee(m))
                    .stream().min(Comparator.comparingDouble(flint::squaredDistanceTo));
            if(seen.isPresent()){
                sight=Text.translatable("flint.scout.threat",seen.get().getName());
                headBack(w,p);return;
            }
        }
        if(leg==Leg.OUT){
            if(at(goal)){
                flint.getNavigation().stop();leg=Leg.LOOK;lookUntil=now+24;
                flint.swingHand(net.minecraft.util.Hand.MAIN_HAND);
            }else if(now>=expires||!dry(w,goal)||flint.getNavigation().isIdle()){
                sight=Text.translatable("flint.scout.out_blocked");
                headBack(w,p);
            }
            return;
        }
        if(leg==Leg.LOOK&&now>=lookUntil){
            w.getEntitiesByClass(net.minecraft.entity.mob.MobEntity.class,flint.getBoundingBox().expand(6),
                m->(m instanceof VillagerEntity||m instanceof AnimalEntity&&!(m instanceof FlintEntity))
                    &&m.isAlive()&&flint.squaredDistanceTo(m)<=36&&flint.canSee(m))
                .stream().min(Comparator.comparingDouble(flint::squaredDistanceTo))
                .ifPresent(m->sight=Text.translatable("flint.scout.friendly",m.getName()));
            headBack(w,p);
        }
    }
}
