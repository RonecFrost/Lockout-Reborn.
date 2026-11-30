package dev.lockoutreborn;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record MatchActionPacket(String action,String mode,int size,String difficulty) implements CustomPacketPayload {
    public static final Type<MatchActionPacket> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("lockoutreborn","match_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf,MatchActionPacket> CODEC=new StreamCodec<>(){
        public MatchActionPacket decode(RegistryFriendlyByteBuf b){return new MatchActionPacket(b.readUtf(16),b.readUtf(16),b.readVarInt(),b.readUtf(16));}
        public void encode(RegistryFriendlyByteBuf b,MatchActionPacket p){b.writeUtf(p.action,16);b.writeUtf(p.mode,16);b.writeVarInt(p.size);b.writeUtf(p.difficulty,16);}
    };
    public Type<MatchActionPacket> type(){return TYPE;}
}
