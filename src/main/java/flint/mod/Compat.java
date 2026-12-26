package flint.mod;

import java.util.List;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventories;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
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
    static void wear(ItemStack tool,ServerWorld w,int points){for(int i=0;i<points&&!tool.isEmpty();i++)wear(tool,w);}

    static net.minecraft.registry.tag.TagKey<net.minecraft.block.Block> blockTag(String namespace,String path){
        //#if MC>=1.19.3
        return net.minecraft.registry.tag.TagKey.of(net.minecraft.registry.RegistryKeys.BLOCK,id(namespace,path));
        //#else
        return net.minecraft.registry.tag.TagKey.of(net.minecraft.util.registry.Registry.BLOCK_KEY,id(namespace,path));
        //#endif
    }
    static boolean pickaxe(ItemStack stack){
        return stack.getItem() instanceof net.minecraft.item.PickaxeItem
            //#if MC>=1.19.4
            ||stack.isIn(net.minecraft.registry.tag.ItemTags.PICKAXES)
            //#endif
            ;
    }
    static boolean axe(ItemStack stack){
        return stack.getItem() instanceof net.minecraft.item.AxeItem
            //#if MC>=1.19.4
            ||stack.isIn(net.minecraft.registry.tag.ItemTags.AXES)
            //#endif
            ;
    }
    static boolean sword(ItemStack stack){
        return stack.getItem() instanceof net.minecraft.item.SwordItem
            //#if MC>=1.19.4
            ||stack.isIn(net.minecraft.registry.tag.ItemTags.SWORDS)
            //#endif
            ;
    }
    static boolean bypassesShield(net.minecraft.entity.damage.DamageSource source){
        //#if MC>=1.19.4
        return source.isIn(net.minecraft.registry.tag.DamageTypeTags.BYPASSES_SHIELD);
        //#else
        return source.bypassesArmor();
        //#endif
    }
    /** Same base damage a player deals with this item. */
    static float damage(ItemStack weapon){
        double[] total={1};
        //#if MC>=1.20.5
        weapon.getOrDefault(net.minecraft.component.DataComponentTypes.ATTRIBUTE_MODIFIERS,net.minecraft.component.type.AttributeModifiersComponent.DEFAULT)
            .applyModifiers(net.minecraft.entity.EquipmentSlot.MAINHAND,(attribute,modifier)->{
                if(attribute.equals(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE)
                    &&modifier.operation()==net.minecraft.entity.attribute.EntityAttributeModifier.Operation.ADD_VALUE)total[0]+=modifier.value();
            });
        //#else
        for(var modifier:weapon.getAttributeModifiers(net.minecraft.entity.EquipmentSlot.MAINHAND).get(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE))
            if(modifier.getOperation()==net.minecraft.entity.attribute.EntityAttributeModifier.Operation.ADDITION)total[0]+=modifier.getValue();
        //#endif
        return (float)total[0];
    }
    /** One melee hit with the weapon's own damage and its damage enchantments. */
    static boolean strike(ServerWorld w,net.minecraft.entity.LivingEntity attacker,net.minecraft.entity.LivingEntity target,ItemStack weapon){
        var source=attackBy(attacker);
        //#if MC>=1.21
        if(!target.damage(source,net.minecraft.enchantment.EnchantmentHelper.getDamage(w,weapon,target,source,damage(weapon))))return false;
        net.minecraft.enchantment.EnchantmentHelper.onTargetDamaged(w,target,source,weapon);
        //#else
        //#if MC>=1.20.5
        float extra=net.minecraft.enchantment.EnchantmentHelper.getAttackDamage(weapon,target.getType());
        //#else
        float extra=net.minecraft.enchantment.EnchantmentHelper.getAttackDamage(weapon,target.getGroup());
        //#endif
        if(!target.damage(source,damage(weapon)+extra))return false;
        int fire=net.minecraft.enchantment.EnchantmentHelper.getLevel(net.minecraft.enchantment.Enchantments.FIRE_ASPECT,weapon);
        if(fire>0)target.setOnFireFor(fire*4);
        //#endif
        return true;
    }
    static boolean edible(ItemStack stack){
        //#if MC>=1.20.5
        return stack.contains(net.minecraft.component.DataComponentTypes.FOOD);
        //#else
        return stack.isFood();
        //#endif
    }
    /** Zero for anything harmful, valuable, or that leaves a container behind. */
    static int nutrition(ItemStack stack){
        if(!edible(stack)||stack.getMaxCount()==1||stack.isOf(Items.HONEY_BOTTLE)||stack.isOf(Items.GOLDEN_CARROT)||stack.isOf(Items.CHORUS_FRUIT))return 0;
        //#if MC>=1.20.5
        var food=stack.get(net.minecraft.component.DataComponentTypes.FOOD);
        //#if MC>=1.21
        if(food.usingConvertsTo().isPresent())return 0;
        //#endif
        return food.effects().isEmpty()?food.nutrition():0;
        //#else
        var food=stack.getItem().getFoodComponent();
        return food.getStatusEffects().isEmpty()?food.getHunger():0;
        //#endif
    }
    /** What the owner could have pulled out with this rod. */
    static List<ItemStack> fishing(ServerWorld w,Entity angler,net.minecraft.util.math.Vec3d at,ItemStack rod){
        var table=net.minecraft.loot.LootTables.FISHING_GAMEPLAY;
        //#if MC>=1.20
        var context=new net.minecraft.loot.context.LootContextParameterSet.Builder(w).add(net.minecraft.loot.context.LootContextParameters.ORIGIN,at)
            //#if NEOFORGE && MC<1.21
            .add(net.minecraft.loot.context.LootContextParameters.KILLER_ENTITY,angler) // Required there, refused elsewhere.
            //#endif
            .add(net.minecraft.loot.context.LootContextParameters.TOOL,rod).build(net.minecraft.loot.context.LootContextTypes.FISHING);
        //#else
        var context=new net.minecraft.loot.context.LootContext.Builder(w).random(w.getRandom()).parameter(net.minecraft.loot.context.LootContextParameters.ORIGIN,at)
            .parameter(net.minecraft.loot.context.LootContextParameters.TOOL,rod).build(net.minecraft.loot.context.LootContextTypes.FISHING);
        //#endif
        //#if MC>=1.20.5
        return w.getServer().getReloadableRegistries().getLootTable(table).generateLoot(context);
        //#elseif MC>=1.20
        return w.getServer().getLootManager().getLootTable(table).generateLoot(context);
        //#else
        return w.getServer().getLootManager().getTable(table).generateLoot(context);
        //#endif
    }
    /** Puts an entity somewhere else at once, in another dimension too, with everything it carries. */
    static void move(Entity e,ServerWorld to,net.minecraft.util.math.Vec3d spot,float yaw){
        if(e.getWorld()==to){
            e.stopRiding();
            e.refreshPositionAndAngles(spot.x,spot.y,spot.z,yaw,0);
            e.setHeadYaw(yaw);e.setVelocity(net.minecraft.util.math.Vec3d.ZERO);
            return;
        }
        //#if MC>=1.21
        e.teleportTo(new net.minecraft.world.TeleportTarget(to,spot,net.minecraft.util.math.Vec3d.ZERO,yaw,0,net.minecraft.world.TeleportTarget.NO_OP));
        //#else
        // What the game's own teleport command does.
        e.detach();
        var copy=e.getType().create(to);
        if(copy==null)return;
        copy.copyFrom(e);
        copy.refreshPositionAndAngles(spot.x,spot.y,spot.z,yaw,0);
        copy.setHeadYaw(yaw);
        e.setRemoved(Entity.RemovalReason.CHANGED_DIMENSION);
        to.onDimensionChanged(copy);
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
