package dev.lockoutreborn;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record MatchFeedbackPacket(String message,boolean success) implements CustomPacketPayload {
    public static final Type<MatchFeedbackPacket> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("lockoutreborn","match_feedback"));
    public static final StreamCodec<RegistryFriendlyByteBuf,MatchFeedbackPacket> CODEC=new StreamCodec<>(){
        public MatchFeedbackPacket decode(RegistryFriendlyByteBuf b){return new MatchFeedbackPacket(b.readUtf(2048),b.readBoolean());}
        public void encode(RegistryFriendlyByteBuf b,MatchFeedbackPacket p){b.writeUtf(p.message.length()>2048?p.message.substring(0,2048):p.message,2048);b.writeBoolean(p.success);}
    };
    public static volatile MatchFeedbackPacket latest;
    public void accept(){latest=this;}
    public Type<MatchFeedbackPacket> type(){return TYPE;}
}
