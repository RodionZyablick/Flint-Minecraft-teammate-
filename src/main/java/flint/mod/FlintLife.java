package flint.mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.block.BlockState;
import net.minecraft.block.CampfireBlock;
import net.minecraft.block.CropBlock;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** What makes him somebody: memory, friendship, moods, small talk and play. Everything stays inside the game. */
final class FlintLife {
    enum Mood { CALM, HAPPY, SLEEPY, SCARED, PROUD, OFFENDED }
    /** Something that happened to the two of them, and where. */
    private record Moment(String kind,String world,BlockPos pos,long time){}
    private record Reply(long at,String topic,String text,boolean chat){}

    static final int[] LEVELS={15,50,120,250};
    private static final int MOMENTS=24, FAR_PLAY_SQ=1024;
    private static final long DAY=24000;
    private static final Set<Integer> PARTY_DAYS=Set.of(3,7,10,14,21,30,40,50,75,100,150,200,250,300,365);

    private final FlintEntity flint;
    private final FlintLines lines=new FlintLines();
    // Kept with the world.
    private int friendship, level, talkative=1;
    private long metAt=-1, giftedDay=-1, givenAt=-1;
    private int toldDay;
    private boolean scanned;
    private final Set<String> firsts=new HashSet<>();
    private final List<Moment> moments=new ArrayList<>();
    // Only for now.
    private final Map<String,Long> said=new HashMap<>();
    private final Map<Moment,Long> recalled=new HashMap<>();
    private final List<Reply> replies=new ArrayList<>();
    private Mood mood=Mood.CALM;
    private long moodUntil, lastLine=-1000, nextAmbient, bubbleUntil;
    private String question;
    private long questionUntil;
    private Vec3d ownerAt, view;
    private long ownerSince, viewUntil, sneakSince=-1, fishingSince=-1, biomeSince;
    private String biome="";
    private boolean wounded, ownerDied, wasRaining, wasEating;
    private float fell;
    private int mined, chopped, placed, petted;
    private long countedFrom, pettedFrom, pointsAt=-10000;
    private boolean resting;
    private enum Game { NONE, HIDE_RUN, HIDE_WAIT, CHASE }
    private Game game=Game.NONE;
    private long gameUntil, nextHint, nextStep;
    private double lastGap;
    private Vec3d butterfly;

    FlintLife(FlintEntity flint){this.flint=flint;}

    static void broke(ServerWorld w,PlayerEntity player,BlockPos pos,BlockState state){near(w,player,life->life.broke(w,pos,state));}
    static void built(ServerWorld w,PlayerEntity player){near(w,player,life->life.placed++);}
    private static void near(ServerWorld w,PlayerEntity owner,java.util.function.Consumer<FlintLife> work){
        if(!FlintConstruction.local(w))return;
        for(var f:w.getEntitiesByType(FlintMod.flint(),f->f.isAlive()&&f.isOwner(owner)&&f.squaredDistanceTo(owner)<=576))work.accept(f.life());
    }
    static void someoneDied(LivingEntity victim,DamageSource source){
        if(!(victim.getWorld() instanceof ServerWorld w)||!FlintConstruction.local(w))return;
        if(victim instanceof ServerPlayerEntity player){
            for(var world:player.server.getWorlds())
                for(var f:world.getEntitiesByType(FlintMod.flint(),f->f.isAlive()&&player.getUuid().equals(f.getOwnerUuid()))){
                    f.life().ownerDied=true;f.life().remember("death",w,player.getBlockPos());
                }
            return;
        }
        if(!(victim instanceof Monster))return;
        if(source.getAttacker() instanceof FlintEntity f&&f.isAlive())f.life().won(w,victim);
        else if(source.getAttacker() instanceof PlayerEntity p)near(w,p,life->{
            if(life.flint.getRandom().nextInt(5)<2)life.event("fight.owner",700);
        });
    }

    // --- talking ---

    /** Lines are written in Russian; for other languages the older translated remarks stay in charge. */
    boolean speaks(){
        return flint.getOwner() instanceof ServerPlayerEntity&&FlintLines.russian();
    }
    Mood mood(){return mood;}
    int friendship(){return friendship;}
    int level(){return level;}
    int talkative(){return talkative;}
    void talkative(int value){talkative=net.minecraft.util.math.MathHelper.clamp(value,0,2);}
    boolean resting(){return resting;}
    /** A question of his own still waits for an answer in chat. */
    boolean asking(){return question!=null&&now()<=questionUntil;}
    boolean playing(){return game!=Game.NONE;}
    Vec3d view(){return view;}
    void heardOther(long now){lastLine=Math.max(lastLine,now);}

    private long now(){return flint.getWorld().getTime();}
    private boolean due(String topic,int cooldown){return now()-said.getOrDefault(topic,-1000000L)>=cooldown;}

