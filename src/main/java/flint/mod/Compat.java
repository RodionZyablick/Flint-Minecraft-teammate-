package flint.mod;

import java.util.List;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventories;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.recipe.RecipeType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;

/** Every vanilla API difference between Minecraft 1.19.2 and 1.21.1 that would otherwise be repeated in game code. */
final class Compat {
    private Compat(){}

    static Identifier id(String namespace,String path){
        //#if MC>=1.21
        return Identifier.of(namespace,path);
        //#else
        return new Identifier(namespace,path);
        //#endif
    }

    static boolean replaceable(net.minecraft.block.BlockState state){
        //#if MC>=1.20
        return state.isReplaceable();
        //#else
        return state.getMaterial().isReplaceable();
        //#endif
    }

    // Vanilla exposes its interaction range check on the player only since 1.20.5.
    static boolean reaches(PlayerEntity p,BlockPos pos){
        //#if MC>=1.20.5
        return p.canInteractWithBlockAt(pos,0);
        //#else
        return within(p,new Box(pos),p.isCreative()?5:4.5);
        //#endif
    }
    static boolean reaches(PlayerEntity p,Entity target){
        //#if MC>=1.20.5
        return p.canInteractWithEntity(target,0);
        //#else
        return !target.isRemoved()&&within(p,target.getBoundingBox(),p.isCreative()?5:3);
        //#endif
    }
    //#if MC<1.20.5
    private static boolean within(PlayerEntity p,Box box,double range){
        var eye=p.getEyePos();
        double x=Math.max(0,Math.max(box.minX-eye.x,eye.x-box.maxX));
        double y=Math.max(0,Math.max(box.minY-eye.y,eye.y-box.maxY));
        double z=Math.max(0,Math.max(box.minZ-eye.z,eye.z-box.maxZ));
        return x*x+y*y+z*z<range*range;
    }
    //#endif

    /** Same item and the same components (NBT before 1.20.5); counts are ignored. */
    static boolean sameStack(ItemStack a,ItemStack b){
        //#if MC>=1.20.5
        return ItemStack.areItemsAndComponentsEqual(a,b);
        //#elseif MC>=1.20
        return ItemStack.canCombine(a,b);
        //#else
        return a.isOf(b.getItem())&&ItemStack.areNbtEqual(a,b);
        //#endif
    }
    static ItemStack copyWithCount(ItemStack stack,int count){
        var copy=stack.copy();
        copy.setCount(count);
        return copy;
    }
    static boolean enabled(ItemStack stack,ServerWorld w){
        //#if MC>=1.19.3
        return stack.isItemEnabled(w.getEnabledFeatures());
        //#else
        return true;
        //#endif
    }

    static boolean vehicle(Entity e){
        //#if MC>=1.20.3
        return e instanceof net.minecraft.entity.vehicle.VehicleEntity;
        //#else
        return e instanceof net.minecraft.entity.vehicle.BoatEntity||e instanceof net.minecraft.entity.vehicle.AbstractMinecartEntity;
        //#endif
    }
    static boolean droppedBy(net.minecraft.entity.ItemEntity item,PlayerEntity p){
        //#if MC>=1.19.4
        return item.getOwner()==p;
        //#else
        return p.getUuid().equals(item.getThrower());
        //#endif
    }
    static net.minecraft.entity.damage.DamageSource attackBy(net.minecraft.entity.LivingEntity attacker){
        //#if MC>=1.19.4
        return attacker.getDamageSources().mobAttack(attacker);
        //#else
        return net.minecraft.entity.damage.DamageSource.mob(attacker);
        //#endif
    }
    /** One point of ordinary tool wear; a worn-out item becomes an empty stack. */
    static void wear(ItemStack tool,ServerWorld w){
        //#if MC>=1.21
        tool.damage(1,w,null,item->{});
        //#elseif MC>=1.20.5
        tool.damage(1,w.getRandom(),null,()->{tool.decrement(1);tool.setDamage(0);});
        //#else
        if(tool.damage(1,w.getRandom(),null)){tool.decrement(1);tool.setDamage(0);}
        //#endif
    }
    static NbtCompound toNbt(net.minecraft.block.entity.BlockEntity block){
        //#if MC>=1.20.5
        return block.createNbt(block.getWorld().getRegistryManager());
        //#else
        return block.createNbt();
        //#endif
    }

    static void writeStacks(NbtCompound nbt,DefaultedList<ItemStack> stacks,World w){
        //#if MC>=1.20.5
        Inventories.writeNbt(nbt,stacks,w.getRegistryManager());
        //#else
        Inventories.writeNbt(nbt,stacks);
        //#endif
    }
    static void readStacks(NbtCompound nbt,DefaultedList<ItemStack> stacks,World w){
        //#if MC>=1.20.5
        Inventories.readNbt(nbt,stacks,w.getRegistryManager());
        //#else
        Inventories.readNbt(nbt,stacks);
        //#endif
    }
    static String toJson(Text text,World w){
        //#if MC>=1.20.5
        return Text.Serialization.toJsonString(text,w.getRegistryManager());
        //#elseif MC>=1.20.3
        return Text.Serialization.toJsonString(text);
        //#else
        return Text.Serializer.toJson(text);
        //#endif
    }
    static Text fromJson(String json,World w){
        //#if MC>=1.20.5
        return Text.Serialization.fromJson(json,w.getRegistryManager());
        //#elseif MC>=1.20.3
        return Text.Serialization.fromJson(json);
        //#else
        return Text.Serializer.fromJson(json);
        //#endif
    }

    record Crafted(Identifier id,ItemStack result){}
    /** Matches a real crafting recipe without a crafting table; null if there is none or it would leave a remainder. */
    static Crafted craft(ServerWorld w,int width,int height,List<ItemStack> ingredients){
        //#if MC>=1.21
        var input=net.minecraft.recipe.input.CraftingRecipeInput.create(width,height,ingredients);
        //#else
        var input=new net.minecraft.inventory.CraftingInventory(new NoScreen(),width,height);
        for(int i=0;i<ingredients.size();i++)input.setStack(i,ingredients.get(i));
        //#endif
        var match=w.getRecipeManager().getFirstMatch(RecipeType.CRAFTING,input,w);
        if(match.isEmpty())return null;
        //#if MC>=1.20.2
        var id=match.get().id();
        var recipe=match.get().value();
        //#else
        var id=match.get().getId();
        var recipe=match.get();
        //#endif
        if(recipe.getRemainder(input).stream().anyMatch(s->!s.isEmpty()))return null;
        //#if MC>=1.19.4
        return new Crafted(id,recipe.craft(input,w.getRegistryManager()));
        //#else
        return new Crafted(id,recipe.craft(input));
        //#endif
    }
    //#if MC<1.21
    /** Older crafting grids report every change to a screen handler. */
    private static final class NoScreen extends net.minecraft.screen.ScreenHandler {
        NoScreen(){super(null,-1);}
        @Override public ItemStack quickMove(PlayerEntity player,int slot){return ItemStack.EMPTY;}
        @Override public boolean canUse(PlayerEntity player){return false;}
        @Override public void onContentChanged(net.minecraft.inventory.Inventory inventory){}
    }
    //#endif
}
