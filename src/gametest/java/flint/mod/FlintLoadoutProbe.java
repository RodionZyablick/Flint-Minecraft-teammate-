package flint.mod;

import net.minecraft.item.ItemStack;

/** Reads and sets the weapon slot through the same inventory the equipment screen uses. */
final class FlintLoadoutProbe {
    private static final int WEAPON=4;
    private final FlintLoadout loadout;
    FlintLoadoutProbe(FlintEntity flint){loadout=flint.loadout();}
    ItemStack weapon(){return loadout.getStack(WEAPON);}
    void weapon(ItemStack stack){loadout.setStack(WEAPON,stack);}
}