    private boolean speak(String topic,boolean chat){
        if(!speaks()||!(flint.getOwner() instanceof ServerPlayerEntity owner))return false;
        String line=lines.pick(topic,flint.getRandom());
        if(line==null)return false;
        said.put(topic,now());
        show(topic);
        voice(owner,line,chat);
        return true;
    }
    /** His face says the same as his words. Null leaves the ordinary look alone. */
    private static FlintMind.Eye face(String topic){
        return switch(topic){
            case "chat.love","pet","gift.fish","gift.flower","gift.sweet","level.1","level.2","level.3","level.4","memory.gift","recall.gift","memory.pet","recall.pet","chat.beautiful" -> FlintMind.Eye.HEART;
            case "chat.joke","hide.found","weather.clear","flint.healed","days","mood.happy","chat.sing","chat.bored" -> FlintMind.Eye.JOY;
            case "gift.shiny","fight.win","fight.saved","butterfly","memory.diamond","recall.diamond","mood.proud","time.sunset" -> FlintMind.Eye.STAR;
            case "fight.creeper","chat.creeper","weather.thunder","owner.fire","owner.fell","mood.scared","chat.fear" -> FlintMind.Eye.SURPRISE;
            case "owner.hurt","owner.drown","owner.back","memory.death","recall.death","flint.hurt" -> FlintMind.Eye.CRY;
            case "offended","offended.talk","chat.insult" -> FlintMind.Eye.ANGRY;
            case "mood.sleepy","time.midnight","owner.sleep","chat.bye" -> FlintMind.Eye.SLEEPY;
            case "hide.start","hide.win","hide.warm","fight.owner","chat.dog","chat.howold","chat.secret","pet.enough" -> FlintMind.Eye.SMUG;
            case "chat.advice","chat.story","chat.real","chat.dream","chat.who","memory.none","owner.idle","calm.friend","ask" -> FlintMind.Eye.THINK;
            case "forgive","chat.sad","chat.thanks","chat.sorry","social.hello","social.back","chat.hello" -> FlintMind.Eye.TENDER;
            default -> topic.startsWith("first.")?FlintMind.Eye.STAR:null;
        };
    }
    private void show(String topic){
        var eye=face(topic);
        if(eye!=null)flint.feel(eye,80);
    }
    private void voice(ServerPlayerEntity owner,String line,boolean chat){
        String text=line.replace("{имя}",owner.getGameProfile().getName()).replace("{n}",Integer.toString(days()));
        lastLine=now();
        bubbleUntil=now()+60+text.length()*2L;
        flint.speak(owner,text,chat);
    }
    /** Something has just happened. */
    boolean event(String topic,int cooldown){
        return talkative>0&&!flint.isQuiet()&&now()-lastLine>=90&&due(topic,cooldown)&&speak(topic,false);
    }
    /** Worth interrupting anything for. */
    private boolean urgent(String topic,int cooldown){return now()-lastLine>=30&&due(topic,cooldown)&&speak(topic,false);}
    /** Says a line of the topic, or the older translated one where the topic cannot be used. */
    boolean instead(String topic){return speak(topic,false);}
    private void answer(String topic){
        if(!speaks())return;
        String line=lines.pick(topic,flint.getRandom());
        if(line!=null)think(topic,line);
    }
    /** A short pause, as if he had to think about it. */
    private void think(String topic,String line){replies.add(new Reply(now()+12+flint.getRandom().nextInt(16),topic,line,true));}

    private static final String[][] TALK={
        {"quieter","говори_меньше","помолчи","тише","замолчи","не_болтай","меньше_говори"},
        {"louder","говори_больше","больше_говори","поболтай","поговори","не_молчи"},
        {"play","поигра","прятк","играть","играем","давай_игра"},
        {"sorry","прости","извини","прощен","мир_"},
        {"recall","помнишь","вспомни","воспомин"},
        {"chat.joke","шутк","шути","анекдот","рассмеши"},
        {"chat.story","истори","сказк","расскажи"},
        {"chat.bye","пока","до_свидан","спокойной","доброй_ночи","мне_пора"},
        {"chat.hello","привет","здравств","здорово","хай","доброе_утро","добрый"},
        {"chat.love","люблю","обожаю","обнима","ты_мой_друг","мой_друг"},
        {"chat.insult","дурак","глуп","туп","плохой","бесполезн","идиот"},
        {"chat.sad","груст","печаль","плохо","устал","одинок"},
        {"chat.bored","скучно","чем_займ","что_делать","что_будем"},
        {"chat.fear","страшно","боюсь","боишься","жутк"},
        {"chat.creeper","крипер"},{"chat.dog","собак","волк","пес","пса"},
        {"chat.secret","секрет","тайн"},{"chat.sing","спой","песн","пой"},
        {"chat.dream","мечта","сон","снит","снил"},{"chat.advice","совет","посоветуй","подскажи"},
        {"chat.weather","погод","дожд","солнц"},{"chat.day","сколько_дней","давно_мы","сколько_мы"},
        {"chat.howold","сколько_тебе","возраст","старый"},{"chat.beautiful","красив","милый","миленьк","пушист"},
        {"chat.real","живой","настоящ","робот","бот","нейросет"},{"chat.food","еда","ешь","есть_хочешь","голод","вкусн","печень"},
        {"chat.fish","рыб"},{"chat.who","кто_ты","ты_кто","как_тебя","зовут"},{"chat.thanks","спасибо","благодар"},
    };
    /** Small talk that is not an order. */
    void converse(ServerWorld w,ServerPlayerEntity owner,String rest){
        if(!speaks()){owner.sendMessage(net.minecraft.text.Text.translatable("flint.say.unknown"),false);return;}
        String topic="chat.other";
        found:for(var entry:TALK)for(int i=1;i<entry.length;i++)
            if(rest.contains(" "+entry[i].replace('_',' '))){topic=entry[0];break found;}
        flint.faceOwner(owner);
        switch(topic){
            case "quieter" -> {talkative(talkative-1);answer("quieter");}
            case "louder" -> {talkative(talkative+1);answer("louder");}
            case "play" -> play(w,owner);
            // Now and then a real tale with a face for every turn of it, including the diary of this world.
            case "chat.story" -> {if(mood==Mood.OFFENDED||flint.getRandom().nextInt(3)>0||!flint.tale(owner))answer(mood==Mood.OFFENDED?"offended.talk":topic);}
            case "sorry" -> {if(mood==Mood.OFFENDED)forgive();else answer("chat.sorry");}
            case "recall" -> answer(moments.isEmpty()?"memory.none":"recall."+moments.get(flint.getRandom().nextInt(moments.size())).kind);
            default -> answer(mood==Mood.OFFENDED?"offended.talk":topic);
        }
    }
    /** The owner's next words may answer his question, with or without his name. */
    boolean answered(String text){
        if(question==null||now()>questionUntil||text.isBlank())return false;
        String[] words=text.strip().split(" ");
        String asked=question;
        question=null;
        for(String option:asked.split("\\|")){
            int arrow=option.indexOf("=>");
            if(arrow<0)continue;
            for(String key:option.substring(0,arrow).strip().split(","))
                if(key.equals("*")||matches(words,key.strip())){think("chat.hello",option.substring(arrow+2).strip());gain(1);return true;}
        }
        return true;
    }
    private static boolean matches(String[] words,String key){
        if(key.contains(" "))return String.join(" ",words).contains(key);
        for(String word:words)if(key.length()<=3?word.equals(key):word.startsWith(key))return true;
        // Short stems such as "мор" and "кот" still have to match their longer forms.
        if(key.length()==3)for(String word:words)if(word.startsWith(key)&&word.length()<=6)return true;
        return false;
    }
    private void ask(ServerPlayerEntity owner){
        String line=lines.pick("ask",flint.getRandom());
        if(line==null)return;
        question=line;questionUntil=now()+900;
        show("ask");
        voice(owner,line.substring(0,line.indexOf('|')).strip(),true);
    }

