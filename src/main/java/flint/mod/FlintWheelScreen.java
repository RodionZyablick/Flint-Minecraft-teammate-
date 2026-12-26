package flint.mod;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.client.util.InputUtil;

final class FlintWheelScreen extends Screen {
    private static final int WHITE=0xffe9f1ec, DIM=0xffa9bbc0;
    private static final int[] COLORS={0xffe1b570,0xffaadd89,0xff77c0d2};
    private static final String[] ROLES={"builder","farmer","miner"};
    private static final Identifier[] RINGS={ring(0),ring(1),ring(2)};
    private static final Identifier SKIN=FlintMod.id("textures/entity/flint.png");
    private static final ItemStack[] ICONS={new ItemStack(Items.OAK_FENCE),new ItemStack(Items.WHEAT),new ItemStack(Items.IRON_PICKAXE)};
    private static final double[] ANGLES={-Math.PI/2,Math.PI/6,5*Math.PI/6};
    private final FlintEntity actor;
    private final Screen back;
    private int focus, left,top,pw,ph,cx,cy,rad,px,py,infoWidth;
    private boolean compact;
    FlintWheelScreen(FlintEntity actor,Screen back){super(t("title"));this.actor=actor;this.back=back;}
    private static Text t(String key,Object... args){return Text.translatable("flint.wheel."+key,args);}
    private static Identifier ring(int i){return FlintMod.id("textures/gui/wheel_"+i+".png");}

    @Override protected void init(){
        pw=Math.min(width-12,452);ph=Math.min(height-12,231);left=(width-pw)/2;top=(height-ph)/2;
        compact=pw<355;
        if(compact){
            cx=left+pw/2;cy=top+30+Math.max(32,Math.min(55,(ph-104)/2));rad=cy-top-30;
            px=left+12;py=cy+rad+3;infoWidth=pw-24;
        }else{
            rad=Math.min(86,Math.max(40,(ph-65)/2));cx=left+18+rad;cy=top+41+rad;
            px=cx+rad+12;py=top+48;infoWidth=left+pw-14-px;
        }
        net.minecraft.client.gui.widget.ButtonWidget.PressAction train=b->{
            if(FlintActionScreen.valid(actor,client))
                FlintActionScreen.send(actor,switch(focus){case 0->FlintControl.Action.BUILDER;case 1->FlintControl.Action.FARMER;default->FlintControl.Action.MINER;});
        };
        //#if MC>=1.19.3
        addDrawableChild(net.minecraft.client.gui.widget.ButtonWidget.builder(FlintActionScreen.t("train"),train)
            .dimensions(left+pw-124,top+4,95,20).build());
        //#else
        addDrawableChild(new net.minecraft.client.gui.widget.ButtonWidget(left+pw-124,top+4,95,20,FlintActionScreen.t("train"),train));
        //#endif

    }
    @Override public boolean shouldPause(){return false;}
    @Override public void close(){if(client!=null)client.setScreen(FlintActionScreen.valid(actor,client)?back:null);}

