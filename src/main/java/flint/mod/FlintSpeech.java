package flint.mod;

import java.util.Locale;
import java.util.UUID;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.block.BlockState;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

/**
 * Orders in ordinary chat that start with the companion's name.
 * Nothing leaves the game: a short word list decides, and the message itself is never changed or hidden.
 */
final class FlintSpeech {
    enum Intent { STOP, WAIT, COME, FOLLOW, HOME, SCOUT, FISH, TORCH, ORE, WOOD, BAG, STATUS, PRAISE, HELP, UNKNOWN }
    /** Item is the usual drop of the requested ore; null means any ore. */
    record Order(Intent intent,Item ore,String text){}
    static final double HEARING_SQ=576;

    private record Words(Intent intent,Item ore,String[] stems){}
    private static Words say(Intent intent,String stems){return new Words(intent,null,stems.split(" "));}
    private static Words ore(Item item,String stems){return new Words(Intent.ORE,item,stems.split(" "));}
    /** Checked from top to bottom; an underscore joins words that must follow each other. */
    private static final Words[] WORDS={
        say(Intent.HELP,"помощь помоги_мне что_умеешь что_ты_умеешь команды help commands"),
        say(Intent.STOP,"стоп хватит отмен перестань прекрати stop cancel enough"),
        say(Intent.WAIT,"жди подожди стой сиди останься постой wait stay sit"),
        say(Intent.HOME,"домой home"),
        say(Intent.COME,"ко_мне сюда вернись come here"),
        say(Intent.FOLLOW,"за_мной следуй пошли пойдем идем follow let's_go lets_go"),
        say(Intent.SCOUT,"развед осмотрись scout"),
        say(Intent.FISH,"порыбач рыбач рыбал налови поймай_рыб лови_рыб fish"),
        say(Intent.TORCH,"факел посвети torch light"),
        ore(Items.RAW_IRON,"желез iron"),ore(Items.COAL,"угол угл coal"),ore(Items.DIAMOND,"алмаз diamond"),
        ore(Items.RAW_COPPER,"медь меди медн copper"),ore(Items.RAW_GOLD,"золот gold"),
        ore(Items.REDSTONE,"редстоун красн redstone"),ore(Items.LAPIS_LAZULI,"лазурит lapis"),
        ore(Items.EMERALD,"изумруд emerald"),ore(Items.QUARTZ,"кварц quartz"),ore(null,"руд ore"),
        say(Intent.WOOD,"дерев сруби бревн древесин tree wood log chop"),
        say(Intent.BAG,"рюкзак инвентар что_у_тебя bag inventory backpack"),
        say(Intent.STATUS,"как_ты_ как_дела здоров how_are status health"),
        say(Intent.PRAISE,"молодец молодчин хороший_кот хороший_мальчик умниц погладить погладь глажу good thank nice pet"),
    };

    static void init(){
        ServerMessageEvents.CHAT_MESSAGE.register((message,sender,type)->{
            String said=message.getSignedContent();
            // Answer after the message itself has reached the chat.
            sender.server.execute(()->hear(sender,said));
        });
    }

    private static String clean(String text){
        return text.toLowerCase(Locale.ROOT).replace('ё','е').replaceAll("[^\\p{L}\\p{N}']+"," ").trim();
    }

    /** Null when the message is not addressed to the companion. */
    static Order parse(String said,String customName){
        String text=clean(said),rest=null;
        for(String name:new String[]{"флинт","flint",customName==null?"":clean(customName)}){
            if(!name.isEmpty()&&(text.equals(name)||text.startsWith(name+" "))){rest=text.substring(name.length());break;}
        }
        if(rest==null)return null;
        for(Words words:WORDS)for(String stem:words.stems)
            if((rest+" ").contains(" "+stem.replace('_',' ')))return new Order(words.intent,words.ore,rest);
        return new Order(rest.isBlank()?Intent.STATUS:Intent.UNKNOWN,null,rest);
    }

    static void hear(ServerPlayerEntity owner,String said){
        if(!FlintConstruction.local(owner.getServerWorld())||!owner.isAlive()||owner.isSpectator())return;
        FlintEntity flint=companion(owner);
        Order order=parse(said,flint==null||!flint.hasCustomName()?null:flint.getCustomName().getString());
        // An answer to his own question does not need his name.
        if(flint!=null&&(order==null||order.intent()==Intent.UNKNOWN)&&flint.squaredDistanceTo(owner)<=HEARING_SQ
            &&flint.life().answered(order==null?clean(said):order.text()))return;
        if(order==null)return;
        if(flint==null){owner.sendMessage(Text.translatable("flint.say.nobody"),false);return;}
        flint.told(owner.getServerWorld(),owner,order);
    }

    /** The closest one, preferring the owner's dimension. Ids are compared: isOwner() fails across dimensions. */
    private static FlintEntity companion(ServerPlayerEntity owner){
        UUID id=owner.getUuid();
        FlintEntity best=null;
        for(var world:owner.server.getWorlds())
            for(var flint:world.getEntitiesByType(FlintMod.FLINT,f->f.isAlive()&&id.equals(f.getOwnerUuid())))
                if(best==null||distance(flint,owner)<distance(best,owner))best=flint;
        return best;
    }
    private static double distance(FlintEntity flint,ServerPlayerEntity owner){
        return flint.getWorld()==owner.getWorld()?flint.squaredDistanceTo(owner):Double.MAX_VALUE;
    }
    static boolean wanted(BlockState state,Item ore){
        return FlintGather.ore(state)&&(ore==null||FlintGather.product(state)==ore);
    }
}