    // --- feelings ---

    private void feel(Mood next,int ticks){
        if(mood==Mood.OFFENDED&&next!=Mood.OFFENDED&&now()<moodUntil&&next!=Mood.HAPPY)return;
        mood=next;moodUntil=now()+ticks;
    }
    private void gain(int points){
        friendship=net.minecraft.util.math.MathHelper.clamp(friendship+points,0,400);
        if(level<LEVELS.length&&friendship>=LEVELS[level]){
            level++;feel(Mood.HAPPY,2400);
            if(speaks()){String line=lines.pick("level."+level,flint.getRandom());if(line!=null)replies.add(new Reply(now()+60,"level."+level,line,true));}
        }
    }
    private void hearts(int n){
        if(flint.getWorld() instanceof ServerWorld w)w.spawnParticles(ParticleTypes.HEART,flint.getX(),flint.getY()+2.1,flint.getZ(),(n+1)/2,.5,.15,.5,0); // Beside the face, not over it.
    }
    void pet(PlayerEntity owner){
        long now=now();
        flint.faceOwner(owner);
        if(now-pettedFrom>600){pettedFrom=now;petted=0;}
        if(++petted>4){if(!speak("pet.enough",false))flint.praised(owner);return;}
        if(mood==Mood.OFFENDED){forgive();return;}
        feel(Mood.HAPPY,2400);
        flint.feel(FlintMind.Eye.HEART,80);hearts(5);
        flint.playSound(SoundEvents.ENTITY_CAT_PURR,.9f,1);
        if(now-pointsAt>1200){pointsAt=now;gain(2);if(flint.getWorld() instanceof ServerWorld w)remember("pet",w,flint.getBlockPos());}
        if(!speak("pet",false))flint.praised(owner);
    }
    private void forgive(){
        mood=Mood.CALM;moodUntil=0;
        flint.feel(FlintMind.Eye.TENDER,60);hearts(2);
        answer("forgive");
    }
    /** Struck by the owner. */
    void struck(){
        friendship=Math.max(0,friendship-2);
        endGame();stand();
        feel(Mood.OFFENDED,2400);
        flint.feel(FlintMind.Eye.ANGRY,70);
        flint.playSound(SoundEvents.ENTITY_CAT_HURT,.8f,1);
        urgent("offended",60);
    }
    /** Favourite things are taken from the hand; everything else opens the bag as before. */
    boolean gift(ServerWorld w,PlayerEntity owner,ItemStack held){
        String kind=held.isOf(Items.COD)||held.isOf(Items.SALMON)||held.isOf(Items.TROPICAL_FISH)||held.isOf(Items.COOKED_COD)||held.isOf(Items.COOKED_SALMON)?"gift.fish"
            :held.isIn(ItemTags.SMALL_FLOWERS)?"gift.flower"
            :held.isOf(Items.COOKIE)||held.isOf(Items.GLOW_BERRIES)||held.isOf(Items.CAKE)||held.isOf(Items.PUMPKIN_PIE)?"gift.sweet"
            :held.isOf(Items.AMETHYST_SHARD)?"gift.shiny":null;
        long day=w.getTime()/DAY;
        if(kind==null||giftedDay==day&&mood!=Mood.OFFENDED)return false;
        giftedDay=day;
        held.decrement(1);
        boolean upset=mood==Mood.OFFENDED;
        mood=Mood.CALM;feel(Mood.HAPPY,3600);gain(5);
        flint.faceOwner(owner);flint.feel(FlintMind.Eye.HEART,90);hearts(7);
        flint.heal(4);
        flint.playSound(SoundEvents.ENTITY_CAT_PURREOW,.9f,1);
        remember("gift",w,flint.getBlockPos());
        if(!speak(upset?"forgive":kind,false))flint.praised(owner);
        return true;
    }
    private void present(ServerWorld w,ServerPlayerEntity owner){
        Item[] finds=level>=3?new Item[]{Items.AMETHYST_SHARD,Items.EMERALD,Items.GLOW_BERRIES,Items.POPPY,Items.GOLD_NUGGET}
            :new Item[]{Items.POPPY,Items.DANDELION,Items.FEATHER,Items.SWEET_BERRIES,Items.STRING,Items.CORNFLOWER,Items.IRON_NUGGET};
        var stack=new ItemStack(finds[flint.getRandom().nextInt(finds.length)]);
        String line=lines.pick("gift.give",flint.getRandom());
        if(line==null)return;
        givenAt=now();
        flint.faceOwner(owner);
        var item=new ItemEntity(w,flint.getX(),flint.getEyeY()-.3,flint.getZ(),stack);
        item.setVelocity(owner.getPos().subtract(flint.getPos()).multiply(.12).add(0,.2,0));
        item.setToDefaultPickupDelay();
        w.spawnEntity(item);
        flint.swingHand(net.minecraft.util.Hand.MAIN_HAND);
        voice(owner,line.replace("{вещь}",stack.getName().getString()),false);
    }

