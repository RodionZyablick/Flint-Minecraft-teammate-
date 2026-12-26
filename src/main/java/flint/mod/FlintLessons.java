package flint.mod;
import flint.mod.learning.OreSkill;
import flint.mod.learning.OreSkill.Ore;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

final class FlintLessons {
    record Sample(BlockPos pos, Ore ore) {}
    private final FlintEntity flint;
    private OreSkill skill=new OreSkill();
    private final Set<OreSkill.Deposit> demonstrated=new HashSet<>();
    private BlockPos focus;
    private int focusFrames;
    private boolean reportedForFocus;
    FlintLessons(FlintEntity flint){this.flint=flint;}
    private OreSkill.Deposit key(World w, BlockPos p){
        return new OreSkill.Deposit(w.getRegistryKey().getValue().toString(),p.getX(),p.getY(),p.getZ());
    }
    private Ore type(World w,BlockPos p){
        var s=w.getBlockState(p);
        if(s.isOf(Blocks.IRON_ORE)||s.isOf(Blocks.DEEPSLATE_IRON_ORE))return Ore.IRON;
        if(s.isOf(Blocks.DIAMOND_ORE)||s.isOf(Blocks.DEEPSLATE_DIAMOND_ORE))return Ore.DIAMOND;
        return null;
    }
    private BlockHitResult checkView(World w, Vec3d end){
        return w.raycast(new RaycastContext(flint.getEyePos(),end,RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,flint));
    }
    Sample ownerPoints(World w, PlayerEntity owner){
        var target=owner.raycast(6,1,false);
        if(!(target instanceof BlockHitResult hit)||hit.getType()!=HitResult.Type.BLOCK)return null;
        BlockPos p=hit.getBlockPos();Ore ore=type(w,p);
        if(ore==null||flint.getEyePos().squaredDistanceTo(Vec3d.ofCenter(p))>64)return null;
        var sight=checkView(w,Vec3d.ofCenter(p));
        return sight.getType()==HitResult.Type.BLOCK&&sight.getBlockPos().equals(p)?new Sample(p,ore):null;
    }
    void noticeLesson(World w,PlayerEntity player,Sample sample,boolean urgent){
        if(urgent||sample==null||!player.isSneaking()){
            focus=null;focusFrames=0;reportedForFocus=false;return;
        }
        if(!sample.pos.equals(focus)){focus=sample.pos;focusFrames=0;reportedForFocus=false;}
        if(reportedForFocus||++focusFrames<2)return;
        reportedForFocus=true;
        var key=key(w,sample.pos);
        var p=skill.observe(new OreSkill.Observation(sample.ore,key,flint.getEyePos().squaredDistanceTo(Vec3d.ofCenter(sample.pos)),true,true));
        var oreName=Text.translatable("flint.lesson."+sample.ore.token());
        switch(p.outcome()){
            case ADVANCED -> {demonstrated.add(key);flint.homeLine(player,Text.translatable("flint.lesson.progress",oreName,p.samples()));}
            case LEARNED -> {demonstrated.add(key);flint.homeLine(player,Text.translatable("flint.lesson.learned",oreName));}
            case DUPLICATE -> flint.homeLine(player,Text.translatable("flint.lesson.duplicate",p.samples()));
            case ALREADY_LEARNED -> flint.homeLine(player,Text.translatable("flint.lesson.familiar",oreName));
            default -> {}
        }
        if((p.outcome()==OreSkill.Outcome.ADVANCED||p.outcome()==OreSkill.Outcome.LEARNED)&&w instanceof net.minecraft.server.world.ServerWorld server){
            flint.oreStudied(server,player,sample.pos);
        }
    }
    Sample newOreAhead(World w){
        if(!skill.learned(Ore.IRON)&&!skill.learned(Ore.DIAMOND))return null;
        Sample best=null;double nearest=36;
        Vec3d eye=flint.getEyePos(), forward=Vec3d.fromPolar(flint.getPitch(),flint.getHeadYaw());
        BlockPos center=BlockPos.ofFloored(eye);
        // Search only a small forward cone in already-loaded chunks. Each candidate must be
        // the first colliding block hit by Flint's own eye ray before it can affect behavior.
        var probe=new BlockPos.Mutable();
        for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++){
            probe.set(center.getX()+x,center.getY(),center.getZ()+z);
            if(!w.isChunkLoaded(probe))continue;
            for(int y=-3;y<=3;y++){
                probe.setY(center.getY()+y);
                Vec3d end=Vec3d.ofCenter(probe), delta=end.subtract(eye);
                double sq=delta.lengthSquared();
                double front=delta.dotProduct(forward);
                if(sq>=nearest||front<=0||front*front<.27*sq)continue;
                Ore ore=type(w,probe);
                if(ore==null||!skill.learned(ore))continue;
                var key=key(w,probe);
                if(demonstrated.contains(key))continue;
                var hit=checkView(w,end);
                if(hit.getType()!=HitResult.Type.BLOCK||!hit.getBlockPos().equals(probe)
                        ||w.getLightLevel(probe.offset(hit.getSide()))<4)continue;
                if(skill.mayRecognizeOnOwn(new OreSkill.Observation(ore,key,sq,true,false))){
                    nearest=sq;best=new Sample(probe.toImmutable(),ore);
                }
            }
        }
        return best;
    }
    void write(NbtCompound nbt){
        var state=skill.snapshot();
        if(state.studies().isEmpty())return;
        NbtCompound data=new NbtCompound();data.putInt("Version",state.version());NbtList rows=new NbtList();
        for(var v:state.studies()){
            NbtCompound c=new NbtCompound();c.putString("Ore",v.ore());c.putString("World",v.dimension());
            c.putInt("X",v.x());c.putInt("Y",v.y());c.putInt("Z",v.z());rows.add(c);
        }
        data.put("Studies",rows);nbt.put("FlintOreSkill",data);
    }
    void read(NbtCompound nbt){
        demonstrated.clear();skill=new OreSkill();
        NbtCompound data=nbt.getCompound("FlintOreSkill");var rows=data.getList("Studies",10);
        if(rows.size()>OreSkill.MAX_STUDIES)return;
        var studies=new ArrayList<OreSkill.Study>();
        for(int i=0;i<rows.size();i++){
            var c=rows.getCompound(i);
            if(c.contains("Ore",8)&&c.contains("World",8)&&c.contains("X",3)&&c.contains("Y",3)&&c.contains("Z",3))
                studies.add(new OreSkill.Study(c.getString("Ore"),c.getString("World"),c.getInt("X"),c.getInt("Y"),c.getInt("Z")));
        }
        skill=OreSkill.fromSnapshot(new OreSkill.Snapshot(data.getInt("Version"),studies));
        for(var v:skill.snapshot().studies())demonstrated.add(new OreSkill.Deposit(v.dimension(),v.x(),v.y(),v.z()));
    }
}
