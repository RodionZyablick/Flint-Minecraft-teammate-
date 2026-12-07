package flint.mod;

import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;

/** Notices an unfinished hunger spell; offers a real item without transferring it. */
final class FlintSnack {
    private static final Item[] FOOD={Items.BREAD,Items.BAKED_POTATO,Items.CARROT,Items.APPLE};
    private final FlintEntity flint;
    private boolean offered;
    private long nextCheck,nextOffer;
    private int variant;

    FlintSnack(FlintEntity flint){this.flint=flint;}

    void observe(PlayerEntity player){
        if(player!=null&&player.isAlive()&&player.getHungerManager().getFoodLevel()>=16)offered=false;
    }

    boolean offer(ServerWorld world,PlayerEntity p){
        if(offered||p.isCreative()||p.isSpectator()||p.isSprinting()||p.isUsingItem()
            ||!FlintConstruction.local(world)||!flint.isOnGround()||flint.age<80
            ||!p.getMainHandStack().isEmpty()||!p.getOffHandStack().isEmpty()
            ||p.getHungerManager().getFoodLevel()>9||!flint.commandAccess(p))return false;
        long now=world.getTime();
        if(now<nextCheck||now<nextOffer)return false;
        nextCheck=now+12;
        if(!flint.canSee(p))return false;
        var toFlint=flint.getPos().add(0,1.05,0).subtract(p.getEyePos()).normalize();
        if(p.getRotationVec(1).dotProduct(toFlint)<.92)return false;
        Item food=null;
        for(Item choice:FOOD)if(flint.bag().count(choice)>0){food=choice;break;}
        if(food==null||!world.getEntitiesByClass(HostileEntity.class,flint.getBoundingBox().expand(7),
            e->e.isAlive()&&flint.squaredDistanceTo(e)<=49&&(flint.canSee(e)||p.canSee(e))).isEmpty())return false;
        offered=true;nextOffer=now+1200;
        flint.offerSnack(p,Text.translatable("flint.snack.offer_"+Math.floorMod(variant++,2),food.getName()));
        return true;
    }

    void write(NbtCompound nbt){if(offered)nbt.putBoolean("FlintSnackOffered",true);}
    void read(NbtCompound nbt){offered=nbt.getBoolean("FlintSnackOffered");}
}