    // --- memory ---

    int days(){return metAt<0?0:(int)((now()-metAt)/DAY);}
    boolean remembers(String kind){return moments.stream().anyMatch(m->m.kind.equals(kind));}
    private void remember(String kind,ServerWorld w,BlockPos pos){
        String world=w.getRegistryKey().getValue().toString();
        // One memory of a kind per place is enough.
        moments.removeIf(m->m.kind.equals(kind)&&m.world.equals(world)&&m.pos.getSquaredDistance(pos)<2500);
        moments.add(new Moment(kind,world,pos.toImmutable(),w.getTime()));
        if(moments.size()>MOMENTS)moments.remove(0);
    }
    private String familiar(ServerWorld w){
        String world=w.getRegistryKey().getValue().toString();
        for(var m:moments)if(m.world.equals(world)&&m.pos.getSquaredDistance(flint.getPos())<144&&w.getTime()-m.time>12000
            &&w.getTime()-recalled.getOrDefault(m,-1000000L)>2*DAY){recalled.put(m,w.getTime());return "memory."+m.kind;}
        return null;
    }
    private static final Map<String,Predicate<ItemStack>> FIRSTS=new java.util.LinkedHashMap<>();
    static {
        FIRSTS.put("diamond",s->s.isOf(Items.DIAMOND));FIRSTS.put("iron",s->s.isOf(Items.RAW_IRON)||s.isOf(Items.IRON_INGOT));
        FIRSTS.put("gold",s->s.isOf(Items.RAW_GOLD)||s.isOf(Items.GOLD_INGOT));FIRSTS.put("bed",s->s.isIn(ItemTags.BEDS));
        FIRSTS.put("shield",s->s.isOf(Items.SHIELD));FIRSTS.put("bucket",s->s.isOf(Items.BUCKET)||s.isOf(Items.WATER_BUCKET));
        FIRSTS.put("netherite",s->s.isOf(Items.NETHERITE_INGOT)||s.isOf(Items.NETHERITE_SCRAP));FIRSTS.put("elytra",s->s.isOf(Items.ELYTRA));
        FIRSTS.put("enchanted",s->s.hasEnchantments()||s.isOf(Items.ENCHANTED_BOOK));FIRSTS.put("pearl",s->s.isOf(Items.ENDER_PEARL));
        FIRSTS.put("blaze",s->s.isOf(Items.BLAZE_ROD));FIRSTS.put("totem",s->s.isOf(Items.TOTEM_OF_UNDYING));
        FIRSTS.put("emerald",s->s.isOf(Items.EMERALD));FIRSTS.put("book",s->s.isOf(Items.BOOK));FIRSTS.put("cake",s->s.isOf(Items.CAKE));
        FIRSTS.put("map",s->s.isOf(Items.MAP)||s.isOf(Items.FILLED_MAP));FIRSTS.put("saddle",s->s.isOf(Items.SADDLE));
    }
    private static boolean has(PlayerEntity owner,Predicate<ItemStack> what){
        var inventory=owner.getInventory();
        for(int i=0;i<inventory.size();i++){var stack=inventory.getStack(i);if(!stack.isEmpty()&&what.test(stack))return true;}
        return false;
    }
    private void treasures(ServerWorld w,PlayerEntity owner){
        for(var entry:FIRSTS.entrySet()){
            if(firsts.contains(entry.getKey())||!has(owner,entry.getValue()))continue;
            // Things owned before they met are no news.
            if(!scanned){firsts.add(entry.getKey());continue;}
            if(!event("first."+entry.getKey(),0))return;
            firsts.add(entry.getKey());
            if(entry.getKey().equals("diamond"))remember("diamond",w,owner.getBlockPos());
            feel(Mood.PROUD,1200);flint.delight(60);gain(1);
            return;
        }
        scanned=true;
    }
    private void broke(ServerWorld w,BlockPos pos,BlockState state){
        if(state.isIn(BlockTags.LOGS))chopped++;
        else if(state.getBlock() instanceof CropBlock crop&&crop.isMature(state))event("work.farm",3600);
        else if(FlintGather.ore(state)||state.isIn(BlockTags.PICKAXE_MINEABLE))mined++;
    }
    private void won(ServerWorld w,LivingEntity victim){
        gain(1);feel(Mood.PROUD,1200);
        remember("fight",w,flint.getBlockPos());
        event(flint.getOwner()!=null&&flint.getOwner().getHealth()<=10?"fight.saved":"fight.win",200);
    }

