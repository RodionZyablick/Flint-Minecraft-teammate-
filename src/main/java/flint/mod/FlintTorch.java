package flint.mod;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.RaycastContext;

/** Explicit, single-torch action. Neither follows the player nor stores repeat permission. */
final class FlintTorch {
    private FlintTorch(){}
    enum Result {
        LIT("flint.torch.done"), BRIGHT("flint.torch.bright"),
        NO_TORCH("flint.torch.no_torch"), NO_SPOT("flint.torch.no_spot");
        final String line;
        Result(String line){this.line=line;}
    }
    static void place(ServerWorld w,PlayerEntity owner,FlintEntity flint){
        flint.homeLine(owner,tryPlace(w,owner,flint).line);
    }
    static Result tryPlace(ServerWorld w,PlayerEntity owner,FlintEntity flint){
        if(owner.isCreative()||!owner.getAbilities().allowModifyWorld||!owner.isOnGround()
            ||!flint.isOnGround()||!w.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)){
            return Result.NO_SPOT;
        }
        if(w.getLightLevel(owner.getBlockPos())>7)return Result.BRIGHT;
        var torch=Blocks.TORCH.getDefaultState();
        BlockPos feet=owner.getBlockPos();
        Direction facing=owner.getHorizontalFacing();
        FlintBag plan=null;
        // Side spaces first, allowing use in a one-block corridor via the forward option.
        for(Direction dir:new Direction[]{facing.rotateYClockwise(),facing.rotateYCounterclockwise(),facing,facing.getOpposite()}){
            BlockPos pos=feet.offset(dir);
            if(!w.isChunkLoaded(pos)||!w.getWorldBorder().contains(pos)||!w.canPlayerModifyAt(owner,pos)
                ||!owner.canInteractWithBlockAt(pos,0)||!w.isAir(pos)||!w.isAir(pos.up())||!FlintCover.footing(w,pos)
                ||w.getLightLevel(pos)>7||w.hasRain(pos)||!torch.canPlaceAt(w,pos)
                ||flint.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos))>9
                ||!w.getOtherEntities(null,new Box(pos),e->e.isAlive()&&!e.isSpectator()).isEmpty())continue;
            var hit=w.raycast(new RaycastContext(flint.getEyePos(),Vec3d.ofCenter(pos),
                RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.ANY,flint));
            if(hit.getType()!=HitResult.Type.MISS)continue;
            if(plan==null){plan=flint.bag().planOneTorch(w);}
            if(plan==null)return Result.NO_TORCH;
            if(!w.setBlockState(pos,torch,Block.NOTIFY_ALL)||!w.getBlockState(pos).isOf(Blocks.TORCH))continue;
            flint.bag().finishTorchPlacement(plan);
            flint.getLookControl().lookAt(pos.getX()+.5,pos.getY()+.2,pos.getZ()+.5,45,42);
            flint.swingHand(Hand.MAIN_HAND);
            return Result.LIT;
        }
        return Result.NO_SPOT;
    }
}
