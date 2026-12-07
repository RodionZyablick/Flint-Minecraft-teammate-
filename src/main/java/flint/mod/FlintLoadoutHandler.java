package flint.mod;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.slot.Slot;

final class FlintLoadoutHandler extends GenericContainerScreenHandler {
    private final FlintLoadout loadout;
    FlintLoadoutHandler(int id,PlayerInventory player,FlintLoadout loadout){
        super(ScreenHandlerType.GENERIC_9X2,id,player,loadout,2);
        this.loadout=loadout;
    }
    @Override protected Slot addSlot(Slot slot){
        if(slot.inventory instanceof FlintLoadout view&&slot.getIndex()<9){
            int i=slot.getIndex();
            return super.addSlot(new Slot(view,i,slot.x,slot.y){
                @Override public boolean canInsert(ItemStack stack){return i<6&&view.accepts(i,stack);}
                @Override public boolean canTakeItems(PlayerEntity player){return i<6&&view.canPlayerUse(player);}
                @Override public int getMaxItemCount(){return 1;}
            });
        }
        return super.addSlot(slot);
    }
    @Override public boolean canUse(PlayerEntity player){return loadout.canPlayerUse(player);}
    @Override public ItemStack quickMove(PlayerEntity player,int slot){
        if(!canUse(player)||slot<0||slot>=slots.size())return ItemStack.EMPTY;
        var used=getSlot(slot);
        if(!used.hasStack()||!used.canTakeItems(player))return ItemStack.EMPTY;
        var stack=used.getStack();
        var original=stack.copy();
        // Shift-click moves ordinary cargo. Equipment requires a deliberate click.
        if(slot<18? !insertItem(stack,18,slots.size(),true):!insertItem(stack,9,18,false))return ItemStack.EMPTY;
        if(stack.isEmpty())used.setStack(ItemStack.EMPTY);else used.markDirty();
        used.onTakeItem(player,stack);
        return original;
    }
}
