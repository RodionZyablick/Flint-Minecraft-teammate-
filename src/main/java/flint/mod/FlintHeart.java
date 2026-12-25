package flint.mod;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.stat.Stats;
import net.minecraft.text.Text;

/**
 * What Flint feels and remembers: reactions to real events, his own yes/no questions, the answers he later
 * brings up again, and stories, including one made only of things that happened in this world.
 */
final class FlintHeart {
    private static final int QUESTION_TICKS=240, MAX_BIOMES=96;
    private enum Ask {
        RAIN(FlintMind.Eye.TENDER,FlintMind.Eye.SMUG), MINING(FlintMind.Eye.STAR,FlintMind.Eye.THINK),
        NIGHT(FlintMind.Eye.STAR,FlintMind.Eye.TENDER), SEA(FlintMind.Eye.JOY,FlintMind.Eye.SMUG),
        CATS(FlintMind.Eye.HEART,FlintMind.Eye.CRY), CREEPERS(FlintMind.Eye.SURPRISE,FlintMind.Eye.STAR),
        BUILD(FlintMind.Eye.STAR,FlintMind.Eye.JOY), FISH(FlintMind.Eye.HEART,FlintMind.Eye.SMUG),
        TIRED(FlintMind.Eye.TENDER,FlintMind.Eye.JOY), FRIENDS(FlintMind.Eye.HEART,FlintMind.Eye.CRY);
        final FlintMind.Eye yes,no;
        Ask(FlintMind.Eye yes,FlintMind.Eye no){this.yes=yes;this.no=no;}
        String key(){return name().toLowerCase(java.util.Locale.ROOT);}
    }
    /** The feelings of the three beats of every tale; the last tale is Flint's diary of this world. */
    private static final FlintMind.Eye[][] TALES={
        {FlintMind.Eye.THINK,FlintMind.Eye.SURPRISE,FlintMind.Eye.JOY},
        {FlintMind.Eye.SMUG,FlintMind.Eye.DIZZY,FlintMind.Eye.SMUG},
        {FlintMind.Eye.TENDER,FlintMind.Eye.CRY,FlintMind.Eye.HEART},
        {FlintMind.Eye.STAR,FlintMind.Eye.THINK,FlintMind.Eye.STAR},
        {FlintMind.Eye.ANGRY,FlintMind.Eye.SURPRISE,FlintMind.Eye.JOY},
        {FlintMind.Eye.SLEEPY,FlintMind.Eye.STAR,FlintMind.Eye.SLEEPY}
    };
    private final FlintEntity flint;
    private final LinkedHashMap<String,Boolean> answers=new LinkedHashMap<>();
    private final LinkedHashSet<String> biomes=new LinkedHashSet<>();
    private int blocks,ores,tale;
    private long metAt=-1;
    // Not saved
    private Ask asked;
    private long nextQuestion=-1,nextLook,nextReaction,nextHealthLine,nextRecall,nextAnger,beatAt,stillSince;
    private int beat=-1,telling,level=-1,diamonds=-1,crouches;
    private long crouchFrom;
    private boolean crouched,wasRaining,wasNight,wasThunder,drowsy;
    private float health=-1;
    private net.minecraft.util.math.Vec3d ownerAt;

    FlintHeart(FlintEntity flint){this.flint=flint;}
    void countBlocks(int n){blocks+=n;}
    void countOre(){ores++;}
    boolean telling(){return beat>=0;}

