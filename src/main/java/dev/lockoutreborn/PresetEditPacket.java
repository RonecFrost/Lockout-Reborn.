package dev.lockoutreborn;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Request only; server validates permissions and the catalog ID. */
public record PresetEditPacket(String id,boolean enabled) implements CustomPacketPayload {
    public static final Type<PresetEditPacket> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("lockoutreborn","preset_edit"));
    public static final StreamCodec<RegistryFriendlyByteBuf,PresetEditPacket> CODEC=new StreamCodec<>(){
        public PresetEditPacket decode(RegistryFriendlyByteBuf b){return new PresetEditPacket(b.readUtf(256),b.readBoolean());}
        public void encode(RegistryFriendlyByteBuf b,PresetEditPacket p){b.writeUtf(p.id,256);b.writeBoolean(p.enabled);}
    };
    public Type<PresetEditPacket> type(){return TYPE;}
}
