package flint.mod;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.enums.ChestType;
import net.minecraft.util.math.BlockPos;

/** Client-only use, on the client thread; weak identity, never a real inventory viewer. */
public final class FlintChestLid {
    private static final WeakHashMap<ChestBlockEntity,WeakReference<FlintEntity>> REACHING=new WeakHashMap<>();
    private FlintChestLid(){}

    static void sync(FlintEntity actor, BlockPos target){
        REACHING.values().removeIf(ref->ref.get()==null||ref.get()==actor);
        if(target!=null&&actor.getWorld().getBlockEntity(target) instanceof ChestBlockEntity chest
            &&accepts(chest))REACHING.put(chest,new WeakReference<>(actor));
    }

    private static boolean accepts(ChestBlockEntity chest){
        return !chest.isRemoved()&&chest.getCachedState().isOf(Blocks.CHEST)
            &&chest.getCachedState().get(ChestBlock.CHEST_TYPE)==ChestType.SINGLE;
    }

    public static float compose(ChestBlockEntity chest,float tickDelta,float vanilla){
        if(REACHING.isEmpty())return vanilla; // Called for every chest in view, every frame.
        var reference=REACHING.get(chest);
        if(reference==null)return vanilla;
        var actor=reference.get();
        if(actor==null||!actor.isAlive()||!accepts(chest)||chest.getWorld()!=actor.getWorld()
            ||!chest.getPos().equals(actor.depositTarget())){
            REACHING.remove(chest);
            return vanilla;
        }
        float phase=actor.depositPhase(actor.age+tickDelta);
        float lift=progress(phase);
        if(phase>=FlintDeposit.POSE_TICKS)REACHING.remove(chest);
        return Math.max(vanilla,lift);
    }

    static float progress(float phase){
        if(phase<=0f||phase>=FlintDeposit.POSE_TICKS)return 0f;
        return Math.min(1f,Math.min(phase/7f,(FlintDeposit.POSE_TICKS-phase)/7f));
    }
}
