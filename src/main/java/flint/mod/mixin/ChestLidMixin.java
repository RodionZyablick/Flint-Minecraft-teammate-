package flint.mod.mixin;

import flint.mod.FlintChestLid;
import net.minecraft.block.entity.ChestBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChestBlockEntity.class)
abstract class ChestLidMixin {
    // Cosmetic only: if another mod replaces this method, the lid just does not move.
    // Exact Fabric intermediary descriptor for LidOpenable#getAnimationProgress(float).
    // This lightweight build doesn't run a Mixin annotation processor/refmap generator.
    @Inject(method="method_11274(F)F",at=@At("RETURN"),cancellable=true,remap=false,require=0)
    private void flint$visibleLid(float tickDelta,CallbackInfoReturnable<Float> result){
        float vanilla=result.getReturnValueF();
        float composed=FlintChestLid.compose((ChestBlockEntity)(Object)this,tickDelta,vanilla);
        if(composed>vanilla)result.setReturnValue(composed);
    }
}