    // --- every half second ---

    void tick(ServerWorld w,ServerPlayerEntity owner,boolean free){
        long now=w.getTime();
        if(bubbleUntil>0&&now>=bubbleUntil){bubbleUntil=0;flint.silence();}
        if(owner==null||owner.getWorld()!=w||!owner.isAlive()||owner.isSpectator()){stand();return;}
        if(!replies.isEmpty()&&now>=replies.get(0).at){var r=replies.remove(0);show(r.topic);voice(owner,r.text,r.chat);}
        if(viewUntil<=now)view=null;
        track(owner,now);
        if((now+flint.getId())%10!=0)return;
        if(metAt<0)metAt=now;
        if(mood!=Mood.CALM&&now>=moodUntil)mood=Mood.CALM;
        long time=w.getTimeOfDay()%DAY;
        if(mood==Mood.CALM&&time>14500&&time<23000&&w.getDimension().hasSkyLight())mood=Mood.SLEEPY;
        else if(mood==Mood.SLEEPY&&(time<=14500||time>=23000))mood=Mood.CALM;
        if(now-countedFrom>1200){countedFrom=now;mined=chopped=placed=0;}
        if(flint.squaredDistanceTo(owner)>576){stand();return;}
        if(now%40<10)treasures(w,owner);
        if(danger(w,owner))return;
        if(happened(w,owner,now))return;
        rest(w,owner,free,now);
        if(free&&now-lastLine>160)ambient(w,owner,now,time);
    }
    private void track(ServerPlayerEntity owner,long now){
        if(ownerAt==null||ownerAt.squaredDistanceTo(owner.getPos())>2.25){ownerAt=owner.getPos();ownerSince=now;}
        if(owner.isOnGround()){
            if(fell>6&&owner.hurtTime>0)urgent("owner.fell",600);
            fell=0;
        }else fell=owner.isTouchingWater()||owner.isFallFlying()?0:Math.max(fell,owner.fallDistance);
        sneakSince=owner.isSneaking()?sneakSince<0?now:sneakSince:-1;
        fishingSince=owner.fishHook!=null?fishingSince<0?now:fishingSince:-1;
    }
    private boolean danger(ServerWorld w,ServerPlayerEntity owner){
        if(owner.isCreative())return false;
        if(owner.isOnFire()&&urgent("owner.fire",400))return true;
        if(owner.isSubmergedInWater()&&owner.getAir()<90&&urgent("owner.drown",600))return true;
        if(owner.getHealth()<=6&&urgent("owner.hurt",1200))return true;
        var creepers=w.getEntitiesByClass(CreeperEntity.class,owner.getBoundingBox().expand(7),c->c.isAlive()&&flint.canSee(c));
        if(!creepers.isEmpty()&&due("fight.creeper",500)){
            flint.playSound(SoundEvents.ENTITY_CAT_HISS,1,1);
            feel(Mood.SCARED,600);stand();endGame();
            return urgent("fight.creeper",500);
        }
        return false;
    }
    private boolean happened(ServerWorld w,ServerPlayerEntity owner,long now){
        if(ownerDied){
            if(!urgent("owner.back",0))return false;
            ownerDied=false;flint.faceOwner(owner);hearts(3);return true;
        }
        if(flint.getHealth()<=8&&event("flint.hurt",1800)){wounded=true;return true;}
        if(wounded&&flint.getHealth()>=flint.getMaxHealth()&&event("flint.healed",0)){wounded=false;return true;}
        int day=days();
        if(day>toldDay&&PARTY_DAYS.contains(day)&&event("days",0)){toldDay=day;gain(2);return true;}
        if(day>toldDay&&!PARTY_DAYS.contains(day)){toldDay=day;gain(2);}
        if(owner.getHungerManager().getFoodLevel()<=6&&event("owner.hungry",3600))return true;
        if(sneakSince>=0&&now-sneakSince>100&&event("owner.sneak",9000))return true;
        boolean eating=owner.isUsingItem()&&Compat.edible(owner.getActiveItem());
        boolean started=eating&&!wasEating;wasEating=eating;
        if(started&&event("owner.eat",4800))return true;
        if(fishingSince>=0&&now-fishingSince>160&&event("work.fish",3600)){remember("fishing",w,owner.getBlockPos());return true;}
        if(placed>=20&&event("work.build",2400)){placed=0;return true;}
        if(chopped>=5&&event("work.chop",3600)){chopped=0;return true;}
        if(mined>=24&&event("work.mine",2400)){mined=0;return true;}
        if(owner.isSleeping()&&owner.getSleepTimer()>=50)remember("night",w,owner.getBlockPos());
        boolean rain=w.isRaining();
        if(rain!=wasRaining){
            wasRaining=rain;
            if(!rain&&w.isSkyVisible(flint.getBlockPos().up())&&event("weather.clear",6000))return true;
        }
        return false;
    }

