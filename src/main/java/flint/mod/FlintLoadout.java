package flint.mod;

import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventories;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.collection.DefaultedList;

/** One owner-facing view: vanilla worn armor/shield, a weapon reserve, and the original nine cargo slots. */
final class FlintLoadout implements Inventory {
    // Keep MAINHAND free for the temporary non-owned props used by construction and scouting.
    private static final EquipmentSlot[] WORN={EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    private final FlintEntity flint;
    private final DefaultedList<ItemStack> weapon=DefaultedList.ofSize(1,ItemStack.EMPTY);
    FlintLoadout(FlintEntity flint){this.flint=flint;}
    static void configureDrops(FlintEntity entity){
        for(var slot:WORN)entity.setEquipmentDropChance(slot,0f);
        entity.setEquipmentDropChance(EquipmentSlot.OFFHAND,0f);
    }
    @Override public int size(){return 18;}
    @Override public boolean isEmpty(){
        for(int i=0;i<size();i++)if(!getStack(i).isEmpty())return false;
        return true;
    }
    @Override public ItemStack getStack(int i){
        if(i>=9)return flint.bag().getStack(i-9);
        if(i<4)return flint.getEquippedStack(WORN[i]);
        if(i==4)return weapon.getFirst();
        if(i==5)return flint.getOffHandStack();
        return ItemStack.EMPTY;
    }
    @Override public ItemStack removeStack(int i,int count){
        if(i>=9)return flint.bag().removeStack(i-9,count);
        return count>0?removeStack(i):ItemStack.EMPTY;
    }
    @Override public ItemStack removeStack(int i){
        if(i>=9)return flint.bag().removeStack(i-9);
        var old=getStack(i);
        if(!old.isEmpty())setStack(i,ItemStack.EMPTY);
        return old;
    }
    @Override public void setStack(int i,ItemStack stack){
        if(i>=9){flint.bag().setStack(i-9,stack);return;}
        if(!stack.isEmpty()&&(stack.getCount()!=1||!accepts(i,stack)))return;
        if(i<4)flint.equipStack(WORN[i],stack);
        else if(i==4)weapon.set(0,stack);
        else if(i==5)flint.equipStack(EquipmentSlot.OFFHAND,stack);
    }
    boolean accepts(int i,ItemStack stack){
        if(i>=9)return true;
        if(i<4)return stack.getItem() instanceof ArmorItem armor&&armor.getSlotType()==WORN[i];
        var item=stack.getItem();
        if(i==4)return item instanceof SwordItem||item instanceof AxeItem||item instanceof BowItem||item instanceof CrossbowItem||item instanceof TridentItem;
        return i==5&&item instanceof ShieldItem;
    }
    @Override public void markDirty(){flint.bag().markDirty();}
    @Override public boolean canPlayerUse(PlayerEntity player){return flint.commandAccess(player);}
    @Override public void clear(){for(int i=0;i<size();i++)setStack(i,ItemStack.EMPTY);}
    void write(NbtCompound nbt,RegistryWrapper.WrapperLookup registries){
        NbtCompound saved=new NbtCompound();
        Inventories.writeNbt(saved,weapon,registries);
        nbt.put("FlintWeapon",saved);
    }
    void read(NbtCompound nbt,RegistryWrapper.WrapperLookup registries){
        weapon.clear();
        Inventories.readNbt(nbt.getCompound("FlintWeapon"),weapon,registries);
        configureDrops(flint);
    }
    void drop(){
        for(int i=0;i<6;i++){
            var stack=getStack(i);
            if(!stack.isEmpty()&&flint.dropStack(stack.copy())!=null)setStack(i,ItemStack.EMPTY);
        }
    }
}
