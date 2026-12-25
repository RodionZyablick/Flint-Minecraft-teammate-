package flint.mod;

import java.util.function.Consumer;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/** Intentional owner item displays and silent shared attention. No inventory or movement side effects. */
final class FlintContext {
    @FunctionalInterface
    interface Expression {
        void show(FlintMind.Eye eye,int duration);
    }

    enum Kind {
        FLOWER("flint.context.flower",FlintMind.Eye.TENDER),
        FOOD("flint.context.food",FlintMind.Eye.CURIOUS),
        TOOL("flint.context.tool",FlintMind.Eye.ALERT);

        final String key;
        final FlintMind.Eye eye;

        Kind(String key,FlintMind.Eye eye) {
            this.key=key;
            this.eye=eye;
        }
    }

    private long nextShow;

    static Kind kind(ItemStack shown) {
        if(shown.isEmpty())return null;
        if(shown.isIn(ItemTags.FLOWERS))return Kind.FLOWER;
        //#if MC>=1.20.5
        if(shown.contains(net.minecraft.component.DataComponentTypes.FOOD))return Kind.FOOD;
        if(shown.contains(net.minecraft.component.DataComponentTypes.TOOL))return Kind.TOOL;
        //#else
        if(shown.isFood())return Kind.FOOD;
        if(shown.getItem() instanceof net.minecraft.item.ToolItem)return Kind.TOOL;
        //#endif
        return null;
    }

    /** Caller has already given active jobs and specialized items priority. */
    boolean show(PlayerEntity owner,FlintEntity flint,boolean quiet,Expression expression,Consumer<String> line) {
        if(!owner.isSneaking()||!owner.isAlive()||owner.isSpectator()||!flint.isOwner(owner)||
            flint.squaredDistanceTo(owner)>16||!flint.canSee(owner))return false;
        Kind kind=kind(owner.getMainHandStack());
        if(kind==null)return false;

        long now=flint.getWorld().getTime();
        // A repeat click remains a show, not an accidental sit/follow command.
        if(now<nextShow)return true;
        nextShow=now+44;
        expression.show(kind.eye,42);
        flint.getLookControl().lookAt(owner,36,28);
        if(!quiet)line.accept(kind.key);
        return true;
    }

    /** Shared attention lasts only while zooming; simply holding a spyglass isn't enough. */
    boolean shareSpyglass(PlayerEntity owner,FlintEntity flint) {
        if(!owner.isAlive()||owner.isSpectator()||!flint.isOwner(owner)||owner.getWorld()!=flint.getWorld()||
            !owner.isUsingItem()||!owner.getActiveItem().isOf(Items.SPYGLASS)||owner.getItemUseTime()<4||
            flint.squaredDistanceTo(owner)>36||!flint.canSee(owner))return false;

        Vec3d from=owner.getEyePos();
        Vec3d end=from.add(owner.getRotationVec(1f).multiply(18));
        Vec3d target=flint.getWorld().raycast(new RaycastContext(from,end,RaycastContext.ShapeType.COLLIDER,
            RaycastContext.FluidHandling.NONE,owner)).getPos();
        // Don't invite the head to snap down to a block at either character's feet.
        if(target.squaredDistanceTo(from)<4||target.squaredDistanceTo(flint.getEyePos())<4)return false;

        // Flint can be next to a wall the player can see around. Respect his own line of sight as well.
        Vec3d visible=flint.getWorld().raycast(new RaycastContext(flint.getEyePos(),target,
            RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,flint)).getPos();
        if(visible.squaredDistanceTo(flint.getEyePos())<4)return false;
        flint.getLookControl().lookAt(visible.x,visible.y,visible.z,24,22);
        return true;
    }
}