    private void ambient(ServerWorld w,ServerPlayerEntity owner,long now,long time){
        if(nextAmbient==0){nextAmbient=now+300+flint.getRandom().nextInt(300);return;}
        if(now<nextAmbient||talkative==0||flint.isQuiet()||mood==Mood.OFFENDED||asking()||flint.asking()||flint.heart().telling()||flint.rhythm().asking()
            ||owner.currentScreenHandler!=owner.playerScreenHandler||owner.isSleeping())return;
        var random=flint.getRandom();
        nextAmbient=now+(talkative==2?500+random.nextInt(500):900+random.nextInt(800));
        if(!speaks())return;
        String topic=familiar(w);
        if(topic==null)topic=surroundings(w,owner,now,time);
        if(topic!=null){
            speak(topic,false);
            if(topic.equals("time.sunset")&&w.isSkyVisible(flint.getBlockPos().up())){view=flint.getEyePos().add(-40,4,0);viewUntil=now+140;}
            if(topic.equals("weather.thunder"))feel(Mood.SCARED,900);
            return;
        }
        boolean close=flint.squaredDistanceTo(owner)<=25&&flint.canSee(owner);
        if(close&&friendship>=10&&now-givenAt>DAY&&random.nextInt(3)==0){present(w,owner);return;}
        if(now-ownerSince>900&&due("owner.idle",2400)){speak("owner.idle",false);return;}
        if(w.isDay()&&!w.isRaining()&&w.isSkyVisible(flint.getBlockPos().up())&&random.nextInt(6)==0&&due("butterfly",12000)){chase(w);return;}
        int dice=random.nextInt(100);
        if(close&&dice<25&&friendship>=3)ask(owner);
        else if(dice<45&&mood!=Mood.CALM)speak("mood."+mood.name().toLowerCase(java.util.Locale.ROOT),false);
        else if(dice<65&&level>=2)speak("calm.friend",false);
        else speak("calm",false);
    }

    private String surroundings(ServerWorld w,ServerPlayerEntity owner,long now,long time){
        BlockPos at=flint.getBlockPos();
        String place=place(w,at);
        if(place!=null&&due(place,12000))return place;
        String here=biome(w,at);
        if(!here.equals(biome)){biome=here;biomeSince=now;}
        if(w.getRegistryKey()!=World.OVERWORLD)return !here.isEmpty()&&due(here,3000)?here:null;
        boolean under=at.getY()<w.getSeaLevel()-6&&!w.isSkyVisible(at.up())&&w.getLightLevel(net.minecraft.world.LightType.SKY,at)==0;
        if(under){
            String cave=here.startsWith("cave.")?here:at.getY()<0?"deep":"cave";
            return due(cave,2400)?cave:null;
        }
        if(near(w,at,s->s.isIn(BlockTags.CAMPFIRES)&&s.get(CampfireBlock.LIT))&&due("fire",4000))return "fire";
        if(w.isRaining()&&w.isSkyVisible(at.up())){
            var climate=w.getBiome(at).value();
            //#if MC>=1.19.4
            var kind=climate.getPrecipitation(at);
            //#else
            var kind=climate.getPrecipitation()==net.minecraft.world.biome.Biome.Precipitation.RAIN&&!climate.doesNotSnow(at)
                ?net.minecraft.world.biome.Biome.Precipitation.SNOW:climate.getPrecipitation();
            //#endif
            String weather=w.isThundering()?"weather.thunder":kind==net.minecraft.world.biome.Biome.Precipitation.SNOW?"weather.snowfall"
                :kind==net.minecraft.world.biome.Biome.Precipitation.RAIN?"weather.rain":"";
            if(!weather.isEmpty()&&due(weather,4000))return weather;
        }
        String hour=time<1500?"time.morning":time>5500&&time<6800?"time.noon":time>11600&&time<13200?"time.sunset"
            :time>17500&&time<19000?"time.midnight":time>13600&&time<22500?"time.night":"";
        if(!hour.isEmpty()&&due(hour,10000))return hour;
        return !here.isEmpty()&&now-biomeSince>200&&due(here,14000)?here:null;
    }
    private static boolean near(ServerWorld w,BlockPos at,Predicate<BlockState> what){
        for(var p:BlockPos.iterate(at.add(-5,-2,-5),at.add(5,2,5)))if(what.test(w.getBlockState(p)))return true;
        return false;
    }
    static String biome(ServerWorld w,BlockPos at){
        var entry=w.getBiome(at);
        String id=entry.getKey().map(k->k.getValue().getPath()).orElse("");
        return switch(id){
            case "plains","sunflower_plains" -> "biome.plains";
            case "forest","windswept_forest" -> "biome.forest";
            case "birch_forest","old_growth_birch_forest" -> "biome.birch";
            case "dark_forest" -> "biome.dark_forest";
            case "cherry_grove" -> "biome.cherry";
            case "flower_forest","meadow" -> "biome.flower";
            case "desert" -> "biome.desert";
            case "swamp" -> "biome.swamp";
            case "mangrove_swamp" -> "biome.mangrove";
            case "mushroom_fields" -> "biome.mushroom";
            case "snowy_plains","ice_spikes","snowy_taiga","snowy_beach","frozen_river" -> "biome.snow";
            case "dripstone_caves" -> "cave.dripstone";
            case "lush_caves" -> "cave.lush";
            case "deep_dark" -> "cave.dark";
            case "soul_sand_valley" -> "nether.soul";
            case "basalt_deltas" -> "nether.basalt";
            case "warped_forest" -> "nether.warped";
            case "crimson_forest" -> "nether.crimson";
            // Also covers biomes of other mods that use the shared tags.
            default -> w.getRegistryKey()==World.NETHER?"nether":w.getRegistryKey()==World.END?"end"
                :entry.isIn(BiomeTags.IS_OCEAN)?"biome.ocean":entry.isIn(BiomeTags.IS_RIVER)?"biome.river":entry.isIn(BiomeTags.IS_BEACH)?"biome.beach"
                :entry.isIn(BiomeTags.IS_BADLANDS)?"biome.badlands":entry.isIn(BiomeTags.IS_SAVANNA)?"biome.savanna":entry.isIn(BiomeTags.IS_JUNGLE)?"biome.jungle"
                :entry.isIn(BiomeTags.IS_TAIGA)?"biome.taiga":entry.isIn(BiomeTags.IS_MOUNTAIN)||entry.isIn(BiomeTags.IS_HILL)?"biome.mountain"
                :entry.isIn(BiomeTags.IS_FOREST)?"biome.forest":"";
        };
    }
    private static final String[][] PLACES={{"village","place.village"},{"mineshaft","place.mineshaft"},{"fortress","place.fortress"},
        {"stronghold","place.stronghold"},{"ancient_city","place.ancient_city"},{"trial_chambers","place.trial"},{"ruined_portal","place.ruined_portal"},
        {"shipwreck","place.shipwreck"},{"pyramid","place.temple"},{"jungle_temple","place.temple"},{"igloo","place.temple"}};
    private static String place(ServerWorld w,BlockPos at){
        var accessor=w.getStructureAccessor();
        if(!accessor.hasStructureReferences(at))return null;
        //#if MC>=1.19.3
        var registry=w.getRegistryManager().get(net.minecraft.registry.RegistryKeys.STRUCTURE);
        //#else
        var registry=w.getRegistryManager().get(net.minecraft.util.registry.Registry.STRUCTURE_KEY);
        //#endif
        for(var structure:accessor.getStructureReferences(at).keySet()){
            var id=registry.getId(structure);
            if(id==null)continue;
            for(var pair:PLACES)if(id.getPath().contains(pair[0])&&accessor.getStructureAt(at,structure).hasChildren())return pair[1];
        }
        return null;
    }

