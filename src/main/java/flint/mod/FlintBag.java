package flint.mod;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventories;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.recipe.RecipeType;
import net.minecraft.recipe.input.CraftingRecipeInput;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.collection.DefaultedList;
import java.util.List;

final class FlintBag implements net.minecraft.inventory.Inventory {
    private final FlintEntity flint;
    private final DefaultedList<ItemStack> slots=DefaultedList.ofSize(9,ItemStack.EMPTY);
    FlintBag(FlintEntity flint){this.flint=flint;}
    @Override public int size(){return slots.size();}
    @Override public boolean isEmpty(){return slots.stream().allMatch(ItemStack::isEmpty);}
    @Override public ItemStack getStack(int index){return slots.get(index);}
    @Override public ItemStack removeStack(int index,int amount){return Inventories.splitStack(slots,index,amount);}
    @Override public ItemStack removeStack(int index){return Inventories.removeStack(slots,index);}
    @Override public void setStack(int index,ItemStack stack){slots.set(index,stack);}
    @Override public void markDirty(){} // Entity NBT is written by the world's normal save.
    @Override public void clear(){slots.clear();}
    @Override public boolean canPlayerUse(PlayerEntity player){return flint.commandAccess(player);}


    void write(NbtCompound nbt,RegistryWrapper.WrapperLookup registries){
        NbtCompound inner=new NbtCompound();
        Inventories.writeNbt(inner,slots,registries);
        nbt.put("FlintBag",inner);
    }
    void read(NbtCompound nbt,RegistryWrapper.WrapperLookup registries){
        slots.clear();
        Inventories.readNbt(nbt.getCompound("FlintBag"),slots,registries);
    }
    static boolean plain(ItemStack s){return !s.isEmpty()&&ItemStack.areItemsAndComponentsEqual(s,new ItemStack(s.getItem()));}
    @Override public int count(Item i){int amount=0;for(var s:slots)if(s.isOf(i)&&plain(s))amount+=s.getCount();return amount;}
    Item plank(ServerWorld w,int minimum){
        for(var s:slots)if(plain(s)&&s.getItem() instanceof BlockItem b&&b.getBlock().getDefaultState().isIn(BlockTags.PLANKS)
             &&s.isItemEnabled(w.getEnabledFeatures())&&count(b)>=minimum)return b;
        return null;
    }
    private int capacity(ItemStack stack){
        int count=0;
        for(var slot:slots){
            if(slot.isEmpty())count+=stack.getMaxCount();
            else if(ItemStack.areItemsAndComponentsEqual(slot,stack))count+=Math.max(0,slot.getMaxCount()-slot.getCount());
        }
        return count;
    }
    boolean canStoreWhole(ItemStack stack){return !stack.isEmpty()&&capacity(stack)>=stack.getCount();}
    boolean hasFreeSlot(){return slots.stream().anyMatch(ItemStack::isEmpty);}
    int store(ItemStack in){
        int rest=in.getCount();
        for(var slot:slots){
            if(rest<=0)break;
            if(!slot.isEmpty()&&ItemStack.areItemsAndComponentsEqual(slot,in)){
                int n=Math.min(rest,Math.max(0,slot.getMaxCount()-slot.getCount()));
                slot.increment(n);rest-=n;
            }
        }
        for(int i=0;i<slots.size()&&rest>0;i++)if(slots.get(i).isEmpty()){
            int n=Math.min(rest,in.getMaxCount());
            slots.set(i,in.copyWithCount(n));rest-=n;
        }
        return in.getCount()-rest;
    }
    boolean spend(Item i){for(var s:slots)if(s.isOf(i)&&plain(s)){s.decrement(1);return true;}return false;}
    ItemStack craftPlanks(ServerWorld w){return craftPlanks(w,null);}
    ItemStack craftPlanks(ServerWorld w,Item selectedLog){
        for(var log:slots){
            if(selectedLog!=null&&!log.isOf(selectedLog))continue;
            if(!plain(log)||!(log.getItem() instanceof BlockItem block)||!block.getBlock().getDefaultState().isIn(BlockTags.LOGS))continue;
            var input=CraftingRecipeInput.create(1,1,List.of(log.copyWithCount(1)));
            var match=w.getRecipeManager().getFirstMatch(RecipeType.CRAFTING,input,w);
            if(match.isEmpty())continue;
            var recipe=match.get().value();
            if(recipe.getRemainder(input).stream().anyMatch(s->!s.isEmpty()))continue;
            ItemStack result=recipe.craft(input,w.getRegistryManager());
            if(!plain(result)||!(result.getItem() instanceof BlockItem b)||!b.getBlock().getDefaultState().isIn(BlockTags.PLANKS)
                ||!result.isItemEnabled(w.getEnabledFeatures())||result.getCount()>result.getMaxCount())continue;
            int room=capacity(result)+(log.getCount()==1?result.getMaxCount():0);
            if(room<result.getCount())continue;
            log.decrement(1);
            store(result);
            return result;
        }
        return ItemStack.EMPTY;
    }
    // Stage every craft on a detached copy. Neither materials nor intermediate
    // output are committed if a recipe or a destination slot is missing.
    boolean craftBasic(ServerWorld w,boolean pick){
        var trial=craftSnapshot();
        if(pick){
            var plank=trial.plank(w,trial.count(Items.STICK)>=2?3:5);
            if(plank==null)return false;
            if(trial.count(Items.STICK)<2&&!trial.craftSticks(w,plank))return false;
            var stick=Items.STICK;
            if(!trial.craftExact(w,3,3,"wooden_pickaxe",Items.WOODEN_PICKAXE,1,
                plank,plank,plank,null,stick,null,null,stick,null))return false;
        }else{
            var plank=trial.plank(w,2);
            if(plank==null||!trial.craftSticks(w,plank))return false;
        }
        return commitCraft(trial);
    }
    boolean craftTorches(ServerWorld w){
        // Both vanilla fuels share the same recipe, prefer coal if usable.
        for(var fuel:List.of(Items.COAL,Items.CHARCOAL)){
            if(count(fuel)<1||count(Items.STICK)<1)continue;
            var trial=craftSnapshot();
            if(trial.craftExact(w,1,2,"torch",Items.TORCH,4,fuel,Items.STICK))
                return commitCraft(trial);
        }
        return false;
    }
    // Private plan for one placement. The live bag is untouched until the
    // real torch exists; any saved torch is used before making another batch.
    FlintBag planOneTorch(ServerWorld w){
        var trial=craftSnapshot();
        if(!trial.spend(Items.TORCH)){
            if(trial.count(Items.STICK)<1&&!trial.craftBasic(w,false))return null;
            if(!trial.craftTorches(w)||!trial.spend(Items.TORCH))return null;
        }
        return trial;
    }
    void finishTorchPlacement(FlintBag plan){commitCraft(plan);}
    FlintBag planWheatHarvest(List<ItemStack> drops){
        var trial=craftSnapshot();
        if(!trial.spend(Items.WHEAT_SEEDS))return null;
        for(var drop:drops){
            if(drop.isEmpty())continue;
            if(!(drop.isOf(Items.WHEAT)||drop.isOf(Items.WHEAT_SEEDS))
                ||!plain(drop)||trial.store(drop)!=drop.getCount())return null;
        }
        return trial;
    }
    void finishWheatHarvest(FlintBag plan){commitCraft(plan);}
    private FlintBag craftSnapshot(){
        var trial=new FlintBag(flint);
        for(int i=0;i<size();i++)trial.setStack(i,getStack(i).copy());
        return trial;
    }
    private boolean commitCraft(FlintBag trial){
        for(int i=0;i<size();i++)setStack(i,trial.getStack(i));
        markDirty();
        return true;
    }
    private boolean craftSticks(ServerWorld w,Item plank){
        return craftExact(w,1,2,"stick",Items.STICK,4,plank,plank);
    }
    private boolean craftExact(ServerWorld w,int width,int height,String id,Item resultItem,int count,Item... pattern){
        var ingredients=new java.util.ArrayList<ItemStack>();
        for(var item:pattern){
            if(item==null){ingredients.add(ItemStack.EMPTY);continue;}
            if(!spend(item))return false;
            ingredients.add(new ItemStack(item));
        }
        var input=CraftingRecipeInput.create(width,height,ingredients);
        var match=w.getRecipeManager().getFirstMatch(RecipeType.CRAFTING,input,w);
        if(match.isEmpty()||!match.get().id().equals(net.minecraft.util.Identifier.ofVanilla(id)))return false;
        var recipe=match.get().value();
        if(recipe.getRemainder(input).stream().anyMatch(s->!s.isEmpty()))return false;
        var result=recipe.craft(input,w.getRegistryManager());
        if(!result.isOf(resultItem)||result.getCount()!=count||!plain(result)
            ||!result.isItemEnabled(w.getEnabledFeatures())||!canStoreWhole(result))return false;
        return store(result)==count;
    }
    void show(PlayerEntity player){
        var text=Text.empty();
        for(var s:slots)if(!s.isEmpty()){
            if(!text.getSiblings().isEmpty())text.append(", ");
            text.append(s.getName()).append(" ×"+s.getCount());
        }
        player.sendMessage(text.getSiblings().isEmpty()?Text.translatable("flint.bag.empty"):
             Text.translatable("flint.bag.contents",text),true);
    }
    record Handover(int moved,int left){}
    Handover returnMatching(PlayerEntity player,ItemStack sample){
        if(sample.isEmpty())return new Handover(0,0);
        var inv=player.getInventory();
        int moved=0,left=0;
        // Main inventory only (hotbar + backpack); the offhand sample is not modified.
        for(var stack:slots){
            if(stack.isEmpty()||!ItemStack.areItemsAndComponentsEqual(stack,sample))continue;
            for(int pass=0;pass<2&&!stack.isEmpty();pass++){
                for(int i=0;i<36&&!stack.isEmpty();i++){
                    var dst=inv.getStack(i);
                    if(pass==0&&!dst.isEmpty()&&ItemStack.areItemsAndComponentsEqual(dst,stack)){
                        int n=Math.min(stack.getCount(),Math.min(dst.getMaxCount(),inv.getMaxCountPerStack())-dst.getCount());
                        if(n>0){dst.increment(n);stack.decrement(n);moved+=n;}
                    }else if(pass==1&&dst.isEmpty()){
                        int n=Math.min(stack.getCount(),Math.min(stack.getMaxCount(),inv.getMaxCountPerStack()));
                        if(n>0){inv.setStack(i,stack.copyWithCount(n));stack.decrement(n);moved+=n;}
                    }
                }
            }
            left+=stack.getCount();
        }
        if(moved>0)inv.markDirty();
        return new Handover(moved,left);
    }
    void returnAll(PlayerEntity player){
        for(int i=0;i<slots.size();i++){
            var held=slots.set(i,ItemStack.EMPTY);
            if(!held.isEmpty())player.getInventory().offerOrDrop(held);
        }
    }
    void dropAll(FlintEntity f){
        for(int i=0;i<slots.size();i++){
            var held=slots.get(i);
            if(!held.isEmpty()&&f.dropStack(held)!=null)slots.set(i,ItemStack.EMPTY);
        }
    }
}