    /** Reactions that matter even while Flint is busy. Returns nothing: it only changes his face and says a line. */
    void feel(ServerWorld w,PlayerEntity p,boolean quiet){
        long now=w.getTime();
        if(metAt<0)metAt=now;
        if(flint.hurtTime==9&&now>=nextAnger){
            nextAnger=now+60;
            boolean owner=flint.getAttacker()==p;
            flint.feel(owner?FlintMind.Eye.ANGRY:FlintMind.Eye.DIZZY,50);
            if(owner)words(p,"flint.feel.ouch");
        }
        float current=p.getHealth(),drop=health<0?0:health-current;
        health=current;
        if(!p.isCreative()&&now>=nextHealthLine&&(drop>=6||drop>0&&current<=6)){
            nextHealthLine=now+300;
            flint.feel(current<=6?FlintMind.Eye.CRY:FlintMind.Eye.SURPRISE,70);
            words(p,current<=6?"flint.feel.hold_on":"flint.feel.careful");
        }
        dance(w,p,now,quiet);
        if(now<nextLook)return;
        nextLook=now+10;
        if(p instanceof ServerPlayerEntity player){
            var stats=player.getStatHandler();
            int mined=stats.getStat(Stats.MINED.getOrCreateStat(Blocks.DIAMOND_ORE))+stats.getStat(Stats.MINED.getOrCreateStat(Blocks.DEEPSLATE_DIAMOND_ORE));
            if(diamonds>=0&&mined>diamonds&&!quiet){flint.feel(FlintMind.Eye.STAR,90);flint.homeLine(p,"flint.feel.diamond");nextReaction=now+100;}
            diamonds=mined;
        }
        if(level>=0&&p.experienceLevel>level&&p.experienceLevel/5>level/5&&!quiet){
            flint.feel(FlintMind.Eye.HEART,70);
            flint.homeLine(p,Text.translatable("flint.feel.level",p.experienceLevel));nextReaction=now+100;
        }
        level=p.experienceLevel;
    }
    /** Crouch quickly a few times and Flint joins in. */
    private void dance(ServerWorld w,PlayerEntity p,long now,boolean quiet){
        boolean down=p.isSneaking();
        if(down&&!crouched){
            if(now-crouchFrom>40){crouches=0;crouchFrom=now;}
            if(++crouches>=4&&!quiet&&flint.squaredDistanceTo(p)<=36&&!flint.hasJobOtherThanDeposit()&&!flint.deposit().active()){
                crouches=0;flint.feel(FlintMind.Eye.JOY,80);flint.homeLine(p,"flint.feel.dance");nextReaction=now+160;
            }
        }
        crouched=down;
    }

    /** Quiet moments only: the caller has checked that nothing urgent is happening and no question is open. */
    void idle(ServerWorld w,PlayerEntity p,boolean free){
        long now=w.getTime();
        if(beat>=0){tell(p,now,free);return;}
        if(ownerAt==null||ownerAt.squaredDistanceTo(p.getPos())>.25){ownerAt=p.getPos();stillSince=now;drowsy=false;}
        if(!free||now%10!=0||now<nextReaction)return;
        boolean raining=w.isRaining(),thunder=w.isThundering(),night=w.isNight();
        if(thunder&&!wasThunder){wasThunder=true;say(p,FlintMind.Eye.SURPRISE,"flint.feel.thunder",now);return;}
        wasThunder=thunder;
        var key=w.getBiome(p.getBlockPos()).getKey();
        if(key.isPresent()){
            var id=key.get().getValue();
            if(biomes.size()<MAX_BIOMES&&biomes.add(id.toString())&&biomes.size()>1){
                flint.feel(FlintMind.Eye.STAR,60);
                flint.homeLine(p,Text.translatable("flint.feel.new_place",Text.translatable("biome."+id.getNamespace()+"."+id.getPath())));
                nextReaction=now+200;return;
            }
            if(id.getPath().contains("ocean")&&recall(p,Ask.SEA,now))return;
        }
        boolean rainBegan=raining&&!wasRaining,nightBegan=night&&!wasNight;
        wasRaining=raining;wasNight=night;
        if(rainBegan&&recall(p,Ask.RAIN,now)||nightBegan&&recall(p,Ask.NIGHT,now))return;
        if(p.getY()<w.getSeaLevel()-20&&!w.isSkyVisible(p.getBlockPos().up())&&recall(p,Ask.MINING,now))return;
        if(!drowsy&&now-stillSince>=1200){drowsy=true;say(p,FlintMind.Eye.SLEEPY,"flint.feel.sleepy",now);return;}
        if(nextQuestion<0)nextQuestion=now+1800;
        if(now>=nextQuestion&&!raining&&flint.squaredDistanceTo(p)<=25&&now-stillSince>=30&&!drowsy)question(p,now);
    }
    private void say(PlayerEntity p,FlintMind.Eye eye,String key,long now){
        flint.feel(eye,70);words(p,key);nextReaction=now+200;
    }
    /** The same event seen by {@link FlintLife}, which has livelier Russian lines for it: one of them speaks, never both. */
    private static final java.util.Map<String,String> LIVELY=java.util.Map.of("flint.feel.ouch","offended","flint.feel.hold_on","owner.hurt",
        "flint.feel.thunder","weather.thunder","flint.feel.sleepy","owner.idle");
    private void words(PlayerEntity p,String key){
        String topic=LIVELY.get(key);
        if(topic!=null&&flint.life().speaks())flint.life().event(topic,400);
        else flint.homeLine(p,key);
    }
    /** Uses an old answer when its subject comes up. */
    private boolean recall(PlayerEntity p,Ask about,long now){
        var answer=answers.get(about.key());
        if(answer==null||now<nextRecall)return false;
        nextRecall=now+6000;
        say(p,answer?about.yes:about.no,"flint.recall."+about.key()+(answer?".yes":".no"),now);
        return true;
    }
    boolean question(PlayerEntity p,long now){
        nextQuestion=now+4800;
        for(var a:Ask.values()){
            if(answers.containsKey(a.key()))continue;
            asked=a;
            flint.feel(FlintMind.Eye.THINK,QUESTION_TICKS);
            p.sendMessage(Text.translatable("flint.ask."+a.key()),false);
            flint.homeLine(p,"flint.ask.how");
            flint.ask(FlintEntity.Question.HEART,QUESTION_TICKS);
            return true;
        }
        return false;
    }
    void answer(PlayerEntity p,boolean yes){
        if(asked==null)return;
        var a=asked;asked=null;
        answers.put(a.key(),yes);
        flint.feel(yes?a.yes:a.no,80);
        p.sendMessage(Text.translatable("flint.ask."+a.key()+(yes?".yes":".no")),false);
        nextReaction=flint.getWorld().getTime()+200;
    }
    void unanswered(){
        asked=null;
        flint.feel(FlintMind.Eye.TENDER,30);
    }