    // --- sitting down together ---

    private void rest(ServerWorld w,ServerPlayerEntity owner,boolean free,long now){
        if(playing())return; // The game decides about his pose.
        boolean waiting=flint.isSitting()&&!flint.hasJobOtherThanDeposit()&&!flint.deposit().active();
        boolean together=free&&talkative>0&&now-ownerSince>240&&flint.squaredDistanceTo(owner)<=20&&!owner.isUsingItem()
            &&mood!=Mood.SCARED&&w.getEntitiesByClass(HostileEntity.class,flint.getBoundingBox().expand(12),h->h.isAlive()).isEmpty();
        boolean sit=flint.isOnGround()&&!flint.isTouchingWater()&&(waiting||together||resting&&now-ownerSince>20&&free);
        if(sit&&!resting)flint.turnTo(owner);
        resting=sit;
        flint.restPose(!sit?0:owner.isSleeping()||mood==Mood.SLEEPY&&now-ownerSince>900?2:1);
    }
    private void stand(){if(resting){resting=false;flint.restPose(0);}}
    /** Sitting beside a still owner, he does not start walking around. */
    boolean settled(){return resting&&!flint.isSitting();}
    void getUp(){stand();ownerSince=now();}

    // --- games ---

    void play(ServerWorld w,ServerPlayerEntity owner){
        if(playing())return;
        if(mood==Mood.OFFENDED){answer("offended.talk");return;}
        if(!flint.freeToPlay()){flint.homeLine(owner,"flint.menu.busy");return;}
        BlockPos spot=hidingPlace(w,owner);
        //#if SMOKE
        FlintSmoke.say("hides at "+spot);
        //#endif
        if(spot==null){if(!speak("hide.nowhere",true))flint.homeLine(owner,"flint.play.nowhere");return;}
        var path=flint.getNavigation().findPathTo(spot,0);
        flint.prepareGather();stand();
        flint.getNavigation().startMovingAlong(path,1.35);
        game=Game.HIDE_RUN;gameUntil=now()+260;
        if(!speak("hide.start",true))flint.homeLine(owner,"flint.play.start");
    }
    private BlockPos hidingPlace(ServerWorld w,PlayerEntity owner){
        var random=flint.getRandom();
        int tries=0;
        for(int i=0;i<2000&&tries<12;i++){
            var p=owner.getBlockPos().add(random.nextInt(29)-14,random.nextInt(5)-2,random.nextInt(29)-14);
            double d=owner.squaredDistanceTo(Vec3d.ofBottomCenter(p));
            if(d<30||d>200||!FlintCover.footing(w,p)||visible(w,owner,p))continue;
            tries++;
            var path=flint.getNavigation().findPathTo(p,0);
            if(path!=null&&path.reachesTarget()&&path.getLength()<=36)return p;
        }
        return null;
    }
    private static boolean visible(ServerWorld w,PlayerEntity owner,BlockPos p){
        for(double y:new double[]{.4,1,1.6})
            if(w.raycast(new net.minecraft.world.RaycastContext(owner.getEyePos(),Vec3d.ofBottomCenter(p).add(0,y,0),
                net.minecraft.world.RaycastContext.ShapeType.VISUAL,net.minecraft.world.RaycastContext.FluidHandling.NONE,owner))
                .getType()==net.minecraft.util.hit.HitResult.Type.MISS)return true;
        return false;
    }
    private void chase(ServerWorld w){
        if(!flint.freeToPlay())return;
        flint.prepareGather();stand();
        game=Game.CHASE;gameUntil=now()+160;butterfly=flint.getPos().add(2,1.3,0);nextStep=0;
        speak("butterfly",false);
    }
    void endGame(){
        if(!playing())return;
        //#if SMOKE
        FlintSmoke.say("game "+game+" ends at "+flint.getPos()+" hurt "+flint.hurtTime+" from "+new Throwable().getStackTrace()[1]);
        //#endif
        game=Game.NONE;flint.getNavigation().stop();flint.restPose(0);
    }
    void playTick(ServerWorld w,PlayerEntity p){
        long now=w.getTime();
        if(!(p instanceof ServerPlayerEntity owner)||!owner.isAlive()||owner.getWorld()!=w||flint.squaredDistanceTo(owner)>FAR_PLAY_SQ
            ||flint.hurtTime>0||owner.hurtTime>0){endGame();return;}
        var nav=flint.getNavigation();
        switch(game){
            case HIDE_RUN -> {
                if(!nav.isIdle()&&now<gameUntil)return;
                nav.stop();
                game=Game.HIDE_WAIT;gameUntil=now+1800;nextHint=now+240;lastGap=flint.distanceTo(owner);
                flint.restPose(1);
                if(!speak("hide.ready",true))flint.homeLine(owner,"flint.play.ready");
            }
            case HIDE_WAIT -> {
                double gap=flint.distanceTo(owner);
                if(gap<3.2&&owner.canSee(flint)){finishGame(w,owner,"hide.found","flint.play.found");return;}
                if(now>=gameUntil){finishGame(w,owner,"hide.win","flint.play.win");return;}
                if(now<nextHint)return;
                nextHint=now+260;
                flint.playSound(SoundEvents.ENTITY_CAT_AMBIENT,1,1);
                speak(gap<lastGap-1||gap<6?"hide.warm":"hide.cold",false);
                lastGap=gap;
            }
            case CHASE -> {
                if(now>=gameUntil||flint.squaredDistanceTo(owner)>200){endGame();return;}
                double a=now*.13;
                butterfly=butterfly.add(Math.cos(a)*.16,Math.sin(a*1.7)*.05,Math.sin(a*.8)*.16);
                w.spawnParticles(ParticleTypes.WAX_ON,butterfly.x,butterfly.y,butterfly.z,1,.03,.03,.03,0);
                flint.getLookControl().lookAt(butterfly.x,butterfly.y,butterfly.z,60,60);
                if(now<nextStep)return;
                nextStep=now+12;
                var step=BlockPos.ofFloored(butterfly.x,flint.getY(),butterfly.z);
                if(FlintCover.footing(w,step))nav.startMovingTo(butterfly.x,flint.getY(),butterfly.z,1.15);
                if(flint.isOnGround()&&flint.getRandom().nextInt(4)==0){flint.getJumpControl().setActive();flint.swingHand(net.minecraft.util.Hand.MAIN_HAND);}
            }
            default -> {}
        }
    }
    private void finishGame(ServerWorld w,ServerPlayerEntity owner,String topic,String plain){
        endGame();
        feel(Mood.HAPPY,3600);gain(3);
        flint.faceOwner(owner);flint.feel(topic.equals("hide.win")?FlintMind.Eye.SMUG:FlintMind.Eye.JOY,80);hearts(4);
        if(!speak(topic,true))flint.homeLine(owner,plain);
    }

