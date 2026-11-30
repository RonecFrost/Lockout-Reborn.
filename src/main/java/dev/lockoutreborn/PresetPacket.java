package dev.lockoutreborn;
import com.google.gson.Gson;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record PresetPacket(String json) implements CustomPacketPayload {
    public static final Type<PresetPacket> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("lockoutreborn","preset"));
    public static final StreamCodec<RegistryFriendlyByteBuf,PresetPacket> CODEC=new StreamCodec<>(){
        public PresetPacket decode(RegistryFriendlyByteBuf b){return new PresetPacket(b.readUtf(32767));}
        public void encode(RegistryFriendlyByteBuf b,PresetPacket p){b.writeUtf(p.json,32767);}
    };
    private static final Gson GSON=new Gson();
    public record View(Presets.Data data,boolean editable,boolean copy){}
    public static volatile View clientView;
    public static volatile String pendingCopy;
    public static PresetPacket of(Presets.Data d,boolean editable,boolean copy){return new PresetPacket(GSON.toJson(new View(d,editable,copy)));}
    public void accept(){View v=GSON.fromJson(json,View.class);clientView=v;if(v.copy())pendingCopy=Presets.export(v.data());}
    public Type<PresetPacket> type(){return TYPE;}
}