    void story(PlayerEntity p,long now){
        telling=tale%(TALES.length+1);tale++;
        beat=0;beatAt=now;
    }
    void silence(){beat=-1;}
    private void tell(PlayerEntity p,long now,boolean free){
        if(!free||flint.squaredDistanceTo(p)>100){beat=-1;return;}
        flint.getLookControl().lookAt(p,30,25);
        flint.life().heardOther(now);
        if(now<beatAt)return;
        if(telling<TALES.length){
            flint.feel(TALES[telling][beat],85);
            p.sendMessage(Text.translatable("flint.story."+telling+"."+beat),false);
        }else{
            flint.feel(new FlintMind.Eye[]{FlintMind.Eye.THINK,FlintMind.Eye.STAR,FlintMind.Eye.HEART}[beat],85);
            long days=Math.max(1,(now-metAt)/24000+1);
            p.sendMessage(switch(beat){
                case 0->Text.translatable("flint.diary.0",days,biomes.size());
                case 1->Text.translatable("flint.diary.1",blocks,ores);
                default->Text.translatable(answers.isEmpty()?"flint.diary.2":"flint.diary.2_known",answers.size());
            },false);
        }
        beatAt=now+80;
        if(++beat>2)beat=-1;
    }

    void write(NbtCompound nbt){
        var c=new NbtCompound();
        var said=new NbtCompound();
        answers.forEach(said::putBoolean);
        c.put("Answers",said);
        var seen=new NbtList();
        for(var b:biomes)seen.add(NbtString.of(b));
        c.put("Biomes",seen);
        c.putInt("Blocks",blocks);c.putInt("Ores",ores);c.putInt("Tale",tale);c.putLong("Met",metAt);
        nbt.put("FlintHeart",c);
    }
    void read(NbtCompound nbt){
        answers.clear();biomes.clear();blocks=ores=tale=0;metAt=-1;
        if(!nbt.contains("FlintHeart",10))return;
        var c=nbt.getCompound("FlintHeart");
        var said=c.getCompound("Answers");
        for(var a:Ask.values())if(said.contains(a.key()))answers.put(a.key(),said.getBoolean(a.key()));
        var seen=c.getList("Biomes",8);
        for(int i=0;i<Math.min(MAX_BIOMES,seen.size());i++)biomes.add(seen.getString(i));
        blocks=Math.max(0,c.getInt("Blocks"));ores=Math.max(0,c.getInt("Ores"));tale=Math.max(0,c.getInt("Tale"));metAt=c.getLong("Met");
    }
    //#if SMOKE
    int known(){return answers.size();}
    //#endif
}
