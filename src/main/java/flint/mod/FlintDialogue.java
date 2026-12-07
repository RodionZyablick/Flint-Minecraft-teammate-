package flint.mod;

import java.util.Locale;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.world.World;

/** Owner-initiated, two-turn local dialogue; never sends a player chat message. */
final class FlintDialogue {
    enum Topic {
        RAIN, DARK, SUPPLIES, EXPLORE;
        String key(String ending) {
            return "flint.dialogue."+name().toLowerCase(Locale.ROOT)+"."+ending;
        }
    }
    enum Action { NONE, OPEN, FIRST, SECOND, QUIET }
    record Turn(Action action,Topic topic) {}

    static final class Session {
        static final int MIN_CHOICE_DELAY=8, CHOICE_WINDOW=230, DONE_COOLDOWN=90;
        private Topic pending;
        private long earliest, expires, nextAllowed;

        void reset(){pending=null;earliest=expires=nextAllowed=0;}

        Turn input(long time,boolean second,boolean quiet,Topic scene) {
            if(quiet){
                boolean hadDialogue=pending!=null;
                pending=null;
                if(time<nextAllowed)return new Turn(Action.NONE,null);
                nextAllowed=time+30;
                return new Turn(hadDialogue?Action.NONE:Action.QUIET,null);
            }
            if(time<nextAllowed)return new Turn(Action.NONE,null);
            if(pending==null||time>=expires){
                pending=scene;
                earliest=time+MIN_CHOICE_DELAY;
                expires=time+CHOICE_WINDOW;
                return new Turn(Action.OPEN,pending);
            }
            // Ignore a duplicate packet or very quick double-click.
            if(time<earliest)return new Turn(Action.NONE,null);
            Topic snapshot=pending;
            pending=null;
            nextAllowed=time+DONE_COOLDOWN;
            return new Turn(second?Action.SECOND:Action.FIRST,snapshot);
        }
    }
    private final Session session=new Session();
    private java.util.UUID sessionOwner;

    static Topic decide(boolean rain,boolean dark,boolean supplies){
        return rain?Topic.RAIN:dark?Topic.DARK:supplies?Topic.SUPPLIES:Topic.EXPLORE;
    }

    /** Invoke only on the server after explicit task/interaction precedence. */
    boolean interact(PlayerEntity p,FlintEntity flint,boolean quiet,FlintContext.Expression emote){
        if(!p.getMainHandStack().isOf(Items.FEATHER)||!p.isAlive()||p.isSpectator()||
            !flint.isOwner(p)||flint.squaredDistanceTo(p)>16||!flint.canSee(p))return false;
        World world=flint.getWorld();
        if(!p.getUuid().equals(sessionOwner)){
            session.reset();
            sessionOwner=p.getUuid();
        }

        boolean rain=world.hasRain(p.getBlockPos())||world.hasRain(flint.getBlockPos());
        boolean dark=world.getLightLevel(p.getBlockPos())<=7||
            (!world.getDimension().hasFixedTime()&&world.isNight());
        Topic scene=decide(rain,dark,flint.bag().count(Items.OAK_PLANKS)>0);
        Turn turn=session.input(world.getTime(),p.isSneaking(),quiet,scene);
        if(turn.action()==Action.NONE)return true;
        flint.getLookControl().lookAt(p,36,28);
        if(turn.action()==Action.QUIET){
            emote.show(FlintMind.Eye.TENDER,29);
            return true;
        }
        Topic topic=turn.topic();
        if(turn.action()==Action.OPEN){
            emote.show(FlintMind.Eye.CURIOUS,40);
            p.sendMessage(Text.translatable("flint.dialogue.open",
                Text.translatable(topic.key("prompt")),
                Text.translatable(topic.key("first")),
                Text.translatable(topic.key("second"))),false);
        }else{
            boolean first=turn.action()==Action.FIRST;
            emote.show(first?FlintMind.Eye.CURIOUS:FlintMind.Eye.TENDER,46);
            p.sendMessage(Text.translatable("flint.dialogue.reply",
                Text.translatable(topic.key(first?"first":"second")),
                Text.translatable(topic.key(first?"answer_first":"answer_second"))),false);
        }
        return true;
    }
}
