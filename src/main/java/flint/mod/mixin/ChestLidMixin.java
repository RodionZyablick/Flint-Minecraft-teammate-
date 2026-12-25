package flint.mod.mixin;

import flint.mod.FlintChestLid;
import net.minecraft.block.entity.ChestBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChestBlockEntity.class)
abstract class ChestLidMixin {
    @Inject(method="getAnimationProgress(F)F",at=@At("RETURN"),cancellable=true)
    private void flint$visibleLid(float tickDelta,CallbackInfoReturnable<Float> result){
        float vanilla=result.getReturnValueF();
        float composed=FlintChestLid.compose((ChestBlockEntity)(Object)this,tickDelta,vanilla);
        if(composed>vanilla)result.setReturnValue(composed);
    }
}
