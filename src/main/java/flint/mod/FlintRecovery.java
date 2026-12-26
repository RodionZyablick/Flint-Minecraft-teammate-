package flint.mod;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ItemStackParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;

/** Heals between fights: slowly by itself, faster with ordinary food from the bag. */
final class FlintRecovery {
    static final int CALM_TICKS=100, REST_PERIOD=80, MEAL_PERIOD=40;
    private final FlintEntity flint;
    private long hurtAt=Long.MIN_VALUE/2, nextRest, nextMeal, nextLine;

    FlintRecovery(FlintEntity flint){this.flint=flint;}
    void hurt(long now){hurtAt=now;}

    void tick(ServerWorld w,PlayerEntity owner){
        float missing=flint.getMaxHealth()-flint.getHealth();
        long now=w.getTime();
        if(missing<=0||!flint.isAlive()||now-hurtAt<CALM_TICKS)return;
        // The bag is being edited while its screen is open; do not eat from under the cursor.
        boolean bagOpen=owner!=null&&owner.currentScreenHandler instanceof FlintLoadoutHandler;
        if(!bagOpen&&now>=nextMeal&&eat(w,owner,missing,now)){nextMeal=now+MEAL_PERIOD;return;}
        if(now>=nextRest){nextRest=now+REST_PERIOD;flint.heal(1);}
    }

    private boolean eat(ServerWorld w,PlayerEntity owner,float missing,long now){
        int best=-1,bestValue=0;
        for(int i=0;i<flint.bag().size();i++){
            int value=Compat.nutrition(flint.bag().getStack(i));
            // Never waste a big meal on a scratch.
            if(value>bestValue&&value<=missing){best=i;bestValue=value;}
        }
        if(best<0)return false;
        ItemStack stack=flint.bag().getStack(best);
        ItemStack bite=Compat.copyWithCount(stack,1);
        stack.decrement(1);
        flint.bag().markDirty();
        flint.heal(bestValue);
        flint.playSound(SoundEvents.ENTITY_GENERIC_EAT,.7f,1.05f);
        w.spawnParticles(new ItemStackParticleEffect(ParticleTypes.ITEM,bite),
            flint.getX(),flint.getEyeY()-.15,flint.getZ(),6,.12,.08,.12,.03);
        if(owner!=null&&now>=nextLine&&flint.squaredDistanceTo(owner)<=144){
            nextLine=now+600;
            flint.homeLine(owner,Text.translatable("flint.recovery.ate",bite.getName()));
        }
        return true;
    }
}
