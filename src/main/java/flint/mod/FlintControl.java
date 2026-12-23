package flint.mod;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

final class FlintControl {
    enum Action { FOLLOW, WAIT, BUILD, STOP, SCOUT, QUIET, TALK, BUILDER, FARMER, HOME, MARK_HOME, DEPOSIT, PICK_RESOURCE, TORCH, TAKE_CHEST, CRAFT_STICKS, CRAFT_PICK, CRAFT_TORCH, FISH, PET, PLAY }
    private static final Action[] ACTIONS=Action.values();
    record Command(int entity,int action) implements CustomPayload {
        static final Id<Command> ID=new Id<>(FlintMod.id("command"));
        static final PacketCodec<RegistryByteBuf,Command> CODEC=PacketCodec.tuple(
            PacketCodecs.VAR_INT,Command::entity,PacketCodecs.VAR_INT,Command::action,Command::new);
        @Override public Id<Command> getId(){return ID;}
    }
    static void init(){
        PayloadTypeRegistry.playC2S().register(Command.ID,Command.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Command.ID,(payload,ctx)->{
            if(payload.action()<0||payload.action()>=ACTIONS.length)return;
            var p=ctx.player();
            if(!(p.currentScreenHandler==p.playerScreenHandler))return;
            var w=p.getServerWorld();
            if(w.getEntityById(payload.entity()) instanceof FlintEntity f)
                f.act(w,p,ACTIONS[payload.action()]);
        });
    }
}
