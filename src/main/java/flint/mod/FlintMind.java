package flint.mod;
import java.util.EnumMap;

final class FlintMind {
    /** Stable values for the tracked eye byte; old renders still map values 0–4. */
    enum Eye {
        NEUTRAL(0), ALERT(1), CURIOUS(2), TENDER(3), UNEASY(4), SQUINT(5), FRUSTRATED(6), DELIGHT(7),
        // Strong feelings: the glint itself changes shape. Everything from STAR on also has a body pose.
        STAR(8), HEART(9), SURPRISE(10), CRY(11), ANGRY(12), SLEEPY(13), JOY(14), THINK(15), SMUG(16), DIZZY(17);
        final int id;
        Eye(int id){this.id=id;}
        boolean strong(){return id>=8;}
        private static final Eye[] BY_ID=values();
        static Eye fromId(int id){return id>=0 && id<BY_ID.length?BY_ID[id]:NEUTRAL;}
    }
    enum Cue {
        CALM(Eye.NEUTRAL,0), CREEPER(Eye.ALERT,520), THREAT(Eye.ALERT,540), LEDGE(Eye.ALERT,480),
        ORE(Eye.CURIOUS,660), LEARNED_ORE(Eye.CURIOUS,660),
        ANIMAL(Eye.TENDER,660), VILLAGER(Eye.TENDER,650), DARK(Eye.UNEASY,900), RAIN(Eye.UNEASY,1000);
        final int eyes, repeatDelay;
        Cue(Eye eye,int repeatDelay){this.eyes=eye.id;this.repeatDelay=repeatDelay;}
        boolean urgent(){return this==CREEPER||this==THREAT||this==LEDGE;}
    }
    static Eye expressionFor(String key){
        return switch(key){
            case "flint.greeting","flint.build.done","flint.bag.step_done","flint.bag.bridge_done","flint.home.arrived",
                 "flint.gather.done","flint.bag.collected","flint.bag.crafted" -> Eye.TENDER;
            case "flint.home.already","flint.build.busy" -> Eye.SQUINT;
            case "flint.build.interrupted","flint.build.no_site","flint.home.blocked","flint.gather.blocked" -> Eye.FRUSTRATED;
            default -> Eye.NEUTRAL;
        };
    }
    static Cue duringQuiet(Cue cue,boolean quiet){return quiet&&!cue.urgent()?Cue.CALM:cue;}
    static Eye resting(boolean quiet,double rangeSquared,long settledTicks){
        return quiet&&rangeSquared<=9&&settledTicks>=100?Eye.SQUINT:Eye.NEUTRAL;
    }
    record Reaction(int eyes, String line) {}
    private Cue last=Cue.CALM;
    private FlintChatter.Topic lastTopic;
    private final FlintChatter chatter=new FlintChatter();
    private boolean pending=false;
    private boolean priority=false;
    private long nextLine=0;
    private int serial=0;
    private final EnumMap<Cue,Long> perCue=new EnumMap<>(Cue.class);
    void quietUntil(long tick){nextLine=Math.max(nextLine,tick);}
    static Cue select(boolean creeper,boolean threat,boolean ore,boolean villager,boolean animal,boolean dark,boolean rain){
        return creeper?Cue.CREEPER:threat?Cue.THREAT:ore?Cue.ORE:villager?Cue.VILLAGER:animal?Cue.ANIMAL:dark?Cue.DARK:rain?Cue.RAIN:Cue.CALM;
    }
    Reaction observe(Cue cue,long tick){
        return observe(cue,tick,true);
    }
    Reaction observe(Cue cue,long tick,boolean announce){
        return observe(cue,tick,announce,null);
    }
    Reaction observe(Cue cue,long tick,boolean announce,FlintChatter.Topic topic){
        if(cue!=last||topic!=lastTopic){
            priority=cue.urgent()&&!last.urgent();
            pending=cue!=Cue.CALM;
            last=cue;lastTopic=topic;
        }
        if(!announce||!pending||tick<perCue.getOrDefault(cue,0L)
                ||tick<nextLine&&(!priority||tick+95<nextLine))return new Reaction(cue.eyes,null);
        pending=false;
        nextLine=tick+130;
        perCue.put(cue,tick+cue.repeatDelay);
        if(topic!=null)return new Reaction(cue.eyes,chatter.take(topic));
        return new Reaction(cue.eyes,"flint.scene."+cue.name().toLowerCase(java.util.Locale.ROOT)+"."+Math.floorMod(serial++,4));
    }
}