    // --- saving ---

    void write(NbtCompound nbt){
        var me=new NbtCompound();
        me.putInt("Friendship",friendship);me.putInt("Level",level);me.putInt("Talkative",talkative);
        me.putLong("MetAt",metAt);me.putInt("ToldDay",toldDay);me.putLong("GiftedDay",giftedDay);me.putLong("GivenAt",givenAt);
        me.putBoolean("Scanned",scanned);
        var first=new NbtList();
        for(String f:firsts)first.add(NbtString.of(f));
        me.put("Firsts",first);
        var list=new NbtList();
        for(var m:moments){
            var one=new NbtCompound();
            one.putString("Kind",m.kind);one.putString("World",m.world);one.putLong("Pos",m.pos.asLong());one.putLong("Time",m.time);
            list.add(one);
        }
        me.put("Moments",list);
        me.put("Heard",lines.write());
        nbt.put("FlintLife",me);
    }
    void read(NbtCompound nbt){
        if(!nbt.contains("FlintLife",10))return;
        var me=nbt.getCompound("FlintLife");
        friendship=me.getInt("Friendship");level=net.minecraft.util.math.MathHelper.clamp(me.getInt("Level"),0,LEVELS.length);talkative(me.getInt("Talkative"));
        metAt=me.getLong("MetAt");toldDay=me.getInt("ToldDay");giftedDay=me.getLong("GiftedDay");givenAt=me.getLong("GivenAt");
        scanned=me.getBoolean("Scanned");
        firsts.clear();
        for(var f:me.getList("Firsts",8))firsts.add(f.asString());
        moments.clear();
        for(var e:me.getList("Moments",10)){
            var one=(NbtCompound)e;
            if(FlintLines.has("memory."+one.getString("Kind")))
                moments.add(new Moment(one.getString("Kind"),one.getString("World"),BlockPos.fromLong(one.getLong("Pos")),one.getLong("Time")));
        }
        lines.read(me.getCompound("Heard"));
    }
}
