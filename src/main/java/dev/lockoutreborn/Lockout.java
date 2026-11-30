package dev.lockoutreborn;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import java.nio.file.Path;
import java.io.IOException;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.*;

@Mod("lockoutreborn")
public final class Lockout {
    private static final List<Goal> CATALOG=Goals.load();
    private Match match;
    private static final Logger LOG=LogUtils.getLogger();
    private static final Set<String> IDS=CATALOG.stream().map(Goal::id).collect(java.util.stream.Collectors.toUnmodifiableSet());
    private Presets.Data settings=Presets.defaults();
    private Path configPath(){return FMLPaths.CONFIGDIR.get().resolve("lockout-reborn-preset.txt");}
    private boolean canEdit(CommandSourceStack s){return s.hasPermission(2)||(s.getEntity() instanceof ServerPlayer p&&s.getServer().isSingleplayerOwner(p.getGameProfile()));}
    private void starting(ServerStartingEvent e){try{settings=Presets.load(configPath());}catch(IOException ex){settings=Presets.defaults();LOG.error("Could not load Lockout preset",ex);}}
    private boolean save(MinecraftServer server,Presets.Data next){
        try{Presets.save(configPath(),next);}catch(IOException ex){LOG.error("Could not save Lockout preset",ex);return false;}
        settings=next;for(ServerPlayer p:server.getPlayerList().getPlayers())sendPreset(p,false);return true;
    }
    private void sendPreset(ServerPlayer p,boolean copy){PacketDistributor.sendToPlayer(p,PresetPacket.of(settings,canEdit(p.createCommandSourceStack()),copy));}
    private int edit(CommandSourceStack s,String id,boolean enabled){
        if(!canEdit(s))return error(s,"Only the host or an operator can change objectives.");
        if(!IDS.contains(id))return error(s,"Unknown objective ID: "+id);
        if(!save(s.getServer(),settings.toggle(id,enabled)))return error(s,"Could not save preset. Check server log.");
        return say(s,(enabled?"Enabled ":"Disabled ")+id+" for future boards.");
    }
    private int export(CommandSourceStack s){
        if(s.getEntity() instanceof ServerPlayer p){sendPreset(p,true);return say(s,"Copied Lockout preset to clipboard ("+settings.disabled().size()+" disabled objectives).");}
        return say(s,Presets.export(settings));
    }
    private static final class Match {
        final List<Goal> goals; final int size; final List<String> names; final Map<UUID,Integer> sides;
        final Map<UUID,int[]> baseline=new HashMap<>(); final int[] owners,scores;
        int winner=-1, ticks=0; boolean active=true;
        final boolean solo; Stopwatch timer;
        int seconds(){return timer.seconds();}
        void finish(){timer.finish();active=false;}
        Match(List<Goal> g,int size,List<String> n,Map<UUID,Integer> s,boolean solo) {
            this.solo=solo;goals=g;this.size=size;names=List.copyOf(n);sides=Map.copyOf(s); owners=new int[g.size()];Arrays.fill(owners,-1);scores=new int[n.size()];
        }
    }
    public Lockout(IEventBus bus) {
        bus.addListener(this::network);
        NeoForge.EVENT_BUS.addListener(this::commands);
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        NeoForge.EVENT_BUS.addListener(this::advancement);
        NeoForge.EVENT_BUS.addListener(this::login);
        NeoForge.EVENT_BUS.addListener(this::stopped);
        NeoForge.EVENT_BUS.addListener(this::starting);
    }
    private void network(RegisterPayloadHandlersEvent e) {
        var r=e.registrar("3");
        r.playToClient(BoardPacket.TYPE,BoardPacket.CODEC,(packet,context)->packet.accept());
        r.playToClient(MatchFeedbackPacket.TYPE,MatchFeedbackPacket.CODEC,(packet,context)->packet.accept());
        r.playToServer(MatchActionPacket.TYPE,MatchActionPacket.CODEC,(packet,context)->context.enqueueWork(()->{
            if(context.player() instanceof ServerPlayer p) menuAction(p,packet);
        }));
        r.playToClient(PresetPacket.TYPE,PresetPacket.CODEC,(packet,context)->packet.accept());
        r.playToServer(PresetEditPacket.TYPE,PresetEditPacket.CODEC,(packet,context)->{
            context.enqueueWork(()->{if(context.player() instanceof ServerPlayer p){if(edit(p.createCommandSourceStack(),packet.id(),packet.enabled())==0)sendPreset(p,false);}});
        });
    }
    private void commands(RegisterCommandsEvent e) {
        var root=Commands.literal("lockout");
        root.then(Commands.literal("status").executes(c->status(c.getSource())));
        root.then(Commands.literal("start").requires(this::canEdit)
            .executes(c->start(c.getSource(),c.getSource().getServer().getPlayerList().getPlayers(),false,true))
            .then(Commands.literal("solo").executes(c->start(c.getSource(),List.of(c.getSource().getPlayerOrException()),false,true)))
            .then(Commands.literal("ffa").executes(c->start(c.getSource(),c.getSource().getServer().getPlayerList().getPlayers(),false,false))
                .then(Commands.argument("players",EntityArgument.players()).executes(c->start(c.getSource(),EntityArgument.getPlayers(c,"players"),false,false))))
            .then(Commands.literal("teams").executes(c->start(c.getSource(),c.getSource().getServer().getPlayerList().getPlayers(),true,false))
                .then(Commands.argument("players",EntityArgument.players()).executes(c->start(c.getSource(),EntityArgument.getPlayers(c,"players"),true,false)))));
        root.then(Commands.literal("size").requires(this::canEdit).then(Commands.argument("size",IntegerArgumentType.integer(3,9)).executes(c->{
            int n=IntegerArgumentType.getInteger(c,"size");if(n%2==0)return error(c.getSource(),"Use 3, 5, 7 or 9.");if(!save(c.getSource().getServer(),settings.size(n)))return error(c.getSource(),"Could not save preset.");return say(c.getSource(),"Next board: "+n+"x"+n);})));
        var p=Commands.literal("difficulty").requires(this::canEdit);
        for(String v:List.of("easy","quick","normal","long")) p.then(Commands.literal(v).executes(c->{if(!save(c.getSource().getServer(),settings.difficulty(v)))return error(c.getSource(),"Could not save preset.");return say(c.getSource(),"Next difficulty: "+v);}));root.then(p);
        root.then(Commands.literal("stop").requires(this::canEdit).executes(c->{
            match=null;sync(c.getSource().getServer());return say(c.getSource(),"Lockout cleared.");}));
        var presetCmd=Commands.literal("preset");
        presetCmd.then(Commands.literal("export").executes(c->export(c.getSource())));
        presetCmd.then(Commands.literal("reset").requires(this::canEdit).executes(c->save(c.getSource().getServer(),settings.clear())?say(c.getSource(),"All objectives enabled for future boards."):error(c.getSource(),"Could not save preset.")));
        for(boolean enable:new boolean[]{true,false})presetCmd.then(Commands.literal(enable?"enable":"disable").requires(this::canEdit)
            .then(Commands.argument("id",StringArgumentType.greedyString()).suggests((c,b)->{String prefix=b.getRemainingLowerCase();for(String id:new TreeSet<>(IDS))if(id.startsWith(prefix))b.suggest(id);return b.buildFuture();})
                .executes(c->edit(c.getSource(),StringArgumentType.getString(c,"id"),enable))));
        root.then(presetCmd);
        e.getDispatcher().register(root);
    }
    private int error(CommandSourceStack s,String msg){s.sendFailure(Component.literal(msg));if(s.getEntity() instanceof ServerPlayer p) PacketDistributor.sendToPlayer(p,new MatchFeedbackPacket(msg,false));return 0;}
    private int say(CommandSourceStack s,String msg){s.sendSuccess(()->Component.literal(msg),false);return 1;}
    private int status(CommandSourceStack s) {
        if(match==null)return say(s,"No match. Next: "+settings.size()+"x"+settings.size()+" / "+settings.difficulty()+" / "+settings.disabled().size()+" disabled");
        StringJoiner j=new StringJoiner(" | ");for(int i=0;i<match.names.size();i++)j.add(match.names.get(i)+": "+match.scores[i]);
        return say(s,(match.active?"Running: ":"Finished: ")+j+" / "+formatTime(match.seconds())+(match.solo?" / target "+Rules.majority(match.goals.size()):""));
    }
    private void menuAction(ServerPlayer p,MatchActionPacket packet){
        CommandSourceStack s=p.createCommandSourceStack();
        if(!canEdit(s)){error(s,"Only the host or an operator can manage matches.");return;}
        if(packet.action().equals("stop")){
            match=null;sync(s.getServer());PacketDistributor.sendToPlayer(p,new MatchFeedbackPacket("Match cleared.",true));return;
        }
        if(!packet.action().equals("start")){error(s,"Unknown match action.");return;}
        if(match!=null&&match.active){error(s,"Stop the current match first.");return;}
        if(!List.of(3,5,7,9).contains(packet.size())||!List.of("easy","quick","normal","long").contains(packet.difficulty())||!List.of("solo","ffa","teams").contains(packet.mode())){error(s,"Invalid match settings.");return;}
        var previous=settings;
        settings=settings.size(packet.size()).difficulty(packet.difficulty());
        boolean solo=packet.mode().equals("solo");
        int result=start(s,solo?List.of(p):s.getServer().getPlayerList().getPlayers(),packet.mode().equals("teams"),solo);
        if(result==0){settings=previous;sendPreset(p,false);return;}
        if(!save(s.getServer(),settings))error(s,"Match started, but the preset could not be saved.");
    }
    private int start(CommandSourceStack s, Collection<ServerPlayer> players, boolean teams,boolean allowSolo) {
        try{return startChecked(s,players,teams,allowSolo);}
        catch(RuntimeException ex){LOG.error("Lockout match start failed",ex);return error(s,"Could not start Lockout: "+ex.getClass().getSimpleName()+(ex.getMessage()==null?"":": "+ex.getMessage()));}
    }
    private int startChecked(CommandSourceStack s, Collection<ServerPlayer> players, boolean teams,boolean allowSolo) {
        if(match!=null && match.active)return error(s,"A match is running. Use /lockout stop first.");
        MinecraftServer server=s.getServer();Map<String,Integer> groups=new LinkedHashMap<>();Map<UUID,Integer> sides=new LinkedHashMap<>();
        List<ServerPlayer> participants=new ArrayList<>();
        for(ServerPlayer p:players){
            if(p.isSpectator()||(p.isCreative()&&!(allowSolo&&players.size()==1)))continue;
            if(teams && p.getTeam()==null)continue;
            String name=teams?p.getTeam().getName():p.getGameProfile().getName();
            int index=groups.computeIfAbsent(name,k->groups.size());sides.put(p.getUUID(),index);participants.add(p);
        }
        if(groups.size()<(allowSolo?1:2) || groups.size()>8)return error(s,allowSolo?"Need 1-8 survival/adventure players.":"Need 2-8 competing survival/adventure players or teams. In team mode, unteamed players are excluded.");
        boolean solo=groups.size()==1;int size=settings.size();String preset=settings.difficulty();
        List<Goal> available=new ArrayList<>();
        for(Goal g:settings.enabled(CATALOG)){
            try{
                if(!valid(g,server,participants))continue;
                for(ServerPlayer p:participants)stat(p,g);
                available.add(g);
            }catch(RuntimeException ex){LOG.warn("Skipping unavailable Lockout objective {}",g.id(),ex);}
        }
        List<Goal> board;
        try{board=Rules.board(available,size,new Random().nextLong(),preset);}catch(IllegalArgumentException ex){return error(s,ex.getMessage());}
        Match next=new Match(board,size,new ArrayList<>(groups.keySet()),sides,solo);
        for(ServerPlayer p:participants){int[] base=new int[board.size()];for(int i=0;i<base.length;i++)base[i]=stat(p,board.get(i));next.baseline.put(p.getUUID(),base);}
        next.timer=new Stopwatch();match=next;try{sync(server);}catch(RuntimeException ex){match=null;throw ex;}if(s.getEntity() instanceof ServerPlayer p)PacketDistributor.sendToPlayer(p,new MatchFeedbackPacket("Match started! Open Current board to inspect objectives.",true));announce(server,(solo?"Solo time trial started! ":"Lockout started! ")+size+"x"+size+" / "+preset+" / "+Rules.majority(size*size)+" for a majority.");return 1;
    }
    private static ResourceLocation id(String s){return ResourceLocation.withDefaultNamespace(s);}
    private boolean valid(Goal g,MinecraftServer server,List<ServerPlayer> players){
        ResourceLocation t=id(g.target());
        return switch(g.kind()){
            case "hold","craft"->BuiltInRegistries.ITEM.containsKey(t);
            case "mine"->BuiltInRegistries.BLOCK.containsKey(t);
            case "kill"->BuiltInRegistries.ENTITY_TYPE.containsKey(t);
            case "custom"->BuiltInRegistries.CUSTOM_STAT.containsKey(t);
            case "biome"->server.registryAccess().registryOrThrow(Registries.BIOME).containsKey(t);
            case "advancement"->{var a=server.getAdvancements().get(t);yield a!=null && players.stream().noneMatch(p->p.getAdvancements().getOrStartProgress(a).isDone());}
            default->true;
        };
    }
    private int stat(ServerPlayer p,Goal g){
        ResourceLocation t=id(g.target());var stats=p.getStats();
        return switch(g.kind()){
            case "craft"->stats.getValue(Stats.ITEM_CRAFTED.get(BuiltInRegistries.ITEM.get(t)));
            case "mine"->stats.getValue(Stats.BLOCK_MINED.get(BuiltInRegistries.BLOCK.get(t)));
            case "kill"->stats.getValue(Stats.ENTITY_KILLED.get(BuiltInRegistries.ENTITY_TYPE.get(t)));
            case "custom"->stats.getValue(Stats.CUSTOM.get(BuiltInRegistries.CUSTOM_STAT.get(t)));
            default->0;
        };
    }
    private int count(ServerPlayer p,Goal g){int n=0;var inv=p.getInventory();var item=BuiltInRegistries.ITEM.get(id(g.target()));for(int i=0;i<inv.getContainerSize();i++){ItemStack stack=inv.getItem(i);if(stack.is(item))n+=stack.getCount();}return n;}
    private boolean met(ServerPlayer p,Goal g,int base){
        return switch(g.kind()){
            case "hold"->count(p,g)>=g.amount();
            case "craft","mine","kill","custom"->(long)stat(p,g)-base>=g.amount();
            case "biome"->p.level().getBiome(p.blockPosition()).is(ResourceKey.create(Registries.BIOME,id(g.target())));
            case "dimension"->p.level().dimension().equals(g.target().equals("nether")?Level.NETHER:Level.END);
            case "state"->switch(g.target()){
                case "high"->p.level().dimension().equals(Level.OVERWORLD)&&p.getY()>=g.amount();
                case "low"->p.level().dimension().equals(Level.OVERWORLD)&&p.getY()<=g.amount();
                default->p.experienceLevel>=g.amount();};
            case "advancement"->{var a=p.getServer().getAdvancements().get(id(g.target()));yield a!=null&&p.getAdvancements().getOrStartProgress(a).isDone();}
            default->false;
        };
    }
    private boolean eligible(ServerPlayer p){return match!=null&&match.active&&match.sides.containsKey(p.getUUID())&&(match.solo||!p.isCreative())&&!p.isSpectator()&&p.isAlive();}
    private void tick(PlayerTickEvent.Post e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!eligible(p))return;
        int[] base=match.baseline.get(p.getUUID());if(base==null)return;
        for(int i=0;i<match.goals.size()&&match.active;i++)if(match.owners[i]<0&&met(p,match.goals.get(i),base[i]))claim(p,i);
    }
    private void advancement(AdvancementEvent.AdvancementEarnEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!eligible(p))return;
        for(int i=0;i<match.goals.size()&&match.active;i++){
            Goal g=match.goals.get(i);if(match.owners[i]<0&&g.kind().equals("advancement")&&id(g.target()).equals(e.getAdvancement().id()))claim(p,i);
        }
    }
    private void claim(ServerPlayer p,int i){
        if(!eligible(p)||match.owners[i]>=0)return;
        int side=match.sides.get(p.getUUID());match.owners[i]=side;match.scores[side]++;
        MinecraftServer server=p.getServer();
        announce(server,match.names.get(side)+" claimed: "+match.goals.get(i).title()+" ("+match.scores[side]+")");
        int remaining=match.owners.length-Arrays.stream(match.scores).sum();match.winner=Rules.winner(match.scores,remaining,match.owners.length);
        if(match.winner!=-1){match.finish();announce(server,match.solo?"Solo trial complete! "+match.scores[0]+" objectives in "+formatTime(match.seconds()):match.winner==-2?"Lockout ended in a draw!":match.names.get(match.winner)+" wins Lockout!");}
        sync(server);
    }
    private void serverTick(ServerTickEvent.Post e){if(match!=null&&match.active&&++match.ticks%20==0)sync(e.getServer());}
    private void login(PlayerEvent.PlayerLoggedInEvent e){if(e.getEntity() instanceof ServerPlayer p){send(p);sendPreset(p,false);}}
    private void stopped(ServerStoppedEvent e){match=null;settings=Presets.defaults();}
    private static String formatTime(int s){return String.format(Locale.ROOT,"%02d:%02d",s/60,s%60);}
    private void announce(MinecraftServer server,String text){server.getPlayerList().broadcastSystemMessage(Component.literal("[Lockout] "+text),false);}
    private void sync(MinecraftServer server){for(ServerPlayer p:server.getPlayerList().getPlayers())send(p);}
    private void send(ServerPlayer p){
        BoardPacket.View v=match==null?null:new BoardPacket.View(match.size,match.goals,match.owners,match.names,match.scores,match.sides.getOrDefault(p.getUUID(),-1),match.winner,match.active,match.seconds(),match.solo);
        PacketDistributor.sendToPlayer(p,BoardPacket.of(v));
    }
}
