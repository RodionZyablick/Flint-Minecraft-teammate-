package flint.mod;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.SitGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.Direction;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

public final class FlintEntity extends TameableEntity {
    private static final TrackedData<Boolean> TALKING=DataTracker.registerData(FlintEntity.class,TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> DOG_VISIT=DataTracker.registerData(FlintEntity.class,TrackedDataHandlerRegistry.BOOLEAN);
    private final FlintDogVisit dogVisit=new FlintDogVisit(this);
    private final FlintSnack snack=new FlintSnack(this);
    private static final TrackedData<Boolean> ENCLOSED=DataTracker.registerData(FlintEntity.class,TrackedDataHandlerRegistry.BOOLEAN);
    private final FlintEnclosure enclosure=new FlintEnclosure(this);
    boolean enclosureFace(){return getDataTracker().get(ENCLOSED);}
    void enclosureFace(boolean value){getDataTracker().set(ENCLOSED,value);}
    void enclosureRelief(){emote(FlintMind.Eye.TENDER,30);}
    void pauseForEnclosure(){
        dogVisit.clear();houseReaction.cancel();discovery.cancel();cover.cancel();hop.cancelPrep();
        walk.stop();stopWave();getNavigation().stop();
    }
    private final FlintLoadout loadout=new FlintLoadout(this);
    private final FlintGuard guard=new FlintGuard(this,loadout);
    private final FlintCave cave=new FlintCave(this);
    private final FlintRecovery recovery=new FlintRecovery(this);
    private static final TrackedData<String> SAYS=DataTracker.registerData(FlintEntity.class,TrackedDataHandlerRegistry.STRING);
    private static final TrackedData<Byte> REST=DataTracker.registerData(FlintEntity.class,TrackedDataHandlerRegistry.BYTE);
    private final FlintLife life=new FlintLife(this);
    FlintLife life(){return life;}
    boolean isQuiet(){return quiet;}
    String says(){return getDataTracker().get(SAYS);}
    void silence(){getDataTracker().set(SAYS,"");}
    /** 0 stands, 1 sits, 2 dozes. */
    int restPose(){return getDataTracker().get(REST);}
    void restPose(int pose){getDataTracker().set(REST,(byte)pose);}
    /** A line of his own: a bubble over the head, and the chat or the strip above the hotbar. */
    void speak(net.minecraft.server.network.ServerPlayerEntity owner,String line,boolean chat){
        getDataTracker().set(SAYS,line);
        mind.quietUntil(getWorld().getTime()+120);
        Text name=getName();
        owner.sendMessage(chat?Text.translatable("chat.type.text",name,line):Text.empty().append(name).append(": "+line),!chat);
    }
    void faceOwner(PlayerEntity owner){getLookControl().lookAt(owner,60,40);}
    void turnTo(PlayerEntity owner){
        float yaw=(float)(Math.atan2(owner.getZ()-getZ(),owner.getX()-getX())*180/Math.PI)-90f;
        setYaw(yaw);bodyYaw=yaw;headYaw=yaw;
    }
    void delight(int ticks){emote(FlintMind.Eye.DELIGHT,ticks);}
    void praised(PlayerEntity owner){homeLine(owner,Text.translatable("flint.say.praise_"+getRandom().nextInt(3)));}
    boolean freeToPlay(){return isOnGround()&&!isTouchingWater()&&!hasJobOtherThanDeposit()&&!deposit.active()&&!hasVehicle()&&!isLeashed();}
    /** Companion and owner pass through each other: he never shoves them, and nobody blocks his way to work. */
    @Override public void pushAwayFrom(net.minecraft.entity.Entity other){if(!owned(other))super.pushAwayFrom(other);}
    @Override protected void pushAway(net.minecraft.entity.Entity other){if(!owned(other))super.pushAway(other);}
    private boolean owned(net.minecraft.entity.Entity other){return other instanceof PlayerEntity p&&isOwner(p);}
    private final FlintFishing fishing=new FlintFishing(this);
    FlintFishing fishing(){return fishing;}
    private final FlintCatchUp catchUp=new FlintCatchUp();
    FlintCatchUp catchUp(){return catchUp;}
    /** Following with nothing else to do: waiting, quiet and working companions stay where they are. */
    boolean freeToFollow(){
        return !quiet&&!isSitting()&&!hasJobOtherThanDeposit()&&!deposit.active()&&!hasVehicle()&&!isLeashed();
    }
    /** Left somewhere on purpose. Some jobs also sit, but that is not the owner's wish. */
    boolean staysBehind(){
        return hasVehicle()||isLeashed()||(quiet||isSitting())&&!hasJobOtherThanDeposit()&&!deposit.active();
    }
    /** Nobody to work for any more: the owner is far away or in another dimension. */
    void dropWork(ServerWorld world){
        life.endGame();fishing.stop(null,null);rhythm.stop(null,null);heart.silence();gather.stop(world,null,null);fetch.stop(null,null);
        deposit.stop(null,null);scout.abandon();construction.abandon();
        if(walk.guiding()){walk.stop();equipStack(EquipmentSlot.MAINHAND,ItemStack.EMPTY);setSitting(false);}
    }
    void prepareCatchUp(){
        life.endGame();
        guard.clearPose();dogVisit.clear();houseReaction.cancel();discovery.cancel();cover.cancel();hop.cancelPrep();
        clearLedge();stopWave();walk.stop();getNavigation().stop();gaze=null;blockGaze=null;
    }
    @Override public boolean damage(net.minecraft.entity.damage.DamageSource source,float amount){
        if(getWorld() instanceof ServerWorld world&&FlintGuardrail.get("the shield",false,()->guard.block(world,source,amount)))return false;
        boolean hurt=super.damage(source,amount);
        if(hurt&&!getWorld().isClient){
            recovery.hurt(getWorld().getTime());
            if(source.getAttacker()!=null&&source.getAttacker()==getOwner())life.struck();
        }
        return hurt;
    }
    private final FlintAttention attention=new FlintAttention();
    private int visualDogAt;
    private static final TrackedData<Boolean> NOD=DataTracker.registerData(FlintEntity.class,TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<java.util.Optional<BlockPos>> DEPOSIT_TARGET=DataTracker.registerData(FlintEntity.class,TrackedDataHandlerRegistry.OPTIONAL_BLOCK_POS);
    private int depositPoseAt;
    void depositPose(BlockPos target){getDataTracker().set(DEPOSIT_TARGET,java.util.Optional.ofNullable(target));}
    BlockPos depositTarget(){return getDataTracker().get(DEPOSIT_TARGET).orElse(null);}
    float depositPhase(float frame){return depositTarget()!=null?Math.max(0,frame-depositPoseAt):-1f;}
    static final int NOD_TICKS=22;
    private int visualNodAt;
    private long nodUntil;
    private int visualTalkAt;
    private long talkUntil;
    private static final TrackedData<Byte> FARMER=DataTracker.registerData(FlintEntity.class,TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Byte> MINER=DataTracker.registerData(FlintEntity.class,TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Byte> BUILDER=DataTracker.registerData(FlintEntity.class,TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Byte> EYES=DataTracker.registerData(FlintEntity.class,TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Byte> RAIN_FACE=DataTracker.registerData(FlintEntity.class,TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Boolean> FACE_INTENT=DataTracker.registerData(FlintEntity.class,TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Byte> HOP=DataTracker.registerData(FlintEntity.class,TrackedDataHandlerRegistry.BYTE);
    private static final TrackedData<Boolean> WAVE=DataTracker.registerData(FlintEntity.class,TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Byte> POINT=DataTracker.registerData(FlintEntity.class,TrackedDataHandlerRegistry.BYTE);
    private final FlintDiscovery discovery=new FlintDiscovery(this);
    private int visualPointAt;
    private final FlintSocial social=new FlintSocial();
    private final FlintRest restCue=new FlintRest();
    private final FlintToolCare toolCare=new FlintToolCare(this);
    private final FlintContext context=new FlintContext();
    private long waveUntil;
    private int visualWaveAt=-100;
    private int helloVariant;
    private final FlintBag bag=new FlintBag(this);
    private final FlintMind mind=new FlintMind();
    private final FlintLessons lessons=new FlintLessons(this);
    private final FlintBuilderProgress professions=new FlintBuilderProgress();
    private final FlintConstruction construction=new FlintConstruction(this);
    private final FlintHouseReaction houseReaction=new FlintHouseReaction(this);
    private final FlintGather gather=new FlintGather(this);
    private final FlintScout scout=new FlintScout(this);
    private final FlintFetch fetch=new FlintFetch(this);
    private final FlintDeposit deposit=new FlintDeposit(this);
    private final FlintWalk walk=new FlintWalk(this);
    private final FlintCover cover=new FlintCover(this);
    private final FlintRainFace rainFace=new FlintRainFace();
    private int rainFaceAt, eyesAt;
    float eyesPhase(float frame){return Math.max(0,frame-eyesAt);}
    private final FlintJump hop=new FlintJump(this);
    private final FlintLedge ledge=new FlintLedge();
    private Vec3d ledgeSpot;
    private BlockPos home;
    private net.minecraft.util.Identifier homeDimension;
    private boolean pendingCompassSwing;
    private static final double MAX_HOME_RANGE_SQ=576;

    private boolean quiet=false;
    private long quietSince=-1;
    private long expressiveUntil=0;
    private int expression=0;
    private LivingEntity gaze;
    private Vec3d blockGaze;
    public FlintEntity(EntityType<? extends FlintEntity> type,World world){
        super(type,world);setPersistent();setPathfindingPenalty(PathNodeType.WATER,-1);
        setEquipmentDropChance(EquipmentSlot.MAINHAND,0f);
        FlintLoadout.configureDrops(this);
    }
    //#if MC>=1.20.5
    private static <T> void define(DataTracker.Builder b,TrackedData<T> key,T value){b.add(key,value);}
    @Override protected void initDataTracker(DataTracker.Builder b){
        super.initDataTracker(b);
    //#else
    private static <T> void define(DataTracker b,TrackedData<T> key,T value){b.startTracking(key,value);}
    @Override protected void initDataTracker(){
        super.initDataTracker();
        var b=getDataTracker();
    //#endif
        define(b,TALKING,false);
        define(b,SAYS,"");
        define(b,REST,(byte)0);
        define(b,NOD,false);
        define(b,ENCLOSED,false);
        define(b,DEPOSIT_TARGET,java.util.Optional.empty());
        define(b,DOG_VISIT,false);
        define(b,EYES,(byte)0);
        define(b,WAVE,false);
        define(b,HOP,(byte)0);
        define(b,RAIN_FACE,(byte)0);
        define(b,FACE_INTENT,false);
        define(b,POINT,(byte)0);
        define(b,BUILDER,(byte)0);
        define(b,FARMER,(byte)0);
        define(b,MINER,(byte)0);
    }
    @Override public void onTrackedDataSet(TrackedData<?> data) {
        super.onTrackedDataSet(data);
        if(DOG_VISIT.equals(data)&&getDataTracker().get(DOG_VISIT))visualDogAt=age;
        if(NOD.equals(data)&&getDataTracker().get(NOD))visualNodAt=age;
        if(DEPOSIT_TARGET.equals(data)&&getWorld().isClient){
            depositPoseAt=age;
            FlintChestLid.sync(this,depositTarget());
        }
        if(TALKING.equals(data)&&getDataTracker().get(TALKING))visualTalkAt=age;
        if(POINT.equals(data)&&pointArm()!=0)visualPointAt=age;
        if(RAIN_FACE.equals(data))rainFaceAt=age;
        if(EYES.equals(data))eyesAt=age;
        if(WAVE.equals(data)&&getDataTracker().get(WAVE))visualWaveAt=age;
    }
    float wavePhase(float ageInTicks){return getDataTracker().get(WAVE)?(ageInTicks-visualWaveAt)/FlintSocial.GESTURE_TICKS:-1f;}
    void pointPose(int value){getDataTracker().set(POINT,(byte)value);}
    float talkPhase(float frame){return getDataTracker().get(TALKING)?frame-visualTalkAt:-1;}
    float nodPhase(float frame){return getDataTracker().get(NOD)?frame-visualNodAt:-1f;}
    private boolean canNod(PlayerEntity p){
        return p!=null&&p.isAlive()&&!p.isSpectator()&&!quiet&&p.getWorld()==getWorld()
            &&squaredDistanceTo(p)<=16&&canSee(p)&&!getWorld().hasRain(getBlockPos().up())
            &&!(gaze instanceof HostileEntity h&&h.isAlive());
    }
    void nodAfterDeposit(PlayerEntity p){
        if(!canNod(p))return;
        stopWave();
        nodUntil=getWorld().getTime()+NOD_TICKS;
        getDataTracker().set(NOD,true);
        getLookControl().lookAt(p,35,25);
    }
    void dogPose(boolean on){getDataTracker().set(DOG_VISIT,on);}
    float dogPhase(float frame){return getDataTracker().get(DOG_VISIT)?frame-visualDogAt:-1f;}
    void startDogVisit(PlayerEntity p){
        stopWave();walk.stop();dogPose(true);emote(FlintMind.Eye.TENDER,34);
        homeLine(p,"flint.dog.hello");
    }
    int pointArm(){return getDataTracker().get(POINT);}
    float pointPhase(float renderAge){return pointArm()!=0?Math.max(0,renderAge-visualPointAt):-1;}
    void prepareDiscovery(){walk.stop();cover.cancel();hop.cancelPrep();stopWave();emote(FlintMind.Eye.CURIOUS,66);}
    void hopPose(int p){getDataTracker().set(HOP,(byte)p);}
    int hopPose(){return getDataTracker().get(HOP);}
    FlintRainFace.Beat rainBeat(){return FlintRainFace.Beat.fromByte(getDataTracker().get(RAIN_FACE));}
    float rainFrame(float renderAge){return Math.max(0,renderAge-rainFaceAt);}
    boolean weatherVisible(float renderAge){
        return rainBeat()!=FlintRainFace.Beat.DRY&&hopPose()==0&&wavePhase(renderAge)<0
            &&eyes()!=FlintMind.Eye.ALERT.id&&!getDataTracker().get(FACE_INTENT)&&depositTarget()==null;
    }
    void pauseOrdinaryForHop(){walk.stop();cover.cancel();stopWave();}
    void launchHop(int x,int z,float yaw){
        getNavigation().stop();
        setYaw(yaw);bodyYaw=yaw;
        setVelocity(.40*x,.42,.40*z);
        velocityDirty=true;
    }
    boolean midHop(){return hop.airborne();}
    public int eyes(){return getDataTracker().get(EYES);}
    public static DefaultAttributeContainer.Builder attributes(){return createMobAttributes()
        .add(EntityAttributes.GENERIC_MAX_HEALTH,24).add(EntityAttributes.GENERIC_MOVEMENT_SPEED,.26).add(EntityAttributes.GENERIC_FOLLOW_RANGE,24);}
    @Override protected void initGoals(){
        goalSelector.add(0,new SwimGoal(this));goalSelector.add(1,new SitGoal(this));
        goalSelector.add(3,new LookAtEntityGoal(this,PlayerEntity.class,7){
            @Override public boolean canStart(){return idleHead()&&super.canStart();}
            @Override public boolean shouldContinue(){return idleHead()&&super.shouldContinue();}
        });
        goalSelector.add(4,new LookAroundGoal(this){
            @Override public boolean canStart(){return idleHead()&&super.canStart();}
            @Override public boolean shouldContinue(){return idleHead()&&super.shouldContinue();}
        });
    }
    private boolean idleHead(){
        return (gaze==null||!gaze.isAlive())&&blockGaze==null&&!dogVisit.active()&&!discovery.active()
            &&!houseReaction.active()&&!deposit.active()&&!hasJobOtherThanDeposit()&&!enclosure.active()
            &&!getDataTracker().get(NOD)&&!getDataTracker().get(TALKING)&&!getDataTracker().get(WAVE)
            // A strong feeling is meant for the owner: no glancing around in the middle of it.
            &&!(getDataTracker().get(FACE_INTENT)&&eyes()>=FlintMind.Eye.DELIGHT.id);
    }
    //#if MC>=1.19.4 && MC<1.21
    // Unmapped Tameable method: the world used to look up the owner.
    @Override public net.minecraft.world.EntityView method_48926(){return getWorld();}
    //#endif
    @Override public PassiveEntity createChild(ServerWorld world,PassiveEntity mate){return null;}
    @Override public boolean isBreedingItem(ItemStack stack){return false;}
    FlintConstruction construction(){return construction;}
    FlintBag bag(){return bag;}
    FlintLoadout loadout(){return loadout;}
    @Override protected void dropInventory(){fishing.stop(null,null);guard.clearPose();super.dropInventory();loadout.drop();bag.dropAll(this);}
    FlintGather gather(){return gather;}
    FlintFetch fetch(){return fetch;}
    FlintDeposit deposit(){return deposit;}
    boolean hasJobOtherThanDeposit(){return rhythm.active()||life.playing()||fishing.active()||fetch.active()||scouting()||gather.active()||construction.active()||midHop()||walk.guiding();}
    boolean fetching(){return fetch.active()||deposit.active();}
    void prepareFetch(){houseReaction.cancel();discovery.cancel();hop.cancelPrep();cover.cancel();walk.stop();clearLedge();stopWave();setSitting(false);}
    boolean scouting(){return scout.active();}
    void scoutRecall(ServerWorld w,PlayerEntity p){if(scout.active())scout.request(w,p);}
    void pauseFollowForCover(){walk.stop();}
    void prepareScout(){houseReaction.cancel();discovery.cancel();hop.cancelPrep();cover.cancel();walk.stop();setSitting(false);}
    void prepareGather(){houseReaction.cancel();discovery.cancel();hop.cancelPrep();cover.cancel();quiet=false;walk.stop();setSitting(false);}
    boolean isGuidingHome(){return walk.guiding();}
    void prepareConstruction(){houseReaction.cancel();discovery.cancel();hop.cancelPrep();cover.cancel();quiet=false;walk.stop();setSitting(true);}
    void cancelHouseReaction(){houseReaction.cancel();}
    boolean availableForFenceOffer(){
        return !quiet&&!isSitting()&&!walk.guiding()&&!midHop()&&!fetching()&&!scouting()
            &&!gather.active()&&ledgeSpot==null&&!(gaze instanceof HostileEntity h&&h.isAlive());
    }
    void fenceIdea(PlayerEntity p,Vec3d pos){
        emote(FlintMind.Eye.CURIOUS,46);
        getLookControl().lookAt(pos.x,pos.y,pos.z,40,34);
        homeLine(p,"flint.fence.offer");
    }
    void syncBuilder(int xp,boolean active){getDataTracker().set(BUILDER,(byte)(xp+(active?16:0)));}
    int builderXp(){return getDataTracker().get(BUILDER)&15;}
    boolean builderActive(){return (getDataTracker().get(BUILDER)&16)!=0;}
    void syncFarmer(int xp,boolean active){getDataTracker().set(FARMER,(byte)(xp+(active?16:0)));}
    /** Miner experience after which Flint follows a whole vein instead of its first blocks. */
    static final int VEIN_XP=3;
    void syncMiner(int xp,boolean active){getDataTracker().set(MINER,(byte)(xp+(active?16:0)));}
    int minerXp(){return getDataTracker().get(MINER)&15;}
    boolean minerActive(){return (getDataTracker().get(MINER)&16)!=0;}
    void oreStudied(ServerWorld world,PlayerEntity owner,BlockPos pos){professions.ore(this,world,owner,pos,false);}
    int farmerXp(){return getDataTracker().get(FARMER)&15;}
    void coalOffer(PlayerEntity owner,BlockPos pos){
        stopWave();
        homeLine(owner,Text.translatable("flint.mine.offer",getWorld().getBlockState(pos).getBlock().getName()));
        emote(FlintMind.Eye.CURIOUS,42);
        getLookControl().lookAt(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,34,28);
        swingHand(Hand.MAIN_HAND);
    }
    void oreCollected(ServerWorld world,PlayerEntity owner,BlockPos last,Text ore,int blocks){
        homeLine(owner,blocks>1?Text.translatable("flint.mine.done_many",ore,blocks):Text.translatable("flint.mine.done",ore));
        for(int i=0;i<blocks;i++)heart.countOre();
        professions.ore(this,world,owner,last,true);
        emote(FlintMind.Eye.DELIGHT,50);
    }
    boolean automaticWorkEnabled(){return !quiet&&!cave.paused();}
    boolean farmerActive(){return (getDataTracker().get(FARMER)&16)!=0;}
    void cropCompleted(ServerWorld world,PlayerEntity owner,BlockPos pos){
        homeLine(owner,"flint.farm.done");
        professions.crop(this,world,owner,pos);
        emote(FlintMind.Eye.TENDER,55);
        getLookControl().lookAt(owner,40,30);
    }
    void fenceCompleted(ServerWorld world,PlayerEntity owner,BlockPos pos){
        homeLine(owner,"flint.fence.done");
        professions.fence(this,world,owner,pos);
        emote(FlintMind.Eye.TENDER,72);
        getLookControl().lookAt(owner,45,35);
        world.spawnParticles(net.minecraft.particle.ParticleTypes.HAPPY_VILLAGER,getX(),getY()+1.85,getZ(),3,.18,.1,.18,.01);
    }
    void housePleased(){emote(FlintMind.Eye.TENDER,53);}
    void houseCompleted(ServerWorld world,PlayerEntity owner,BlockPos origin,int width,int depth,int height,
                        java.util.List<BlockPos> cells){
        if(quiet||walk.guiding()||midHop())return;
        discovery.cancel();hop.cancelPrep();cover.cancel();stopWave();walk.stop();
        houseReaction.done(world,owner,origin,width,depth,height,cells);
    }
    void offerSnack(PlayerEntity player,Text line){
        emote(FlintMind.Eye.TENDER,38);
        getLookControl().lookAt(player,42,28);
        homeLine(player,line);
    }
    private boolean sameHome(World w){return homeDimension!=null&&homeDimension.equals(w.getRegistryKey().getValue());}
    private void emote(FlintMind.Eye eye,int duration){
        expressiveUntil=getWorld().getTime()+duration;
        expression=eye.id;
        getDataTracker().set(FACE_INTENT,true);
        getDataTracker().set(EYES,(byte)expression);
    }
    void homeLine(PlayerEntity p,String key){
        if(key==null)return;
        var eye=FlintMind.expressionFor(key);
        if(eye!=FlintMind.Eye.NEUTRAL)emote(eye,64);
        if(p!=null&&getWorld().getTime()<expressiveUntil&&!construction.active()&&!gather.active()){
            getLookControl().lookAt(p,45,35);
        }
        homeLine(p,Text.translatable(key));
    }
    void homeLine(PlayerEntity p,Text line){
        var now=getWorld().getTime();mind.quietUntil(now+52);life.heardOther(now);
        if(p!=null&&line!=null)p.sendMessage(line,true);
        //#if SMOKE
        FlintSmoke.say("says "+line);
        //#endif
    }
    void finishGuide(PlayerEntity p,String key){
        equipStack(EquipmentSlot.MAINHAND,ItemStack.EMPTY);setSitting(true);
        if(key!=null)homeLine(p,key);
    }
    private void useCompass(PlayerEntity p,boolean markSpot){
        World w=getWorld();
        if(markSpot){
            BlockPos mark=p.getBlockPos();
            if(!p.isOnGround()||p.isTouchingWater()||!w.getBlockState(mark.down()).isSideSolidFullSquare(w,mark.down(),Direction.UP)){
                homeLine(p,"flint.home.bad_spot");return;
            }
            if(walk.guiding()){walk.stop();finishGuide(null,null);}
            home=mark.toImmutable();homeDimension=w.getRegistryKey().getValue();
            homeLine(p,"flint.home.marked");return;
        }
        if(walk.guiding()){walk.stop();finishGuide(p,"flint.wait");return;}
        if(home==null){homeLine(p,"flint.home.unknown");return;}
        if(!sameHome(w)){homeLine(p,"flint.home.other_world");return;}
        double range=getPos().squaredDistanceTo(Vec3d.ofBottomCenter(home));
        if(range<2.25){homeLine(p,"flint.home.already");return;}
        if(range>MAX_HOME_RANGE_SQ||!w.isChunkLoaded(home)){homeLine(p,"flint.home.too_far");return;}
        if(!walk.start(home)){homeLine(p,"flint.home.blocked");return;}
        quiet=false;setSitting(false);
        equipStack(EquipmentSlot.MAINHAND,new ItemStack(Items.COMPASS));pendingCompassSwing=true;
        homeLine(p,"flint.home.go");
    }
    boolean commandAccess(PlayerEntity p){
        return isAlive()&&p.isAlive()&&!p.isSpectator()&&isOwner(p)&&
            p.getWorld()==getWorld()&&squaredDistanceTo(p)<=16&&Compat.reaches(p,this)&&p.canSee(this);
    }
    @Override public ActionResult interactMob(PlayerEntity p,Hand hand){
        if(hand!=Hand.MAIN_HAND||p.isSpectator()||(isTamed()&&!isOwner(p)))return ActionResult.PASS;
        if(!getWorld().isClient){
            if(!(getWorld() instanceof ServerWorld server)||!FlintConstruction.local(server))return ActionResult.CONSUME;
            if(!isTamed()){setOwner(p);setSitting(false);homeLine(p,"flint.greeting");}
            if(commandAccess(p)&&!p.isSneaking()&&!hasJobOtherThanDeposit()&&life.gift(server,p,p.getStackInHand(hand)))return ActionResult.CONSUME;
            if(commandAccess(p)&&!p.isSneaking()&&!deposit.active()){
                p.openHandledScreen(new net.minecraft.screen.SimpleNamedScreenHandlerFactory(
                    (id, inv, user)->new FlintLoadoutHandler(id,inv,loadout),
                    Text.translatable("flint.menu.loadout")));
            }
        }
        return ActionResult.success(getWorld().isClient);
    }
    private long nextCommand, nextTalk;
    private int talkVariant;
    private boolean hasVisibleWorkbench(ServerWorld w){
        var eye=getEyePos();
        for(var pos:BlockPos.iterateOutwards(getBlockPos(),2,1,2)){
            if(!w.isChunkLoaded(pos)||!w.getBlockState(pos).isOf(net.minecraft.block.Blocks.CRAFTING_TABLE))continue;
            var center=Vec3d.ofCenter(pos);
            if(eye.squaredDistanceTo(center)>9)continue;
            var hit=w.raycast(new net.minecraft.world.RaycastContext(eye,center,
                net.minecraft.world.RaycastContext.ShapeType.COLLIDER,net.minecraft.world.RaycastContext.FluidHandling.NONE,this));
            if(hit.getType()==net.minecraft.util.hit.HitResult.Type.BLOCK&&hit.getBlockPos().equals(pos))return true;
        }
        return false;
    }
    void act(ServerWorld w,PlayerEntity p,FlintControl.Action action){
        long tick=w.getTime();
        if(!FlintConstruction.local(w)||!commandAccess(p)||tick<nextCommand||midHop())return;
        nextCommand=tick+5;
        perform(w,p,action,tick);
    }
    /** An order heard in chat. Simple ones carry further than those that need the owner's pointing hand. */
    void told(ServerWorld w,PlayerEntity p,FlintSpeech.Order order){
        boolean near=getWorld()==w&&squaredDistanceTo(p)<=FlintSpeech.HEARING_SQ;
        if(order.intent()==FlintSpeech.Intent.COME){
            if(isSitting()||quiet||near||hasJobOtherThanDeposit()){
                fishing.stop(null,null);life.endGame();life.getUp();
                if(hasJobOtherThanDeposit()||deposit.active()){homeLine(p,"flint.menu.busy");return;}
                quiet=false;setSitting(false);cave.resume();
            }
            if(!near&&p instanceof net.minecraft.server.network.ServerPlayerEntity caller)FlintCatchUp.bring(this,caller);
            else getNavigation().startMovingTo(p,1.2);
            homeLine(p,"flint.say.come");return;
        }
        if(!near){p.sendMessage(Text.translatable("flint.say.far"),false);return;}
        if(midHop())return;
        switch(order.intent()){
            case STOP -> perform(w,p,FlintControl.Action.STOP,w.getTime());
            case WAIT -> {fishing.stop(null,null);perform(w,p,FlintControl.Action.WAIT,w.getTime());}
            case FOLLOW -> {fishing.stop(null,null);perform(w,p,FlintControl.Action.FOLLOW,w.getTime());}
            case FISH -> perform(w,p,FlintControl.Action.FISH,w.getTime());
            case HOME, SCOUT, TORCH -> {
                if(!commandAccess(p)){homeLine(p,"flint.say.closer");return;}
                perform(w,p,FlintControl.Action.valueOf(order.intent().name()),w.getTime());
            }
            case ORE, WOOD -> {
                if(p.isCreative()){homeLine(p,"flint.say.survival");return;}
                if(hasJobOtherThanDeposit()||deposit.active()){homeLine(p,"flint.menu.busy");return;}
                if(order.intent()==FlintSpeech.Intent.ORE)FlintSeek.ore(w,p,this,order.ore());
                else FlintSeek.tree(w,p,this);
            }
            case BAG -> bag.show(p);
            case STATUS -> p.sendMessage(Text.translatable("flint.say.status."+(getHealth()<=FlintGuard.RETREAT_HEALTH?"hurt":getHealth()<getMaxHealth()?"scratched":"fine"),
                (int)Math.ceil(getHealth()),(int)getMaxHealth()),false);
            case PRAISE -> life.pet(p);
            case HELP -> p.sendMessage(Text.translatable("flint.say.help"),false);
            default -> {if(p instanceof net.minecraft.server.network.ServerPlayerEntity sp)life.converse(w,sp,order.text());}
        }
    }
    private void perform(ServerWorld w,PlayerEntity p,FlintControl.Action action,long tick){
        dogVisit.clear();
        if(action!=FlintControl.Action.PICK_RESOURCE&&action!=FlintControl.Action.STOP)gather.clearResourcePick();
        if(action!=FlintControl.Action.DEPOSIT&&action!=FlintControl.Action.TAKE_CHEST&&action!=FlintControl.Action.STOP)deposit.clearPick();
        // No menu action bypasses the existing construction and scout validations.
        switch(action){
            case BUILD -> {
                if(scouting()||fetching()||gather.active()||walk.guiding()){
                    homeLine(p,"flint.menu.busy");return;
                }
                construction.confirmFromWheel(p,w);
            }
            case PICK_RESOURCE -> {if(!p.isCreative())gather.armResource(w,p);}
            case DEPOSIT -> {if(!p.isCreative())deposit.arm(w,p,false);}
            case TAKE_CHEST -> {if(!p.isCreative())deposit.arm(w,p,true);}
            case CRAFT_STICKS, CRAFT_PICK, CRAFT_TORCH -> {
                if(p.isCreative())return;
                if(hasJobOtherThanDeposit()||deposit.active()){homeLine(p,"flint.menu.busy");return;}
                boolean pick=action==FlintControl.Action.CRAFT_PICK;
                if(pick&&!hasVisibleWorkbench(w)){homeLine(p,"flint.craft.workbench");return;}
                boolean torch=action==FlintControl.Action.CRAFT_TORCH;
                if(!(torch?bag.craftTorches(w):bag.craftBasic(w,pick))){
                    homeLine(p,torch?"flint.craft.torch_needs":"flint.craft.no_space_or_material");return;
                }
                swingHand(Hand.MAIN_HAND);
                homeLine(p,torch?"flint.craft.torch_done":pick?"flint.craft.pick_done":"flint.craft.sticks_done");
            }
            case TORCH -> {
                if(hasJobOtherThanDeposit()||deposit.active()){homeLine(p,"flint.menu.busy");return;}
                FlintTorch.place(w,p,this);
            }
            case PET -> life.pet(p);
            case PLAY -> {if(p instanceof net.minecraft.server.network.ServerPlayerEntity sp)life.play(w,sp);}
            case FISH -> {
                if(hasJobOtherThanDeposit()||deposit.active()){homeLine(p,"flint.menu.busy");return;}
                fishing.start(w,p);
            }
            case STOP -> {
                if(heart.telling()){heart.silence();homeLine(p,"flint.follow");return;}
                if(question==Question.HEART){question=null;heart.unanswered();}
                if(rhythm.active()){rhythm.stop(p,"flint.rhythm.stopped");return;}
                if(life.playing()){life.endGame();homeLine(p,"flint.follow");return;}
                if(fishing.active()){fishing.stop(p,"flint.fish.done");return;}
                boolean alreadyPaused=cave.paused();
                cave.pause();
                guard.clearPose();
                boolean clearedSelection=gather.clearResourcePick();
                if(deposit.stop(p,"flint.deposit.cancel"))return;
                if(construction.cancelFromWheel(p))return;
                if(fetching()){fetch.stop(p,"flint.fetch.cancel");return;}
                if(gather.active()){gather.stop(w,p,"flint.gather.stopped");return;}
                if(scouting()){scout.request(w,p);return;}
                if(walk.guiding()){walk.stop();finishGuide(p,"flint.wait");return;}
                if(clearedSelection)homeLine(p,"flint.gather.pick_cancel");
                else if(!alreadyPaused)homeLine(p,"flint.initiative.pause");
            }
            case STORY -> {
                if(hasJobOtherThanDeposit()||deposit.active()||quiet||question!=null){homeLine(p,"flint.menu.busy");return;}
                walk.stop();heart.story(p,tick);
            }
            case SCOUT -> {if(!deposit.active())scout.request(w,p);}
            case HOME, MARK_HOME -> {
                if(construction.active()||gather.active()||fetching()||scouting()){
                    homeLine(p,"flint.menu.busy");return;
                }
                useCompass(p,action==FlintControl.Action.MARK_HOME);
            }
            case BUILDER -> professions.selectTrack(this,p,flint.mod.learning.FlintSkillTree.Track.BUILDER);
            case FARMER -> professions.selectTrack(this,p,flint.mod.learning.FlintSkillTree.Track.FARMER);
            case MINER -> professions.selectTrack(this,p,flint.mod.learning.FlintSkillTree.Track.MINER);
            case TALK -> {
                if(tick<nextTalk||construction.active()||gather.active()||scouting()||fetching()||walk.guiding()||quiet
                    ||ledgeSpot!=null||(gaze instanceof HostileEntity h&&h.isAlive()))return;
                nextTalk=tick+100;talkUntil=tick+51;
                getDataTracker().set(TALKING,true);
                var scene=FlintDialogue.decide(w.hasRain(getBlockPos().up()),
                    w.getLightLevel(getBlockPos())<=7, !bag.isEmpty());
                walk.stop();
                getLookControl().lookAt(p,40,30);
                emote(scene==FlintDialogue.Topic.DARK?FlintMind.Eye.CURIOUS:FlintMind.Eye.TENDER,64);
                p.sendMessage(Text.translatable(scene.key((talkVariant++%2==0)?"talk_a":"talk_b")),false);
            }
            case FOLLOW, WAIT, QUIET -> {
                fishing.stop(null,null);life.endGame();life.getUp();
                if(construction.active()||gather.active()||fetching()||scouting()||walk.guiding()){
                    homeLine(p,"flint.menu.busy");return;
                }
                houseReaction.cancel();discovery.cancel();hop.cancelPrep();stopWave();cover.cancel();walk.stop();
                if(action==FlintControl.Action.QUIET){
                    quiet=!quiet;quietSince=tick;setSitting(quiet);
                    gaze=null;blockGaze=null;
                    homeLine(p,quiet?"flint.quiet.on":"flint.quiet.off");
                }else{
                    quiet=false;setSitting(action==FlintControl.Action.WAIT);
                    boolean resuming=action==FlintControl.Action.FOLLOW&&cave.paused();
                    if(action==FlintControl.Action.FOLLOW)cave.resume();
                    homeLine(p,isSitting()?"flint.wait":resuming?"flint.initiative.resume":"flint.follow");
                }
            }
        }
    }
    @Override public void onDeath(net.minecraft.entity.damage.DamageSource source){
        super.onDeath(source);
        if(getWorld() instanceof ServerWorld world)FlintArrival.died(world,this);
    }
    // No bag, weapon, armor, shield, health, effects or temporary jobs here.
    NbtCompound saveContinuity(){
        NbtCompound saved=new NbtCompound();
        professions.write(saved);lessons.write(saved);heart.write(saved);life.write(saved);
        if(hasCustomName())saved.putString("FlintName",Compat.toJson(getCustomName(),getWorld()));
        return saved;
    }
    void restoreContinuity(NbtCompound saved){
        professions.read(saved);professions.sync(this);lessons.read(saved);heart.read(saved);life.read(saved);
        if(saved.contains("FlintName",8)){
            try{setCustomName(Compat.fromJson(saved.getString("FlintName"),getWorld()));}
            catch(RuntimeException ignored){/* Keep the default name if the persisted component is invalid. */}
        }
    }
    @Override public void writeCustomDataToNbt(NbtCompound nbt){
        super.writeCustomDataToNbt(nbt);professions.write(nbt);lessons.write(nbt);bag.write(nbt);loadout.write(nbt);snack.write(nbt);heart.write(nbt);life.write(nbt);
        if(quiet)nbt.putBoolean("FlintQuiet",true);
        gather.writeWheatBed(nbt);
        if(cave.paused())nbt.putBoolean("FlintCavePaused",true);
        if(home!=null&&homeDimension!=null){nbt.putLong("FlintHome",home.asLong());nbt.putString("FlintHomeDimension",homeDimension.toString());}
    }
    @Override public void readCustomDataFromNbt(NbtCompound nbt){
        super.readCustomDataFromNbt(nbt);professions.read(nbt);professions.sync(this);lessons.read(nbt);bag.read(nbt);loadout.read(nbt);snack.read(nbt);heart.read(nbt);life.read(nbt);
        quiet=nbt.getBoolean("FlintQuiet");quietSince=-1;if(quiet)setSitting(true);
        gather.readWheatBed(nbt);
        if(nbt.getBoolean("FlintCavePaused"))cave.pause();else cave.resume();
        home=nbt.contains("FlintHome",4)?BlockPos.fromLong(nbt.getLong("FlintHome")):null;
        homeDimension=net.minecraft.util.Identifier.tryParse(nbt.getString("FlintHomeDimension"));
        if(homeDimension==null)home=null;
        if(!getMainHandStack().isEmpty())equipStack(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
    }
    private MobEntity near(MobEntity old,MobEntity n){return old==null||squaredDistanceTo(n)<squaredDistanceTo(old)?n:old;}
    private void examine(World w,PlayerEntity owner){
        MobEntity creeper=null,threat=null,villager=null,animal=null;
        for(var mob:w.getEntitiesByClass(MobEntity.class,getBoundingBox().expand(8),e-> e.isAlive()&&e!=this)){
            if(squaredDistanceTo(mob)>64||!canSee(mob))continue;
            if(mob instanceof CreeperEntity)creeper=near(creeper,mob);
            else if(mob instanceof HostileEntity&&(!(mob instanceof SpiderEntity)||mob.getTarget()==owner||mob.getTarget()==this))threat=near(threat,mob);
            else if(mob instanceof VillagerEntity)villager=near(villager,mob);
            else if(FlintChatter.animal(mob)!=null)animal=near(animal,mob);
        }
        blockGaze=null;
        var pointed=quiet?null:lessons.ownerPoints(w,owner);
        if(!quiet)lessons.noticeLesson(w,owner,pointed,creeper!=null||threat!=null);
        var independent=pointed==null&&!quiet&&!walk.guiding()&&creeper==null&&threat==null?lessons.newOreAhead(w):null;
        var visible=pointed==null?independent:pointed;
        if(visible!=null)blockGaze=Vec3d.ofCenter(visible.pos());
        var cue=FlintMind.select(creeper!=null,threat!=null,visible!=null,villager!=null,animal!=null,w.getLightLevel(getBlockPos())<6,w.hasRain(getBlockPos()));
        if(cue==FlintMind.Cue.ORE&&independent!=null)cue=FlintMind.Cue.LEARNED_ORE;
        if(ledgeSpot!=null&&creeper==null&&threat==null)cue=FlintMind.Cue.LEDGE;
        cue=FlintMind.duringQuiet(cue,quiet);
        gaze=switch(cue){case CREEPER ->creeper;case THREAT ->threat;case VILLAGER ->villager;case ANIMAL ->animal;default ->null;};
        if(cue==FlintMind.Cue.LEDGE)blockGaze=ledgeSpot;
        else if(cue!=FlintMind.Cue.ORE&&cue!=FlintMind.Cue.LEARNED_ORE)blockGaze=null;
        long tick=w.getTime();
        boolean casualAnimal=cue==FlintMind.Cue.ANIMAL&&discovery.holdsAnimalLine(owner,
            !quiet&&!isSitting()&&!walk.guiding()&&!w.hasRain(getBlockPos().up()),animal);
        var topic=switch(cue){
            case ORE, LEARNED_ORE -> visible==null?null:FlintChatter.ore(visible.ore());
            case ANIMAL -> animal==null?null:FlintChatter.animal(animal);
            case VILLAGER -> FlintChatter.Topic.VILLAGER;
            default -> null;
        };
        var reaction=mind.observe(cue,tick,!owner.isSpectator()&&!casualAnimal,topic);
        if(quiet&&quietSince<0)quietSince=tick;
        int fallback=quiet&&!cue.urgent()?FlintMind.resting(true,squaredDistanceTo(owner),tick-quietSince).id:reaction.eyes();
        getDataTracker().set(EYES,(byte)(tick<expressiveUntil&&!cue.urgent()?expression:fallback));
        // He has livelier words of his own for these.
        boolean own=life.speaks()&&topic==null&&(cue==FlintMind.Cue.CREEPER||cue==FlintMind.Cue.RAIN||cue==FlintMind.Cue.DARK);
        if(reaction.line()!=null&&!own)life.heardOther(tick);
        if(reaction.line()!=null&&!own)owner.sendMessage(Text.translatable(reaction.line()),true);
    }
    private void stopWave(){
        if(getDataTracker().get(WAVE))getDataTracker().set(WAVE,false);
    }
    private void socialTick(World world,PlayerEntity owner){
        if(owner==null||!owner.isAlive()||owner.isSpectator()||owner.getWorld()!=world){
            social.tick(world.getTime(),false,0,false,false,false,false);
            stopWave();return;
        }
        double d=squaredDistanceTo(owner);
        boolean safe=!(gaze instanceof HostileEntity mob&&mob.isAlive());
        boolean normal=safe&&!enclosure.active()&&ledgeSpot==null&&!dogVisit.active()&&!quiet&&!getDataTracker().get(NOD)&&!deposit.active()&&!construction.active()&&!gather.active()&&!walk.guiding()&&!scout.active()&&!fetch.active();
        boolean seen=d<=81&&canSee(owner);
        boolean facing=false;
        if(seen&&d<=25) {
            var target=getPos().add(0,1.1,0).subtract(owner.getEyePos()).normalize();
            facing=owner.getRotationVec(1).dotProduct(target)>.965;
        }
        var cue=social.tick(world.getTime(),normal,d,seen,facing,
            owner.getMainHandStack().isEmpty()&&owner.getOffHandStack().isEmpty(),owner.isSneaking());
        if(!normal || world.getTime()>=waveUntil)stopWave();
        if(cue!=FlintSocial.Cue.NONE){
            waveUntil=world.getTime()+FlintSocial.GESTURE_TICKS;
            getDataTracker().set(WAVE,true);
            emote(FlintMind.Eye.TENDER,38);
            if(!life.instead(cue==FlintSocial.Cue.REUNION?"social.back":"social.hello"))homeLine(owner,cue==FlintSocial.Cue.REUNION?"flint.social.back":"flint.social.hello_"+Math.floorMod(helloVariant++,3));
        }
        if(getDataTracker().get(WAVE))getLookControl().lookAt(owner,38,26);
    }
    private void clearLedge(){ledge.reset();ledgeSpot=null;}
    @Override protected net.minecraft.entity.ai.pathing.EntityNavigation createNavigation(World world){
        return new FlintNavigation(this,world);
    }
    @Override public void tick(){
        super.tick();
        World w=getWorld();
        if(w.isClient)return;
        //#if SMOKE
        long began=FlintStress.now();
        //#endif
        if(w.getTime()>=restUntil){
            try{
                //#if SMOKE
                if(FlintStress.sabotage){FlintStress.sabotage=false;throw new IllegalStateException("deliberate test failure");}
                //#endif
                think(w);
            }catch(RuntimeException|LinkageError problem){recover(w,problem);}
        }
        //#if SMOKE
        FlintStress.tick(FlintStress.now()-began);
        //#endif
    }
    private long restUntil;
    /** Drops whatever he was doing and tries again in ten seconds; one bad moment must not end the world. */
    private void recover(World w,Throwable problem){
        restUntil=w.getTime()+200;
        FlintGuardrail.report("his own thinking",problem);
        for(Runnable step:new Runnable[]{()->rhythm.stop(null,null),life::endGame,()->fishing.stop(null,null),()->restPose(0),this::silence,()->construction.abort(),()->fetch.stop(null,null),()->deposit.stop(null,null),
            scout::abort,()->{if(w instanceof ServerWorld s)gather.stop(s,null,null);},hop::abort,houseReaction::cancel,discovery::cancel,cover::cancel,
            dogVisit::clear,()->enclosure.reset(true),walk::stop,heart::silence,()->getNavigation().stop(),
            ()->{question=null;gaze=null;blockGaze=null;equipStack(EquipmentSlot.MAINHAND,ItemStack.EMPTY);}})
            FlintGuardrail.run("stopping a task",step);
    }
    /** Something Flint asked; the owner answers with a nod or a shake of the head, or in the wheel. */
    enum Question { RHYTHM, FENCE, COAL, HEART }
    private Question question;
    private long questionUntil;
    private final flint.mod.learning.HeadGesture gesture=new flint.mod.learning.HeadGesture();
    void ask(Question q,int ticks){question=q;questionUntil=getWorld().getTime()+ticks;gesture.reset();}
    private void listen(ServerWorld w,PlayerEntity p){
        if(question==null)return;
        var q=question;
        if(w.getTime()>=questionUntil||squaredDistanceTo(p)>400){
            question=null;
            if(q==Question.HEART)heart.unanswered();
            return;
        }
        var answer=gesture.observe(p.getYaw(),p.getPitch());
        if(answer==flint.mod.learning.HeadGesture.Answer.NONE)return;
        settle(w,p,answer==flint.mod.learning.HeadGesture.Answer.YES);
    }
    /** His question may wait for an answer; then he does not start anything else. */
    boolean asking(){return question!=null;}
    /** "Yes" or "no" typed in chat works like a nod or a shake of the head. */
    boolean answerAloud(ServerWorld w,PlayerEntity p,String said){
        if(question==null||w!=getWorld()||squaredDistanceTo(p)>400)return false;
        String word=said.strip().split(" ")[0];
        boolean yes=java.util.Set.of("да","ага","угу","давай","конечно","ладно","хорошо","yes","yeah","yep","ok","okay","sure").contains(word);
        if(!yes&&!java.util.Set.of("нет","неа","не","no","nope","nah").contains(word))return false;
        settle(w,p,yes);return true;
    }
    boolean tale(PlayerEntity p){
        if(hasJobOtherThanDeposit()||deposit.active()||quiet||question!=null||isSitting()||heart.telling())return false;
        walk.stop();heart.story(p,getWorld().getTime());return true;
    }
    private void settle(ServerWorld w,PlayerEntity p,boolean yes){
        var q=question;question=null;
        switch(q){
            case RHYTHM -> {if(yes)rhythm.accept(w,p);else rhythm.decline(p);}
            case FENCE -> construction.answerFence(p,w,yes);
            case COAL -> {if(yes)gather.acceptCoal(w,p);else homeLine(p,"flint.rhythm.no");}
            case HEART -> heart.answer(p,yes);
        }
    }
    private final FlintRhythm rhythm=new FlintRhythm(this);
    private final FlintHeart heart=new FlintHeart(this);
    FlintRhythm rhythm(){return rhythm;}
    FlintHeart heart(){return heart;}
    FlintBuilderProgress professions(){return professions;}
    void feel(FlintMind.Eye eye,int duration){
        emote(eye,duration);
        if(!(getWorld() instanceof ServerWorld w))return;
        var spark=switch(eye){
            case HEART -> net.minecraft.particle.ParticleTypes.HEART;
            case JOY -> net.minecraft.particle.ParticleTypes.NOTE;
            case ANGRY -> net.minecraft.particle.ParticleTypes.ANGRY_VILLAGER;
            case CRY -> net.minecraft.particle.ParticleTypes.SPLASH;
            case STAR -> net.minecraft.particle.ParticleTypes.HAPPY_VILLAGER;
            default -> null;
        };
        if(spark!=null)w.spawnParticles(spark,getX(),getY()+1.95,getZ(),3,.25,.12,.25,.02);
    }
    /** The owner is looked at from many places every tick; one look every four ticks serves them all. */
    private long ownerSeenAt=-100;
    private boolean ownerSeen;
    @Override public boolean canSee(net.minecraft.entity.Entity target){
        if(getWorld().isClient||!(target instanceof PlayerEntity)||!target.getUuid().equals(getOwnerUuid()))return super.canSee(target);
        long now=getWorld().getTime();
        if(now<ownerSeenAt||now-ownerSeenAt>=4||target.getWorld()!=getWorld()){ownerSeenAt=now;ownerSeen=super.canSee(target);}
        return ownerSeen;
    }
    private void think(World w){
        guard.expire(w.getTime());
        if(getDataTracker().get(TALKING)){
            if(w.getTime()>=talkUntil||quiet||construction.active()||scouting()||fetching()||gather.active())
                getDataTracker().set(TALKING,false);
        }
        if(getDataTracker().get(FACE_INTENT)&&w.getTime()>=expressiveUntil){
            getDataTracker().set(FACE_INTENT,false);
            if(eyes()>=FlintMind.Eye.STAR.id)getDataTracker().set(EYES,(byte)0);
        }
        var beat=rainFace.tick(w.isRaining()&&w.hasRain(getBlockPos().up()));
        getDataTracker().set(RAIN_FACE,(byte)beat.ordinal());
        if(pendingCompassSwing){pendingCompassSwing=false;swingHand(Hand.MAIN_HAND);}
        PlayerEntity player=getOwner() instanceof PlayerEntity p?p:null;
        snack.observe(player);
        if(w instanceof ServerWorld lifeWorld)life.tick(lifeWorld,player instanceof net.minecraft.server.network.ServerPlayerEntity sp?sp:null,
            !hasJobOtherThanDeposit()&&!deposit.active()&&!enclosure.active()&&ledgeSpot==null&&!(gaze instanceof HostileEntity foe&&foe.isAlive()));
        if(w instanceof ServerWorld healWorld)recovery.tick(healWorld,player);
        if(enclosure.active()){
            boolean otherJob=deposit.active()||hasJobOtherThanDeposit();
            if(otherJob||quiet||isSitting()||player==null||!player.isAlive()||player.isSpectator()
                ||player.getWorld()!=w||squaredDistanceTo(player)>64)enclosure.reset(!otherJob);
        }
        if(getDataTracker().get(NOD)&&(w.getTime()>=nodUntil||!canNod(player)
            ||hasJobOtherThanDeposit()||deposit.active()))getDataTracker().set(NOD,false);
        if(dogVisit.active()&&(player==null||!player.isAlive()||player.isSpectator()||player.getWorld()!=w
            ||quiet||isSitting()||deposit.active()||hasJobOtherThanDeposit()))dogVisit.clear();
        if(w instanceof ServerWorld server&&player!=null&&player.isAlive()&&!player.isSpectator()&&player.getWorld()==w
            &&squaredDistanceTo(player)<=400&&FlintConstruction.local(server)){
            heart.feel(server,player,quiet);
            listen(server,player);
        }
        if(w instanceof ServerWorld server){
            deposit.expire(w.getTime());
            if(deposit.active()){clearLedge();socialTick(w,player);deposit.tick(server,player);return;}
            if(hop.airborne()){hop.airTick(server,player);return;}
            if(fetch.active()){clearLedge();socialTick(w,player);fetch.tick(server,player);return;}
            if(scout.active()){clearLedge();socialTick(w,player);scout.tick(server,player);return;}
            if(gather.active()){clearLedge();socialTick(w,player);gather.tick(server,player);return;}
            if(rhythm.active()){clearLedge();socialTick(w,player);rhythm.tick(server,player);return;}
            if(life.playing()){clearLedge();life.playTick(server,player);if(life.playing())return;}
            if(fishing.active()){clearLedge();fishing.tick(server,player);if(fishing.active())return;}
            construction.tick(server,player);
        }
        if(construction.active()){clearLedge();socialTick(w,player);return;}
        if(player==null||!player.isAlive()||player.isSpectator()||player.getWorld()!=w||squaredDistanceTo(player)>144){
            houseReaction.cancel();discovery.cancel();hop.cancelPrep();cover.cancel();clearLedge();walk.tick(player,home,sameHome(w));
            gaze=null;blockGaze=null;socialTick(w,player);if(eyes()!=0)getDataTracker().set(EYES,(byte)0);return;
        }
        PlayerEntity owner=player;
        boolean ledgeChanged=false;
        if(w instanceof ServerWorld world&&(age+getId())%4==0){
            boolean hadLedge=ledgeSpot!=null;
            ledgeSpot=ledge.spot(world,this,owner);
            ledgeChanged=hadLedge!=(ledgeSpot!=null);
        }
        if(ledgeChanged||(age+getId())%12==0)examine(w,owner);
        if(w instanceof ServerWorld calm){
            boolean settled=availableForFenceOffer()&&!deposit.active()&&!enclosure.active()&&!dogVisit.active()
                &&!getDataTracker().get(TALKING)&&!owner.isSleeping();
            rhythm.consider(calm,owner,settled);
            if(question==null&&!life.asking())heart.idle(calm,owner,settled&&!rhythm.asking()&&!owner.isCreative());
        }
        if(w instanceof ServerWorld guardWorld&&!cave.paused()
            &&!hasJobOtherThanDeposit()&&!deposit.active()&&!enclosure.active()
            &&guard.respond(guardWorld,owner,!quiet&&!isSitting()&&ledgeSpot==null)){
            stopWave();return;
        }
        if(life.settled()&&!hasJobOtherThanDeposit()&&!deposit.active()){
            walk.stop();stopWave();
            if(restPose()==1)getLookControl().lookAt(owner,20,20);
            return;
        }
        if(w instanceof ServerWorld caveWorld&&!quiet&&!isSitting()&&!walk.guiding()
            &&!owner.isSleeping()&&ledgeSpot==null&&!hasJobOtherThanDeposit()&&!deposit.active()
            &&!enclosure.active()&&!dogVisit.active()&&!houseReaction.active()&&!discovery.active()
            &&!getDataTracker().get(TALKING)&&cave.tick(caveWorld,owner)){
            stopWave();socialTick(w,owner);return;
        }
        // A single turn after a real success. Let new jobs/nearby danger and a departing owner take priority.
        if(expression>=FlintMind.Eye.DELIGHT.id&&w.getTime()<expressiveUntil
            &&eyes()==expression&&!walk.guiding()&&!isSitting()&&!quiet&&ledgeSpot==null&&!owner.isSleeping()
            &&!hasJobOtherThanDeposit()&&!deposit.active()&&isOnGround()
            &&squaredDistanceTo(owner)<16&&canSee(owner)&&!(gaze instanceof HostileEntity h&&h.isAlive())){
            walk.stop();
            float desired=(float)(Math.atan2(owner.getZ()-getZ(),owner.getX()-getX())*180/Math.PI)-90f;
            float yaw=net.minecraft.util.math.MathHelper.stepUnwrappedAngleTowards(getYaw(),desired,12);
            setYaw(yaw);bodyYaw=yaw;
            getLookControl().lookAt(owner,28,24);
            socialTick(w,owner);
            return;
        }
        if(w instanceof ServerWorld farmWorld&&farmerActive()&&automaticWorkEnabled()&&!isSitting()
            &&!walk.guiding()&&ledgeSpot==null&&!hasJobOtherThanDeposit()&&!enclosure.active()&&!dogVisit.active()
            &&!houseReaction.active()&&!discovery.active()&&!getDataTracker().get(TALKING)
            &&gather.considerWheat(farmWorld,owner)){stopWave();return;}
        if(w instanceof ServerWorld mineralWorld&&automaticWorkEnabled()&&!isSitting()
            &&!walk.guiding()&&ledgeSpot==null&&!hasJobOtherThanDeposit()&&!enclosure.active()&&!dogVisit.active()
            &&!houseReaction.active()&&!discovery.active()&&!getDataTracker().get(TALKING)&&blockGaze==null
            &&!(gaze instanceof HostileEntity threat&&threat.isAlive())&&gather.considerCoalOffer(mineralWorld,owner))return;
        if(w instanceof ServerWorld boxedWorld){
            if(FlintConstruction.local(boxedWorld)&&!quiet&&!isSitting()&&!walk.guiding()&&ledgeSpot==null
                &&!getDataTracker().get(TALKING)&&!getDataTracker().get(NOD)
                &&!(gaze instanceof HostileEntity h&&h.isAlive())){
                if(enclosure.tick(boxedWorld,owner)){socialTick(w,owner);return;}
            }else if(enclosure.active())enclosure.reset(true);
        }
        if(getDataTracker().get(NOD)){
            if(ledgeSpot==null&&canNod(owner)&&!walk.guiding()){
                getLookControl().lookAt(owner,35,25);
                walk.stop();
                socialTick(w,owner);
                return;
            }
            getDataTracker().set(NOD,false);
        }
        if(w instanceof ServerWorld restWorld){
            boolean close=!quiet&&!isSitting()&&!walk.guiding()&&!dogVisit.active()&&!houseReaction.active()
                &&!discovery.active()&&ledgeSpot==null&&!w.hasRain(getBlockPos().up())
                &&!getDataTracker().get(TALKING)&&!(gaze instanceof HostileEntity h&&h.isAlive())
                &&!owner.isCreative()&&squaredDistanceTo(owner)<=25&&canSee(owner)&&FlintConstruction.local(restWorld);
            var resting=restCue.tick(w.getTime(),w.getTimeOfDay(),close,owner.isSleeping());
            if(resting!=FlintRest.Cue.NONE){
                stopWave();
                boolean morning=resting==FlintRest.Cue.MORNING;
                emote(morning?FlintMind.Eye.TENDER:FlintMind.Eye.SQUINT,morning?36:60);
                if(!life.instead(morning?"time.morning":"owner.sleep"))homeLine(owner,morning?"flint.rest.morning":"flint.rest.night");
                getLookControl().lookAt(owner,28,19);
            }
            if(close&&owner.isSleeping()&&restCue.settling()&&isOnGround()){
                walk.stop();
                getLookControl().lookAt(owner,28,19);
                return;
            }
        }
        if(w instanceof ServerWorld toolWorld){
            String warning=toolCare.consider(toolWorld,owner,
                !quiet&&!isSitting()&&!walk.guiding()&&!dogVisit.active()&&!houseReaction.active()&&!discovery.active()
                &&ledgeSpot==null&&blockGaze==null&&!w.hasRain(getBlockPos().up())
                &&!getDataTracker().get(TALKING)&&!getDataTracker().get(WAVE)
                &&!(gaze instanceof HostileEntity h&&h.isAlive()));
            if(warning!=null){
                emote(FlintMind.Eye.CURIOUS,35);
                homeLine(owner,warning);
                getLookControl().lookAt(owner,30,22);
            }
        }
        if(w instanceof ServerWorld dogWorld&&dogVisit.tick(dogWorld,owner,
            !quiet&&!isSitting()&&!walk.guiding()&&!houseReaction.active()&&!discovery.active()
            &&!w.hasRain(getBlockPos().up())&&ledgeSpot==null&&blockGaze==null
            &&!getDataTracker().get(TALKING)&&!getDataTracker().get(WAVE)
            &&!(gaze instanceof HostileEntity h&&h.isAlive()))){
            socialTick(w,owner);return;
        }
        if(w instanceof ServerWorld houseWorld&&houseReaction.tick(houseWorld,owner,
            !quiet&&!walk.guiding()&&ledgeSpot==null&&!(gaze instanceof HostileEntity target&&target.isAlive())))return;
        if(w instanceof ServerWorld field&&discovery.tick(field,owner,
            !quiet&&!isSitting()&&!walk.guiding()&&!w.hasRain(getBlockPos().up())
            &&ledgeSpot==null&&!(gaze instanceof HostileEntity m&&m.isAlive())
            &&!owner.isUsingItem()&&owner.getMainHandStack().isEmpty()&&owner.getOffHandStack().isEmpty()))return;
        if(w instanceof ServerWorld snackWorld&&!quiet&&!isSitting()&&!walk.guiding()
            &&ledgeSpot==null&&gaze==null&&blockGaze==null&&!w.hasRain(getBlockPos().up())
            &&!getDataTracker().get(TALKING)&&!getDataTracker().get(WAVE)&&snack.offer(snackWorld,owner))return;
        if(w instanceof ServerWorld fenceWorld)construction.considerFence(fenceWorld,owner);
        if(w instanceof ServerWorld jumpWorld&&hop.tryJump(jumpWorld,owner,
            !quiet&&!isSitting()&&!walk.guiding()&&ledgeSpot==null&&!(gaze instanceof HostileEntity m&&m.isAlive())))return;
        boolean escapingRain=w instanceof ServerWorld server&&cover.tick(server,owner,
            !quiet&&ledgeSpot==null&&!isSitting()&&!walk.guiding()&&!(gaze instanceof HostileEntity target&&target.isAlive()));
        if(ledgeSpot!=null&&!walk.guiding())walk.stop();
        else if(!escapingRain)walk.tick(owner,home,sameHome(w));
        if(gaze==null||!gaze.isAlive())attention.clear();
        if(getDataTracker().get(TALKING)&&ledgeSpot==null&&canSee(owner)&&squaredDistanceTo(owner)<16
            &&!(gaze instanceof HostileEntity))getLookControl().lookAt(owner,40,30);
        else if(gaze!=null&&gaze.isAlive()){
            var steady=attention.update(gaze.getUuid(),gaze.getEyePos());
            getLookControl().lookAt(steady.x,steady.y,steady.z,26,14);
        }
        else if(life.view()!=null)getLookControl().lookAt(life.view().x,life.view().y,life.view().z,20,20);
        else if(blockGaze!=null)getLookControl().lookAt(blockGaze.x,blockGaze.y,blockGaze.z,30,25);
        else if(!walk.guiding()&&!escapingRain&&context.shareSpyglass(owner,this)) { /* shared sight takes priority */ }
        else if(rainBeat()==FlintRainFace.Beat.RELIEF&&!walk.guiding()&&squaredDistanceTo(owner)<42&&canSee(owner))
            getLookControl().lookAt(owner,30,24);
        socialTick(w,player);
    }
}
