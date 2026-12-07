package flint.mod;

import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;

/** Vanilla-shaped read-only snapshot. A single ordinary click asks Flint to fetch from that slot. */
final class FlintChestPicker extends GenericContainerScreenHandler {
    private final BooleanSupplier allowed;
    private final IntConsumer select;
    private boolean settled;
    FlintChestPicker(int id,PlayerInventory player,Inventory snapshot,BooleanSupplier allowed,IntConsumer select){
        super(ScreenHandlerType.GENERIC_9X3,id,player,snapshot,3);
        this.allowed=allowed;this.select=select;
    }
    @Override public boolean canUse(PlayerEntity player){return !settled&&allowed.getAsBoolean();}
    @Override public ItemStack quickMove(PlayerEntity player,int slot){return ItemStack.EMPTY;}
    @Override public void onSlotClick(int slot,int button,SlotActionType action,PlayerEntity player){
        // No vanilla transfers, including player slots, shift clicks, hotbar swaps or double clicks.
        if(settled||!(player instanceof ServerPlayerEntity server)||server.currentScreenHandler!=this)return;
        if(slot>=0&&slot<27&&button==0&&action==SlotActionType.PICKUP&&getCursorStack().isEmpty()
            &&!getSlot(slot).getStack().isEmpty()){
            boolean valid=canUse(player);
            settled=true;server.closeHandledScreen();
            if(valid)select.accept(slot);
        }else syncState();
    }
}
