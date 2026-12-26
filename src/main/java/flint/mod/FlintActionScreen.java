package flint.mod;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import static flint.mod.FlintControl.Action.*;

final class FlintActionScreen extends Screen {
    private record Entry(String label,ItemStack icon,FlintControl.Action action,Page page){
        static Entry link(String label,Item icon,Page page){return new Entry(label,new ItemStack(icon),null,page);}
        static Entry act(String label,Item icon,FlintControl.Action a){return new Entry(label,new ItemStack(icon),a,null);}
    }
    private enum Page { MAIN, MOVE, WORK, CHEST, TALK, SKILLS }
    private static final Entry[] MAIN={
        Entry.link("rad_move",Items.FEATHER,Page.MOVE), Entry.link("rad_work",Items.IRON_PICKAXE,Page.WORK),
        Entry.link("rad_chest",Items.CHEST,Page.CHEST), Entry.link("skills",Items.BOOK,Page.SKILLS),
        Entry.link("rad_talk",Items.NOTE_BLOCK,Page.TALK), Entry.act("stop",Items.BARRIER,STOP)
    };
    private static final Entry[] MOVE={Entry.act("follow",Items.LEAD,FOLLOW),Entry.act("wait",Items.RED_BED,WAIT),
        Entry.act("scout",Items.SPYGLASS,SCOUT),Entry.act("home",Items.COMPASS,HOME),Entry.act("mark_home",Items.OAK_SIGN,MARK_HOME)};
    private static final Entry[] WORK={Entry.act("build",Items.OAK_FENCE,BUILD),
        Entry.act("resource",Items.IRON_AXE,PICK_RESOURCE),Entry.act("torch",Items.TORCH,TORCH),
        Entry.act("craft_sticks",Items.STICK,CRAFT_STICKS),Entry.act("craft_pick",Items.WOODEN_PICKAXE,CRAFT_PICK),
        Entry.act("craft_torch",Items.COAL,CRAFT_TORCH)};
    private static final Entry[] CHEST={Entry.act("rad_take",Items.HOPPER,TAKE_CHEST),Entry.act("rad_put",Items.CHEST,DEPOSIT)};
    private static final Entry[] DIALOGUE={Entry.act("talk",Items.PAPER,TALK),Entry.act("story",Items.WRITABLE_BOOK,STORY),
        Entry.act("pet",Items.HEART_OF_THE_SEA,PET),Entry.act("play",Items.LEATHER_BOOTS,PLAY),
        Entry.act("fish",Items.FISHING_ROD,FISH),Entry.act("quiet",Items.FEATHER,QUIET)};
    private static final Identifier SKIN=FlintMod.id("textures/entity/flint.png");
    private static final Identifier MARK=FlintMod.id("textures/gui/watermark.png");
    private static final Identifier[][] RINGS=new Identifier[7][];
    static {
        for(int n:new int[]{2,3,5,6}){
            RINGS[n]=new Identifier[n+1];
            for(int i=0;i<=n;i++)RINGS[n][i]=FlintMod.id("textures/gui/action/"+n+"_"+i+".png");
        }
    }
    private final FlintEntity flint;
    private Page page=Page.MAIN;
    private FlintRadialLayout layout=FlintRadialLayout.in(0,0);
    private int selection=-1;
    private boolean keyboard;
    FlintActionScreen(FlintEntity flint){super(t("title"));this.flint=flint;}
    static Text t(String key){return Text.translatable("flint.menu."+key);}
    static boolean valid(FlintEntity f,net.minecraft.client.MinecraftClient mc){
        return mc!=null&&mc.player!=null&&mc.world==f.getWorld()&&!f.isRemoved()&&f.commandAccess(mc.player);
    }
    static void send(FlintEntity f,FlintControl.Action action){
        var mc=net.minecraft.client.MinecraftClient.getInstance();
        if(mc.getServer()==null||mc.player==null)return;
        FlintClient.selectResourceFor(action,f.getWorld());
        FlintControl.submit(mc.getServer(),mc.player.getUuid(),f.getId(),action);
    }
    @Override public boolean shouldPause(){return false;}
    @Override public void tick(){if(!valid(flint,client))close();}
    @Override protected void init(){layout=FlintRadialLayout.in(width,height); selection=-1; keyboard=false;}
    private Entry[] entries(){
        return switch(page){case MOVE -> MOVE;case WORK -> WORK;case CHEST -> CHEST;case TALK -> DIALOGUE;default -> MAIN;};
    }
    private void open(Page p){page=p;selection=-1;keyboard=false;}
    private void commit(Entry e){
        if(!valid(flint,client)){close();return;}
        if(e.page==Page.SKILLS){client.setScreen(new FlintWheelScreen(flint,this));return;}
        if(e.page!=null){open(e.page);return;}
        close();send(flint,e.action);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        // Releasing the right-button gesture that opened the wheel cannot execute an action.
        if(button!=0)return false;
        var options=entries();
        int i=layout.hit(x,y,options.length);
        if(i>=0)commit(options[i]);
        else if(page!=Page.MAIN&&layout.distance(x,y)<layout.radius()*.30)open(Page.MAIN);
        else if(layout.distance(x,y)>=layout.radius()||page==Page.MAIN&&layout.distance(x,y)<layout.radius()*.30)close();
        return true;
    }
    @Override public void mouseMoved(double x,double y){keyboard=false;}
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        var options=entries();
        if(key==InputUtil.GLFW_KEY_RIGHT||key==InputUtil.GLFW_KEY_DOWN||key==InputUtil.GLFW_KEY_TAB
            ||key==InputUtil.GLFW_KEY_LEFT||key==InputUtil.GLFW_KEY_UP){
            int d=key==InputUtil.GLFW_KEY_LEFT||key==InputUtil.GLFW_KEY_UP||key==InputUtil.GLFW_KEY_TAB&&(modifiers&1)!=0?-1:1;
            selection=selection<0?(d==1?0:options.length-1):Math.floorMod(selection+d,options.length);
            keyboard=true;return true;
        }
        if(key==InputUtil.GLFW_KEY_ENTER||key==InputUtil.GLFW_KEY_SPACE){
            if(keyboard&&selection>=0)commit(options[selection]);
            return true;
        }
        if(key==InputUtil.GLFW_KEY_BACKSPACE&&page!=Page.MAIN){open(Page.MAIN);return true;}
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
        var c=new FlintCanvas(raw,textRenderer);
        c.fill(0,0,width,height,0xa30a1116);
        int cx=layout.cx(),cy=layout.cy(),rad=layout.radius(),size=rad*2;
        if(rad<38){c.centered(t("rad_small"),cx,cy,0xffeee9da);return;}
        var options=entries();
        int active=keyboard?selection:layout.hit(mouseX,mouseY,options.length);
        c.texture(RINGS[options.length][active+1],cx-rad,cy-rad,size,size,0,0,240,240,240,240);
        // Central focus stays stationary; longer translations live in the footer, not across sector boundaries.
        if(page==Page.MAIN){
            c.texture(SKIN,cx-13,cy-17,26,26,8,8,8,8,64,64);
            c.texture(SKIN,cx-13,cy-17,26,26,40,8,8,8,64,64);
        }else c.centered(t("rad_back"),cx,cy-4,0xffe9d5a3);
        for(int i=0;i<options.length;i++){
            double a=layout.angle(i,options.length);
            int x=cx+(int)Math.round(rad*.66*Math.cos(a)),y=cy+(int)Math.round(rad*.66*Math.sin(a));
            c.item(options[i].icon,x-8,y-11);
            if(rad>=65)c.centered(t(options[i].label),x,y+8,i==active?0xffffe3a7:0xffe9f2ef);
        }
        Text title=page==Page.MAIN?getTitle():t(switch(page){case MOVE -> "rad_move";case WORK -> "rad_work";case TALK -> "rad_talk";default -> "rad_chest";});
        c.centered(title,cx,cy-rad-16,0xffffe3a7);
        Text footer=active<0?t("rad_hint"):t(switch(options[active].label){case "rad_take" -> "take_chest";case "rad_put" -> "deposit";default -> options[active].label;});
        c.centered(footer,cx,cy+rad+8,0xffe9f2ef);
        // The author's mark, only where it cannot touch the wheel.
        if(cx-rad>44)c.texture(MARK,width-38,height-38,32,32,0,0,32,32,32,32);
    }
}
