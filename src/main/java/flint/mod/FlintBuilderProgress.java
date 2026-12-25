package flint.mod;

import flint.mod.learning.FlintSkillTree;
import flint.mod.learning.FlintSkillTree.*;
import java.util.ArrayList;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

final class FlintBuilderProgress {
    private static final String KEY="FlintSkills";
    private FlintSkillTree tree=new FlintSkillTree();

    void sync(FlintEntity flint){
        flint.syncBuilder(tree.progress(Track.BUILDER).xp(),tree.selected()==Track.BUILDER);
        flint.syncFarmer(tree.progress(Track.FARMER).xp(),tree.selected()==Track.FARMER);
        flint.syncMiner(tree.progress(Track.MINER).xp(),tree.selected()==Track.MINER);
    }

    void selectTrack(FlintEntity flint,PlayerEntity p,Track track){
        if(p.isCreative()||flint.construction().active())return;
        tree.select(tree.selected()==track?Track.NONE:track,true);
        sync(flint);
    }

    void notebook(FlintEntity flint,ServerWorld w,PlayerEntity p){
        if(!FlintConstruction.local(w)||!flint.isOwner(p))return;
        if(p.isSneaking()&&!p.isCreative()&&!flint.construction().active()){
            var track=p.getOffHandStack().isOf(net.minecraft.item.Items.WHEAT_SEEDS)?Track.FARMER:Track.BUILDER;
            tree.select(tree.selected()==track?Track.NONE:track,true);
            sync(flint);
        }
        if(p.getOffHandStack().isOf(net.minecraft.item.Items.WHEAT_SEEDS)){
            flint.homeLine(p,Text.translatable("flint.farm.status",
                Text.translatable(tree.selected()==Track.FARMER?"flint.skills.on":"flint.skills.off"),
                tree.progress(Track.FARMER).xp(),FlintSkillTree.MAX_XP));
            return;
        }
        flint.homeLine(p,Text.translatable("flint.skills.status",
            Text.translatable(tree.selected()==Track.BUILDER?"flint.skills.on":"flint.skills.off"),
            tree.progress(Track.BUILDER).xp(),FlintSkillTree.MAX_XP));
    }

    void fence(FlintEntity flint,ServerWorld w,PlayerEntity p,BlockPos pos){
        if(!FlintConstruction.local(w)||!flint.isOwner(p)||p.isCreative())return;
        var result=tree.credit(new Evidence(Fact.SMALL_BUILD,
            new Anchor(w.getRegistryKey().getValue().toString(),pos.getX(),pos.getY(),pos.getZ()),true,true));
        if(result.gained()>0){
            sync(flint);
            flint.homeLine(p,Text.translatable("flint.fence.xp",result.gained(),result.progress().xp(),FlintSkillTree.MAX_XP));
        }else if(result.outcome()==Outcome.DUPLICATE){
            p.sendMessage(Text.translatable("flint.skills.duplicate"),false);
        }
    }

    /** A pattern continued to its end counts like any other small build, once per place. */
    void rhythm(FlintEntity flint,ServerWorld w,PlayerEntity p,BlockPos pos){
        if(!FlintConstruction.local(w)||!flint.isOwner(p)||p.isCreative())return;
        var result=tree.credit(new Evidence(Fact.SMALL_BUILD,
            new Anchor(w.getRegistryKey().getValue().toString(),pos.getX(),pos.getY(),pos.getZ()),true,true));
        if(result.gained()<=0)return;
        sync(flint);
        p.sendMessage(Text.translatable("flint.rhythm.xp",result.gained(),result.progress().xp(),FlintSkillTree.MAX_XP),false);
    }

    void crop(FlintEntity flint,ServerWorld w,PlayerEntity p,BlockPos pos){
        if(!FlintConstruction.local(w)||!flint.isOwner(p)||p.isCreative())return;
        var result=tree.credit(new Evidence(Fact.HARVEST_AND_REPLANT,
            new Anchor(w.getRegistryKey().getValue().toString(),pos.getX(),pos.getY(),pos.getZ()),true,true));
        if(result.gained()>0){
            sync(flint);
            flint.homeLine(p,Text.translatable("flint.farm.xp",result.gained(),result.progress().xp(),FlintSkillTree.MAX_XP));
        }
    }

    /** A demonstrated iron/diamond deposit or one ore block mined by Flint himself. */
    void ore(FlintEntity flint,ServerWorld w,PlayerEntity p,BlockPos pos,boolean harvested){
        if(!FlintConstruction.local(w)||!flint.isOwner(p)||p.isCreative())return;
        int before=tree.progress(Track.MINER).xp();
        var result=tree.credit(new Evidence(harvested?Fact.ORE_HARVEST:Fact.ORE_STUDY,
            new Anchor(w.getRegistryKey().getValue().toString(),pos.getX(),pos.getY(),pos.getZ()),true,true));
        if(result.gained()<=0)return;
        sync(flint);
        int xp=result.progress().xp();
        flint.homeLine(p,Text.translatable("flint.mine.xp",result.gained(),xp,FlintSkillTree.MAX_XP));
        if(before<FlintEntity.IRON_XP&&xp>=FlintEntity.IRON_XP)p.sendMessage(Text.translatable("flint.mine.iron_unlocked"),false);
    }

    void write(NbtCompound nbt){
        Snapshot snapshot=tree.snapshot();
        NbtCompound book=new NbtCompound();
        book.putInt("Version",snapshot.version());book.putString("Selection",snapshot.selection());
        NbtList entries=new NbtList();
        for(Claim claim:snapshot.claims()){
            NbtCompound row=new NbtCompound();
            row.putString("Fact",claim.fact());row.putString("World",claim.dimension());
            row.putInt("X",claim.x());row.putInt("Y",claim.y());row.putInt("Z",claim.z());
            entries.add(row);
        }
        book.put("Claims",entries);nbt.put(KEY,book);
    }

    void read(NbtCompound nbt){
        var book=nbt.getCompound(KEY);var entries=book.getList("Claims",10);
        if(entries.size()>FlintSkillTree.MAX_CLAIMS){tree=new FlintSkillTree();return;}
        var claims=new ArrayList<Claim>();
        for(int i=0;i<entries.size();i++){
            var row=entries.getCompound(i);
            if(row.contains("X",3)&&row.contains("Y",3)&&row.contains("Z",3)){
                claims.add(new Claim(row.getString("Fact"),row.getString("World"),
                    row.getInt("X"),row.getInt("Y"),row.getInt("Z")));
            }
        }
        tree=FlintSkillTree.fromSnapshot(new Snapshot(book.getInt("Version"),book.getString("Selection"),claims));
    }
}
