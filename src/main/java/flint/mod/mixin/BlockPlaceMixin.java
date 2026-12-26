package flint.mod.mixin;

import flint.mod.FlintMod;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.util.ActionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets Flint see what his owner builds. No loader has a common "block placed" event for this. */
@Mixin(BlockItem.class)
abstract class BlockPlaceMixin {
    @Inject(method="place(Lnet/minecraft/item/ItemPlacementContext;)Lnet/minecraft/util/ActionResult;",at=@At("RETURN"))
    private void flint$watch(ItemPlacementContext context,CallbackInfoReturnable<ActionResult> result){
        if(result.getReturnValue().isAccepted())FlintMod.placed(context.getWorld(),context.getPlayer(),context.getBlockPos());
    }
}
