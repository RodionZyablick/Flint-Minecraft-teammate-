package flint.mod;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** Tells a grown tree from logs somebody has built with. */
final class FlintTree {
    static final int MAX_LOGS=48, MAX_HEIGHT=9, SPREAD=4, MIN_LEAVES=4;
    private static final Map<Block,Block> SAPLINGS=new java.util.HashMap<>(Map.of(Blocks.OAK_LOG,Blocks.OAK_SAPLING,Blocks.BIRCH_LOG,Blocks.BIRCH_SAPLING,
        Blocks.SPRUCE_LOG,Blocks.SPRUCE_SAPLING,Blocks.JUNGLE_LOG,Blocks.JUNGLE_SAPLING,
        Blocks.ACACIA_LOG,Blocks.ACACIA_SAPLING));
    static {
        //#if MC>=1.19.4
        SAPLINGS.put(Blocks.CHERRY_LOG,Blocks.CHERRY_SAPLING);
        //#endif
    }
    private FlintTree(){}
    static Block sapling(Block log){return SAPLINGS.get(log);}

    /** Every log of the tree from the ground up, or empty for buildings and for trees too big to finish. */
    static List<BlockPos> of(ServerWorld w,BlockPos from){
        Block log=w.getBlockState(from).getBlock();
        var logs=new HashSet<BlockPos>();
        var leaves=new HashSet<BlockPos>();
        var queue=new ArrayDeque<BlockPos>();
        logs.add(from.toImmutable());queue.add(from.toImmutable());
        while(!queue.isEmpty()){
            BlockPos at=queue.poll();
            for(var p:BlockPos.iterate(at.add(-1,-1,-1),at.add(1,1,1))){
                if(!w.isChunkLoaded(p))return List.of();
                var state=w.getBlockState(p);
                if(state.contains(LeavesBlock.PERSISTENT)&&!state.get(LeavesBlock.PERSISTENT))leaves.add(p.toImmutable());
                if(!state.isOf(log)||logs.contains(p))continue;
                if(Math.abs(p.getX()-from.getX())>SPREAD||Math.abs(p.getZ()-from.getZ())>SPREAD||logs.size()>=MAX_LOGS)return List.of();
                var next=p.toImmutable();
                logs.add(next);queue.add(next);
            }
        }
        int low=logs.stream().mapToInt(BlockPos::getY).min().orElseThrow();
        int high=logs.stream().mapToInt(BlockPos::getY).max().orElseThrow();
        boolean rooted=logs.stream().anyMatch(p->p.getY()==low&&w.getBlockState(p.down()).isIn(BlockTags.DIRT));
        if(leaves.size()<MIN_LEAVES||!rooted||high-low>=MAX_HEIGHT)return List.of();
        return logs.stream().sorted(Comparator.<BlockPos>comparingInt(BlockPos::getY)
            .thenComparingDouble(p->p.getSquaredDistance(from))).toList();
    }
}
