package flint.mod;

import java.util.EnumMap;
import java.util.Locale;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.MobEntity;
import flint.mod.learning.OreSkill;

final class FlintChatter {
    enum Topic {
        DIAMOND, IRON, COW, PIG, SHEEP, CHICKEN, RABBIT, GOAT, FOX, FROG,
        VILLAGER, HORSE, DONKEY, TURTLE, LLAMA, PANDA, CAMEL, ARMADILLO;
        String line(int index){return "flint.chatter."+name().toLowerCase(Locale.ROOT)+"."+index;}
    }
    static final int VARIANTS=5;
    private final EnumMap<Topic,Integer> next=new EnumMap<>(Topic.class);
    String take(Topic t){
        int i=next.getOrDefault(t,0);
        next.put(t,(i+1)%VARIANTS);
        return t.line(i);
    }
    static Topic ore(OreSkill.Ore ore){return ore==OreSkill.Ore.DIAMOND?Topic.DIAMOND:Topic.IRON;}
    static Topic animal(MobEntity mob){
        var type=mob.getType();
        if(type==EntityType.COW)return Topic.COW;
        if(type==EntityType.PIG)return Topic.PIG;
        if(type==EntityType.SHEEP)return Topic.SHEEP;
        if(type==EntityType.CHICKEN)return Topic.CHICKEN;
        if(type==EntityType.RABBIT)return Topic.RABBIT;
        if(type==EntityType.GOAT)return Topic.GOAT;
        if(type==EntityType.FOX)return Topic.FOX;
        if(type==EntityType.FROG)return Topic.FROG;
        if(type==EntityType.HORSE)return Topic.HORSE;
        if(type==EntityType.DONKEY)return Topic.DONKEY;
        if(type==EntityType.TURTLE)return Topic.TURTLE;
        if(type==EntityType.LLAMA)return Topic.LLAMA;
        if(type==EntityType.PANDA)return Topic.PANDA;
        //#if MC>=1.19.3
        if(type==EntityType.CAMEL)return Topic.CAMEL;
        //#endif
        //#if MC>=1.20.5
        if(type==EntityType.ARMADILLO)return Topic.ARMADILLO;
        //#endif
        return null;
    }
}
