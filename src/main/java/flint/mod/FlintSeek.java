package flint.mod;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/** Looks around once on request. Only what the companion or its owner can really see counts: no x-ray. */
final class FlintSeek {
    private static final int FLAT=12, HEIGHT=6;
    private FlintSeek(){}

    static void ore(ServerWorld w,PlayerEntity owner,FlintEntity flint,Item wanted){
        // Something it can take right now beats something closer that can only be looked at.
        BlockPos seen=nearest(w,owner,flint,flint,p->FlintSpeech.wanted(w.getBlockState(p),wanted)&&flint.gather().canMine(w,owner,p));
        if(seen==null)seen=nearest(w,owner,flint,flint,p->FlintSpeech.wanted(w.getBlockState(p),wanted));
        if(seen==null){flint.homeLine(owner,"flint.seek.no_ore");return;}
        if(flint.gather().canMine(w,owner,seen)){flint.gather().startCoal(w,owner,seen);return;}
        Vec3d at=Vec3d.ofCenter(seen);
        flint.getLookControl().lookAt(at.x,at.y,at.z,45,45);
        w.spawnParticles(ParticleTypes.HAPPY_VILLAGER,at.x,at.y,at.z,16,.45,.45,.45,0);
        flint.homeLine(owner,Text.translatable("flint.seek.ore",w.getBlockState(seen).getBlock().getName(),
            (int)Math.round(Math.sqrt(owner.getEyePos().squaredDistanceTo(at))),Text.translatable("flint.seek."+side(owner,at))));
    }

    static void tree(ServerWorld w,PlayerEntity owner,FlintEntity flint){
        BlockPos seen=nearest(w,owner,flint,owner,p->w.getBlockState(p).isIn(BlockTags.LOGS)
            &&owner.squaredDistanceTo(Vec3d.ofCenter(p))<=81&&lowEnough(w,p));
        if(seen==null)flint.homeLine(owner,"flint.seek.no_tree");
        else flint.gather().start(w,owner,seen);
    }

    private static boolean lowEnough(ServerWorld w,BlockPos p){
        var logs=FlintTree.of(w,p);
        return !logs.isEmpty()&&p.getY()<=logs.getFirst().getY()+1;
    }

    static String side(PlayerEntity owner,Vec3d at){
        Vec3d to=at.subtract(owner.getEyePos());
        double flat=Math.hypot(to.x,to.z);
        if(Math.abs(to.y)>flat)return to.y>0?"above":"below";
        double yaw=Math.toRadians(owner.getYaw());
        double ahead=-Math.sin(yaw)*to.x+Math.cos(yaw)*to.z, right=-Math.cos(yaw)*to.x-Math.sin(yaw)*to.z;
        return Math.abs(ahead)>=Math.abs(right)?ahead>0?"ahead":"behind":right>0?"right":"left";
    }

    private static BlockPos nearest(ServerWorld w,PlayerEntity owner,FlintEntity flint,net.minecraft.entity.LivingEntity from,java.util.function.Predicate<BlockPos> fits){
        BlockPos best=null;
        double nearest=Double.MAX_VALUE;
        for(var p:BlockPos.iterateOutwards(from.getBlockPos(),FLAT,HEIGHT,FLAT)){
            double d=from.getEyePos().squaredDistanceTo(Vec3d.ofCenter(p));
            if(d>=nearest||!w.isChunkLoaded(p)||w.getBlockState(p).isAir()||!fits.test(p)
                ||!sees(w,flint,p)&&!sees(w,owner,p))continue;
            best=p.toImmutable();nearest=d;
        }
        return best;
    }
    private static boolean sees(ServerWorld w,net.minecraft.entity.LivingEntity who,BlockPos p){
        // Aim at each face: the centre of an ore in a corner is often hidden while its side is in plain view.
        for(var d:net.minecraft.util.math.Direction.values()){
            if(w.getBlockState(p.offset(d)).isOpaqueFullCube(w,p.offset(d)))continue;
            Vec3d face=Vec3d.ofCenter(p).add(Vec3d.of(d.getVector()).multiply(.49));
            var hit=w.raycast(new RaycastContext(who.getEyePos(),face,RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,who));
            if(hit.getType()==HitResult.Type.MISS||hit.getBlockPos().equals(p))return true;
        }
        return false;
    }
}
