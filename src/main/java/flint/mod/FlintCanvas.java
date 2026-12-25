package flint.mod;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** The few drawing calls both Flint screens use, over DrawContext (1.20+) or a MatrixStack (1.19.x). */
final class FlintCanvas {
    private final TextRenderer font;
    //#if MC>=1.20
    private final net.minecraft.client.gui.DrawContext raw;
    FlintCanvas(net.minecraft.client.gui.DrawContext raw,TextRenderer font){this.raw=raw;this.font=font;}
    void fill(int x1,int y1,int x2,int y2,int color){raw.fill(x1,y1,x2,y2,color);}
    void text(Text text,int x,int y,int color){raw.drawTextWithShadow(font,text,x,y,color);}
    void text(OrderedText text,int x,int y,int color){raw.drawTextWithShadow(font,text,x,y,color);}
    void centered(Text text,int x,int y,int color){raw.drawCenteredTextWithShadow(font,text,x,y,color);}
    void item(ItemStack stack,int x,int y){raw.drawItem(stack,x,y);}
    void texture(Identifier id,int x,int y,int w,int h,float u,float v,int rw,int rh,int tw,int th){
        raw.drawTexture(id,x,y,w,h,u,v,rw,rh,tw,th);
    }
    //#else
    private final net.minecraft.client.util.math.MatrixStack raw;
    FlintCanvas(net.minecraft.client.util.math.MatrixStack raw,TextRenderer font){this.raw=raw;this.font=font;}
    void fill(int x1,int y1,int x2,int y2,int color){net.minecraft.client.gui.DrawableHelper.fill(raw,x1,y1,x2,y2,color);}
    void text(Text text,int x,int y,int color){font.drawWithShadow(raw,text,x,y,color);}
    void text(OrderedText text,int x,int y,int color){font.drawWithShadow(raw,text,x,y,color);}
    void centered(Text text,int x,int y,int color){text(text,x-font.getWidth(text)/2,y,color);}
    void item(ItemStack stack,int x,int y){
        var items=net.minecraft.client.MinecraftClient.getInstance().getItemRenderer();
        //#if MC>=1.19.4
        items.renderInGui(raw,stack,x,y);
        //#else
        items.renderInGui(stack,x,y);
        //#endif
    }
    void texture(Identifier id,int x,int y,int w,int h,float u,float v,int rw,int rh,int tw,int th){
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0,id);
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1f,1f,1f,1f);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        net.minecraft.client.gui.DrawableHelper.drawTexture(raw,x,y,w,h,u,v,rw,rh,tw,th);
    }
    //#endif
}
