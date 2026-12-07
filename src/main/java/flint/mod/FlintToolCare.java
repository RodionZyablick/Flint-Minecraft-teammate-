package flint.mod;

import net.minecraft.item.ItemStack;
import net.minecraft.item.PickaxeItem;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.entity.player.PlayerEntity;

/** A held pickaxe can draw attention; no inspection of reserve slots, repairs or item moves. */
final class FlintToolCare {
    private final FlintEntity flint;
    private final Gate gate=new Gate();
    private long nextLine;
    private int variant;
    FlintToolCare(FlintEntity flint){this.flint=flint;}

    static boolean worn(int cap,int damage){
        int left=cap-damage;
        return cap>0&&damage>0&&left>0&&left<=8&&left*10L<=cap;
    }

    static final class Gate{
        private Object item;
        private int slot;
        private long since,last=-100;
        boolean stable(long tick,Object candidate,int currentSlot){
            boolean continuous=tick==last+1;
            last=tick;
            if(candidate==null||item!=candidate||currentSlot!=slot||!continuous){
                item=candidate;slot=currentSlot;since=tick;
            }
            return candidate!=null&&tick-since>=14;
        }
    }

    String consider(ServerWorld w,PlayerEntity owner,boolean free){
        long now=w.getTime();
        if(now<nextLine)return null;
        ItemStack stack=owner.getMainHandStack();
        boolean valid=free&&FlintConstruction.local(w)
            &&flint.squaredDistanceTo(owner)<=16&&!owner.isCreative()&&!owner.isSleeping()
            &&!owner.isSprinting()&&!owner.isUsingItem()&&flint.canSee(owner)
            &&stack.getItem() instanceof PickaxeItem&&stack.isDamageable()
            &&worn(stack.getMaxDamage(),stack.getDamage());
        if(!gate.stable(now,valid?stack:null,owner.getInventory().selectedSlot))return null;
        nextLine=now+1000;
        return "flint.toolcare.warn_"+Math.floorMod(variant++,2);
    }
}