    @Override public void tick(){
        if(client==null||client.player==null||client.world==null||actor.isRemoved()||!actor.isAlive()
            ||!actor.isOwner(client.player)||!FlintActionScreen.valid(actor,client)){if(client!=null)client.setScreen(null);}
        if(client==null||client.player==null)return;
        for(var widget:children())if(widget instanceof net.minecraft.client.gui.widget.ButtonWidget b)b.active=!client.player.isCreative();
    }
    private int sector(double x,double y){
        double dx=x-cx,dy=y-cy,r2=dx*dx+dy*dy;
        if(r2>rad*rad*.83||r2<rad*rad*.12)return -1;
        double a=Math.atan2(dy,dx);
        for(int i=0;i<3;i++){
            double d=a-ANGLES[i];
            if(Math.abs(Math.atan2(Math.sin(d),Math.cos(d)))<Math.PI*.316)return i;
        }
        return -1;
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button!=0)return super.mouseClicked(x,y,button);
        if(x>=left+pw-26&&x<left+pw-6&&y>=top+5&&y<top+25){close();return true;}
        if(super.mouseClicked(x,y,button))return true;
        int hit=sector(x,y);if(hit<0)return false;
        choose(hit);return true;
    }
    private void choose(int i){
        if(focus==i)return;
        focus=i;
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(key==InputUtil.GLFW_KEY_TAB||key==InputUtil.GLFW_KEY_RIGHT||key==InputUtil.GLFW_KEY_DOWN){
            choose((focus+((key==InputUtil.GLFW_KEY_TAB&&(modifiers&1 /* GLFW shift mask */)!=0)?2:1))%3);return true;
        }
        if(key==InputUtil.GLFW_KEY_LEFT||key==InputUtil.GLFW_KEY_UP){choose((focus+2)%3);return true;}
        return super.keyPressed(key,scan,modifiers);
    }
    //#if MC>=1.20.2
    @Override public void renderBackground(net.minecraft.client.gui.DrawContext context,int mouseX,int mouseY,float delta){}
    //#endif
    //#if MC>=1.20
    @Override public void render(net.minecraft.client.gui.DrawContext raw,int mouseX,int mouseY,float delta){
    //#else
    @Override public void render(net.minecraft.client.util.math.MatrixStack raw,int mouseX,int mouseY,float delta){
    //#endif
        var ctx=new FlintCanvas(raw,textRenderer);
        ctx.fill(0,0,width,height,0xaf080e12);
        ctx.fill(left-1,top-1,left+pw+1,top+ph+1,0xff47605e);
        ctx.fill(left,top,left+pw,top+ph,0xff111d23);
        ctx.fill(left,top,left+pw,top+27,0xff1b2b31);
        ctx.fill(left+8,top+8,left+11,top+19,COLORS[focus]);
        ctx.text(getTitle(),left+17,top+10,WHITE);
        boolean over=mouseX>=left+pw-26&&mouseX<left+pw-6&&mouseY>=top+5&&mouseY<top+25;
        ctx.fill(left+pw-26,top+5,left+pw-6,top+25,over?0xff466362:0xff2b4147);
        ctx.centered(Text.literal("×"),left+pw-16,top+11,WHITE);
        int active=sector(mouseX,mouseY);
        int r=2*rad;
        ctx.texture(RINGS[focus],cx-rad,cy-rad,r,r,0,0,180,180,180,180);
        int side=Math.max(16,rad*2/7);
        ctx.texture(SKIN,cx-side/2,cy-side/2,side,side,8,8,8,8,64,64);
        ctx.texture(SKIN,cx-side/2,cy-side/2,side,side,40,8,8,8,64,64);
        for(int i=0;i<3;i++){
            double distance=rad*.63;
            int tx=cx+(int)Math.round(Math.cos(ANGLES[i])*distance);
            int ty=cy+(int)Math.round(Math.sin(ANGLES[i])*distance);
            ctx.item(ICONS[i],tx-8,ty-9);
            if(rad>=64)ctx.centered(t(ROLES[i]),tx,ty+10,i==active||i==focus?WHITE:DIM);
        }
        int panelBottom=top+ph-compactBottom();
        ctx.fill(px-4,py-4,px+infoWidth+4,panelBottom,0xff17262c);
        ctx.text(t(ROLES[focus]),px,py,COLORS[focus]);
        int xp=switch(focus){case 0->actor.builderXp();case 1->actor.farmerXp();default->actor.minerXp();};
        boolean training=switch(focus){case 0->actor.builderActive();case 1->actor.farmerActive();default->actor.minerActive();};
        int barY=py+32;
        ctx.text(t(training?"enabled":"disabled"),px,py+13,DIM);
        ctx.text(t("experience",xp,12),px,py+23,WHITE);
        ctx.fill(px,barY+4,px+infoWidth,barY+10,0xff364a50);
        if(xp>0)ctx.fill(px,barY+4,px+infoWidth*xp/12,barY+10,COLORS[focus]);
        for(int at:new int[]{3,7}){int tx=px+infoWidth*at/12;ctx.fill(tx,barY+3,tx+1,barY+11,0xff121c22);}
        if(panelBottom>=barY+29){
            String rank=xp>=12?"master":xp>=7?"practiced":xp>=3?"apprentice":"beginner";
            ctx.text(t(rank),px,barY+17,WHITE);
        }
        if(panelBottom>=barY+56)paragraph(ctx,t(ROLES[focus]+"_help"),barY+33,panelBottom,DIM);
        if(!compact||ph>=225)ctx.centered(t("keys"),width/2,top+ph-13,DIM);
        super.render(raw,mouseX,mouseY,delta);
    }
    private void paragraph(FlintCanvas ctx,Text text,int y,int bottom,int color){
        for(var line:textRenderer.wrapLines(text,infoWidth)){
            if(y+10>bottom)break;
            ctx.text(line,px,y,color);y+=11;
        }
    }
    private int compactBottom(){return !compact||ph>=225?22:5;}
}
