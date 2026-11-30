package dev.lockoutreborn;
import com.google.gson.Gson;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.List;

public record BoardPacket(String json) implements CustomPacketPayload {
    public static final Type<BoardPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("lockoutreborn","board"));
    public static final StreamCodec<RegistryFriendlyByteBuf,BoardPacket> CODEC = new StreamCodec<>() {
        public BoardPacket decode(RegistryFriendlyByteBuf b) { return new BoardPacket(b.readUtf(131072)); }
        public void encode(RegistryFriendlyByteBuf b, BoardPacket p) { b.writeUtf(p.json,131072); }
    };
    private static final Gson GSON = new Gson();
    public record View(int size, List<Goal> goals, int[] owners, List<String> names, int[] scores, int you, int winner, boolean active, int seconds, boolean solo, int countdown) {}
    public static volatile View clientView;
    public static BoardPacket of(View v) { return new BoardPacket(GSON.toJson(v)); }
    public void accept() { clientView=GSON.fromJson(json,View.class); }
    @Override public Type<BoardPacket> type() {return TYPE;}
}
