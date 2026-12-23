package flint.mod;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.Identifier;

public final class FlintClient implements ClientModInitializer {
    private static java.lang.ref.WeakReference<net.minecraft.world.World> resourceWorld=new java.lang.ref.WeakReference<>(null);
    private static long resourceUntil;
    static void selectResourceFor(FlintControl.Action action,net.minecraft.world.World world){
        if(action==FlintControl.Action.PICK_RESOURCE){
            resourceWorld=new java.lang.ref.WeakReference<>(world);resourceUntil=world.getTime()+300;
        }else{resourceWorld.clear();resourceUntil=0;}
    }
    @Override public void onInitializeClient(){
        EntityRendererRegistry.register(FlintMod.FLINT,Renderer::new);
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player,world,hand,hit)->{
            if(world.isClient&&resourceWorld.get()==world&&world.getTime()<resourceUntil
                &&hand==net.minecraft.util.Hand.MAIN_HAND
                &&!player.isSpectator()&&!player.isCreative()
                &&FlintGather.resource(world.getBlockState(hit.getBlockPos()))){
                resourceWorld.clear();resourceUntil=0;
                return net.minecraft.util.ActionResult.SUCCESS;
            }
            return net.minecraft.util.ActionResult.PASS;
        });
        // Before mods that also use Shift + right click on creatures, such as those that carry them.
        var first=FlintMod.id("first");
        net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.addPhaseOrdering(first,net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
        net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register(first,(player,world,hand,target,hit)->{
            if(!world.isClient||hand!=net.minecraft.util.Hand.MAIN_HAND||player.isSpectator()||!player.isSneaking()
                ||!(target instanceof FlintEntity flint)||!flint.isAlive()||!flint.isOwner(player))return net.minecraft.util.ActionResult.PASS;
            var mc=net.minecraft.client.MinecraftClient.getInstance();
            if(player!=mc.player||mc.getServer()==null||mc.getNetworkHandler()==null
                ||mc.getNetworkHandler().getPlayerList().size()!=1)return net.minecraft.util.ActionResult.PASS;
            mc.setScreen(new FlintActionScreen(flint));
            return net.minecraft.util.ActionResult.CONSUME;
        });
    }

    private static final class Renderer extends MobEntityRenderer<FlintEntity,PlayerEntityModel<FlintEntity>> {
        private static final Identifier OPEN=tex("flint"), PART=tex("flint_half"), SHUT=tex("flint_shut");
        private static final Identifier[] ALERT=variants("alert"), CURIOUS=variants("curious"), UNEASY=variants("uneasy");
        private static final Identifier DELIGHT=tex("flint_delight");
        private static final Identifier SQUINT=tex("flint_joy_1");
        private static final Identifier[] TENDER=variants("tender"), FRUSTRATED=variants("sad");
        private static Identifier[] variants(String mood){
            return new Identifier[]{tex("flint_"+mood+"_0"),tex("flint_"+mood+"_1"),tex("flint_"+mood+"_2")};
        }
        private static int gazeFrame(FlintEntity e){
            float offset=net.minecraft.util.math.MathHelper.wrapDegrees(e.headYaw-e.bodyYaw);
            return offset < -13 ? 0 : offset > 13 ? 2 : 1;
        }

        private static Identifier tex(String asset){return FlintMod.id("textures/entity/"+asset+".png");}

        Renderer(EntityRendererFactory.Context c) {
            super(c,new FlintModel(c.getPart(EntityModelLayers.PLAYER_SLIM)),.45f);
            addFeature(new HeldItemFeatureRenderer<>(this,c.getHeldItemRenderer()));
            addFeature(new net.minecraft.client.render.entity.feature.ArmorFeatureRenderer<>(this,
                new net.minecraft.client.render.entity.model.BipedEntityModel<FlintEntity>(c.getPart(EntityModelLayers.PLAYER_SLIM_INNER_ARMOR)),
                new net.minecraft.client.render.entity.model.BipedEntityModel<FlintEntity>(c.getPart(EntityModelLayers.PLAYER_SLIM_OUTER_ARMOR)),
                c.getModelManager()));
        }

        @Override public void render(FlintEntity e,float yaw,float delta,net.minecraft.client.util.math.MatrixStack matrices,
                                     net.minecraft.client.render.VertexConsumerProvider buffers,int light){
            super.render(e,yaw,delta,matrices,buffers,light);
            if(!e.says().isEmpty()&&!e.isInvisible()&&dispatcher.getSquaredDistanceToCamera(e)<256)bubble(e,matrices,buffers);
        }
        /** What he has just said, over his head and always facing the player. */
        private void bubble(FlintEntity e,net.minecraft.client.util.math.MatrixStack matrices,net.minecraft.client.render.VertexConsumerProvider buffers){
            var font=getTextRenderer();
            var lines=font.wrapLines(net.minecraft.text.Text.literal(e.says()),150);
            matrices.push();
            matrices.translate(0,e.getHeight()+(e.restPose()>0?-.1:.45)+(hasLabel(e)?.3:0),0);
            matrices.multiply(dispatcher.getRotation());
            matrices.scale(.02f,-.02f,.02f);
            var place=matrices.peek().getPositionMatrix();
            float y=-10f*lines.size();
            // One dark plate, then the letters a little closer to the eye, so neither hides the other.
            int half=lines.stream().mapToInt(font::getWidth).max().orElse(0)/2+4;
            var plate=buffers.getBuffer(net.minecraft.client.render.RenderLayer.getTextBackground());
            for(float[] corner:new float[][]{{-half,y-3},{-half,1},{half,1},{half,y-3}})
                plate.vertex(place,corner[0],corner[1],0).color(0xc0141a20).light(0xf000f0);
            matrices.translate(0,0,.4f);
            place=matrices.peek().getPositionMatrix();
            for(var line:lines){
                float x=-font.getWidth(line)/2f;
                // The backdrop first, then the letters over it, the way the game draws names.
                font.draw(line,x,y,0xfffff6e0,false,place,buffers,net.minecraft.client.font.TextRenderer.TextLayerType.NORMAL,0,0xf000f0);
                y+=10;
            }
            matrices.pop();
        }
        @Override protected void setupTransforms(FlintEntity e,net.minecraft.client.util.math.MatrixStack matrices,float progress,float bodyYaw,float delta,float scale){
            super.setupTransforms(e,matrices,progress,bodyYaw,delta,scale);
            if(e.restPose()>0)matrices.translate(0,-.58,0);
        }

        @Override public Identifier getTexture(FlintEntity e) {
            if(e.restPose()==2)return SHUT;
            if(!e.enclosureFace()&&e.weatherVisible(e.age)){
                return switch(FlintRainFace.paint(e.rainBeat(),(int)e.rainFrame(e.age),e.getId())){
                    case OPEN -> OPEN;
                    case HALF -> PART;
                    case SHUT -> SHUT;
                    case SQUINT -> SQUINT;
                    case UNEASY -> UNEASY[gazeFrame(e)];
                    case TENDER -> TENDER[gazeFrame(e)];
                };
            }
            int phase=Math.floorMod(e.age+e.getId(),73+Math.floorMod(e.getId(),31));
            // Keep the approved neutral blinking sequence and fully closed eye sheet.
            return switch(phase) {
                case 0,3,4 -> PART;
                case 1,2 -> SHUT;
                default -> switch(e.enclosureFace()?FlintMind.Eye.UNEASY:FlintMind.Eye.fromId(e.eyes())) {
                    case ALERT -> ALERT[gazeFrame(e)];
                    case CURIOUS -> CURIOUS[gazeFrame(e)];
                    case DELIGHT -> DELIGHT;
                    case TENDER -> TENDER[gazeFrame(e)];
                    case UNEASY -> UNEASY[gazeFrame(e)];
                    case SQUINT -> SQUINT;
                    case FRUSTRATED -> FRUSTRATED[gazeFrame(e)];
                    default -> OPEN;
                };
            };
        }
    }

    /** Keep the regular walking and held-item animation; poses only add subtle head movement. */
    private static final class FlintModel extends PlayerEntityModel<FlintEntity> {
        FlintModel(ModelPart part){super(part,true);}

        @Override public void setAngles(FlintEntity e,float limbAngle,float limbDistance,
                                        float ageInTicks,float headYaw,float headPitch) {
            riding=e.restPose()>0;
            body.pitch=0f; // Shared renderer: clear the previous companion's lean.
            super.setAngles(e,limbAngle,limbDistance,ageInTicks,headYaw,headPitch);
            // PlayerEntityModel does not restore this additive roll on every path.
            // Assign rather than accumulate, so one rendered companion never tilts the next.
            float roll=0f;
            switch(FlintMind.Eye.fromId(e.eyes())) {
                case DELIGHT -> {head.pitch-=.075f;roll=.05f;}
                case TENDER -> {head.pitch-=.050f;roll=(e.getId()&1)==0?.095f:-.095f;}
                case SQUINT -> {head.pitch-=.080f+(float)Math.sin(ageInTicks*.18f)*.026f;
                    roll=(float)Math.sin(ageInTicks*.13f)*.034f;}
                case FRUSTRATED -> {head.pitch+=.14f;roll=(e.getId()&1)==0?.030f:-.030f;}
                default -> {}
            }
            float dog=e.dogPhase(ageInTicks);
            if(dog>=0&&dog<FlintDogVisit.LENGTH){
                float tilt=Math.min(1f,Math.min(dog/8f,Math.max(0f,(32f-dog)/8f)));
                roll+=.19f*tilt;
                head.pitch+=.09f*tilt;
            }
            float nod=e.nodPhase(ageInTicks);
            if(nod>=0&&nod<FlintEntity.NOD_TICKS){
                // Face turns toward the owner before the nod; no arm or texture changes.
                float beat=Math.max(0f,Math.min(1f,(nod-4f)/15f));
                float dip=(float)Math.sin(Math.PI*beat);
                head.pitch+=.36f*dip*dip;
            }
            float talk=e.talkPhase(ageInTicks);
            if(talk>=0&&talk<51&&limbDistance<.18f&&e.getMainHandStack().isEmpty()){
                float blend=Math.min(1f,Math.min(talk/7f,(51f-talk)/9f));
                head.pitch+=blend*(float)Math.sin(talk*.31f)*.087f;
                roll+=blend*(float)Math.sin(talk*.14f)*.095f;
                rightArm.pitch-=blend*(.30f+.12f*(float)Math.sin(talk*.22f));
                rightArm.roll+=.10f*blend;
                rightSleeve.copyTransform(rightArm);
            }
            float wave=e.wavePhase(ageInTicks);
            if(wave>=0f && wave<1f) {
                // Add a short salute over the normal locomotion and smoothly return.
                float lift=Math.min(1f,Math.min(wave/.22f,(1f-wave)/.25f));
                lift=lift*lift*(3f-2f*lift);
                rightArm.pitch += (-2.44f-rightArm.pitch)*lift;
                rightArm.roll += (.36f+(float)Math.sin(wave*27f)*.26f-rightArm.roll)*lift;
                rightSleeve.copyTransform(rightArm);
                head.pitch+=(float)Math.sin(wave*Math.PI*2)*.13f*lift;
            }
            float point=e.pointPhase(ageInTicks);
            if(point>=0&&e.getMainHandStack().isEmpty()){
                float ease=Math.min(1f,Math.min(point/5f,Math.max(0,37-point)/7f));
                boolean left=e.pointArm()<0;
                ModelPart arm=left?leftArm:rightArm;
                arm.pitch+=(-1.56f-arm.pitch)*ease;
                arm.roll+=((left?.12f:-.12f)-arm.roll)*ease;
                arm.yaw+=((left?.17f:-.17f)-arm.yaw)*ease;
                (left?leftSleeve:rightSleeve).copyTransform(arm);
            }
            if(!e.enclosureFace()&&e.weatherVisible(ageInTicks)){
                float time=e.rainFrame(ageInTicks);
                switch(e.rainBeat()){
                    case FIRST -> {
                        float flinch=Math.min(1f,time/5f)*Math.max(0f,1f-(time-8f)/21f);
                        head.pitch += .23f*flinch;
                        roll += (e.getId()%2==0?-.16f:.16f)*flinch;
                        if(limbDistance<.22f&&e.getMainHandStack().isEmpty()){
                            rightArm.pitch-=1.22f*flinch;rightArm.roll+=.22f*flinch;
                            rightSleeve.copyTransform(rightArm);
                        }
                    }
                    case WET -> {head.pitch+=.10f;roll+=(float)Math.sin(time*.11f)*.036f;}
                    case RELIEF -> {
                        float ease=Math.min(1f,time/9f)*Math.max(0f,1f-time/36f);
                        head.pitch-=.20f*ease;roll += (e.getId()%2==0?.18f:-.18f)*ease;
                    }
                    default -> {}
                }
            }
            if(e.hopPose()==1){
                head.pitch+=.12f;rightArm.pitch-=.16f;leftArm.pitch-=.16f;
                rightLeg.pitch-=.17f;leftLeg.pitch-=.17f;
            }else if(e.hopPose()==2){
                head.pitch-=.05f;rightArm.pitch-=.53f;leftArm.pitch-=.42f;
                rightLeg.pitch-=.38f;leftLeg.pitch+=.20f;
            }
            if(e.hopPose()!=0){
                rightSleeve.copyTransform(rightArm);leftSleeve.copyTransform(leftArm);
                rightPants.copyTransform(rightLeg);leftPants.copyTransform(leftLeg);
            }
            float reach=e.depositPhase(ageInTicks);
            if(reach>=0f&&reach<FlintDeposit.POSE_TICKS){
                float blend=Math.min(1f,Math.min(reach/7f,(FlintDeposit.POSE_TICKS-reach)/7f));
                blend*=blend*(3f-2f*blend);
                float work=(float)Math.sin(Math.PI*Math.max(0f,Math.min(1f,(reach-7f)/12f)));
                body.pitch+=.21f*blend;
                head.pitch+=.13f*blend;
                roll+=.055f*blend;
                rightArm.pitch+=(-1.16f-.28f*work-rightArm.pitch)*blend;
                rightArm.yaw+=(-.14f-rightArm.yaw)*blend;
                leftArm.pitch+=(-.76f+.07f*work-leftArm.pitch)*blend;
                leftArm.yaw+=(.18f-leftArm.yaw)*blend;
                jacket.copyTransform(body);
                rightSleeve.copyTransform(rightArm);
                leftSleeve.copyTransform(leftArm);
            }
            head.roll=e.enclosureFace()?-.075f:roll;
            // Resynchronize the skin overlay after adding a pose.
            hat.copyTransform(head);
        }
    }
}
