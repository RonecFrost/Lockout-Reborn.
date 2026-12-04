package dev.lockoutreborn;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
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
        int winner=-1, ticks=0, countdown=60; boolean active=true;
        final Map<UUID,int[]> eventProgress=new HashMap<>();
        final Map<UUID,Vec3> anchors=new HashMap<>();
        final List<PendingBreak> pendingBreaks=new ArrayList<>();
        BlockPos freshSpawn;
        int countSeconds(){return (countdown+19)/20;}
        final boolean solo; Stopwatch timer;
        int seconds(){return timer==null?0:timer.seconds();}
        void finish(){if(timer!=null)timer.finish();active=false;}
        Match(List<Goal> g,int size,List<String> n,Map<UUID,Integer> s,boolean solo) {
            this.solo=solo;goals=g;this.size=size;names=List.copyOf(n);sides=Map.copyOf(s); owners=new int[g.size()];Arrays.fill(owners,-1);scores=new int[n.size()];
        }
    }
    private record PendingBreak(ServerPlayer player,ServerLevel level,BlockPos pos,ResourceLocation block){}
    public Lockout(IEventBus bus) {
        bus.addListener(this::network);
        NeoForge.EVENT_BUS.addListener(this::commands);
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        NeoForge.EVENT_BUS.addListener(this::advancement);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,this::broken);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,this::killed);
        NeoForge.EVENT_BUS.addListener(this::rightClickBlock);
        NeoForge.EVENT_BUS.addListener(this::rightClickItem);
        NeoForge.EVENT_BUS.addListener(this::attack);
        NeoForge.EVENT_BUS.addListener(this::login);
        NeoForge.EVENT_BUS.addListener(this::stopped);
        NeoForge.EVENT_BUS.addListener(this::starting);
    }
    private void network(RegisterPayloadHandlersEvent e) {
        var r=e.registrar("4");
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
            boolean running=match!=null&&match.active;
            match=null;sync(s.getServer());
            if(running)announce(s.getServer(),"Round cancelled by "+p.getGameProfile().getName()+".");
            PacketDistributor.sendToPlayer(p,new MatchFeedbackPacket(running?"Round cancelled.":"Board cleared.",true));return;
        }
        if(!packet.action().equals("start")&&!packet.action().equals("fresh")){error(s,"Unknown match action.");return;}
        if(match!=null&&match.active){error(s,"Stop the current match first.");return;}
        if(!List.of(3,5,7,9).contains(packet.size())||!List.of("easy","quick","normal","long").contains(packet.difficulty())||!List.of("solo","ffa","teams").contains(packet.mode())){error(s,"Invalid match settings.");return;}
        var previous=settings;
        settings=settings.size(packet.size()).difficulty(packet.difficulty());
        boolean solo=packet.mode().equals("solo");
        int result=start(s,solo?List.of(p):s.getServer().getPlayerList().getPlayers(),packet.mode().equals("teams"),solo,packet.action().equals("fresh"));
        if(result==0){settings=previous;sendPreset(p,false);return;}
        if(!save(s.getServer(),settings))error(s,"Match started, but the preset could not be saved.");
    }
    private int start(CommandSourceStack s, Collection<ServerPlayer> players, boolean teams,boolean allowSolo) {
        return start(s,players,teams,allowSolo,false);
    }
    private int start(CommandSourceStack s, Collection<ServerPlayer> players, boolean teams,boolean allowSolo,boolean fresh) {
        try{return startChecked(s,players,teams,allowSolo,fresh);}
        catch(RuntimeException ex){LOG.error("Lockout match start failed",ex);return error(s,"Could not start Lockout: "+ex.getClass().getSimpleName()+(ex.getMessage()==null?"":": "+ex.getMessage()));}
    }
    private int startChecked(CommandSourceStack s, Collection<ServerPlayer> players, boolean teams,boolean allowSolo,boolean fresh) {
        if(match!=null && match.active)return error(s,"A match is running. Use /lockout stop first.");
        MinecraftServer server=s.getServer();Map<String,Integer> groups=new LinkedHashMap<>();Map<UUID,Integer> sides=new LinkedHashMap<>();
        List<ServerPlayer> participants=new ArrayList<>();
        for(ServerPlayer p:players){
            if(!p.isAlive())continue;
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
        for(ServerPlayer p:participants){
            next.baseline.put(p.getUUID(),new int[board.size()]);
            next.eventProgress.put(p.getUUID(),new int[board.size()]);
        }
        if(fresh){
            announce(server,"Searching and loading terrain for a fresh start...");
            BlockPos spawn=findSpawn(server.overworld());
            if(spawn==null)return error(s,"No safe random surface spawn found. No player inventory was changed.");
            next.freshSpawn=spawn;
            // Move everyone successfully before touching inventories.
            if(!movePlayers(participants,server.overworld(),spawn))
                return error(s,"Teleport failed. Inventories and experience were not cleared.");
            for(ServerPlayer p:participants)resetPlayer(p,spawn);
        }
        for(ServerPlayer p:participants)next.anchors.put(p.getUUID(),p.position());
        match=next;
        try{sync(server);}catch(RuntimeException ex){match=null;throw ex;}
        signal(server,"3",false);
        if(s.getEntity() instanceof ServerPlayer p)PacketDistributor.sendToPlayer(p,new MatchFeedbackPacket("Match ready! Countdown started.",true));
        announce(server,(fresh?"Fresh start / ":"")+(solo?"Solo time trial":"Lockout")+" / "+size+"x"+size+" / "+preset+" / "+Rules.majority(size*size)+" for a majority.");
        return 1;
    }
    private boolean safeSurface(ServerLevel level,BlockPos pos){
        var border=level.getWorldBorder();
        if(!border.isWithinBounds(pos)||pos.getY()<=level.getMinBuildHeight()||pos.getY()+1>=level.getMaxBuildHeight())return false;
        var ground=level.getBlockState(pos.below());
        if(!ground.isFaceSturdy(level,pos.below(),net.minecraft.core.Direction.UP)||!ground.getFluidState().isEmpty()
            ||ground.is(Blocks.MAGMA_BLOCK)||ground.is(Blocks.CACTUS)||ground.is(Blocks.CAMPFIRE)||ground.is(Blocks.SOUL_CAMPFIRE)||ground.is(Blocks.POWDER_SNOW))return false;
        return level.getBlockState(pos).isAir()&&level.getBlockState(pos.above()).isAir();
    }
    private BlockPos scanChunk(ServerLevel level,int cx,int cz,int x,int z){
        // Request FULL terrain explicitly, even if the chunk has never been discovered.
        level.getChunk(cx,cz);
        int minX=cx<<4,minZ=cz<<4;
        BlockPos best=null;long bestDist=Long.MAX_VALUE;
        for(int dx=1;dx<15;dx++)for(int dz=1;dz<15;dz++){
            int xx=minX+dx,zz=minZ+dz;
            int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,xx,zz);
            BlockPos pos=new BlockPos(xx,y,zz);
            if(!safeSurface(level,pos))continue;
            long d=(long)(xx-x)*(xx-x)+(long)(zz-z)*(zz-z);
            if(d<bestDist){best=pos;bestDist=d;}
        }
        return best;
    }
    private BlockPos findSpawn(ServerLevel level){
        var border=level.getWorldBorder();Random rng=new Random();BlockPos origin=level.getSharedSpawnPos();
        // Search up to twelve separate random regions. In a small world border use its interior.
        double margin=48,half=border.getSize()/2-margin;
        for(int i=0;i<12;i++){
            double angle=rng.nextDouble()*Math.PI*2,dist=2000+rng.nextDouble()*8000;
            int x=(int)Math.floor(origin.getX()+Math.cos(angle)*dist),z=(int)Math.floor(origin.getZ()+Math.sin(angle)*dist);
            if(!border.isWithinBounds(new BlockPos(x,level.getMinBuildHeight(),z))){
                double range=Math.max(0,Math.min(half,10000));
                x=(int)Math.floor(border.getCenterX()+(rng.nextDouble()*2-1)*range);
                z=(int)Math.floor(border.getCenterZ()+(rng.nextDouble()*2-1)*range);
            }
            if(!border.isWithinBounds(new BlockPos(x,level.getMinBuildHeight(),z)))continue;
            int cx=x>>4,cz=z>>4;
            BlockPos pos=scanChunk(level,cx,cz,x,z);
            if(pos==null){
                // Portal-style nearby fallback instead of rejecting the whole random region.
                for(int[] offset:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}){
                    pos=scanChunk(level,cx+offset[0],cz+offset[1],x,z);if(pos!=null)break;
                }
            }
            if(pos==null)continue;
            ChunkPos destination=new ChunkPos(pos);
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)level.getChunk(destination.x+dx,destination.z+dz);
            if(safeSurface(level,pos)){LOG.info("Lockout fresh spawn selected at {}",pos);return pos;}
        }
        return null;
    }
    private record PreviousPosition(ServerPlayer player,ServerLevel level,Vec3 pos,float yaw,float pitch){}
    private boolean movePlayers(List<ServerPlayer> players,ServerLevel level,BlockPos spawn){
        List<PreviousPosition> moved=new ArrayList<>();
        try{
            ChunkPos chunk=new ChunkPos(spawn);
            for(ServerPlayer p:players){
                moved.add(new PreviousPosition(p,p.serverLevel(),p.position(),p.getYRot(),p.getXRot()));
                p.closeContainer();p.stopRiding();
                level.getChunkSource().addRegionTicket(TicketType.POST_TELEPORT,chunk,1,p.getId());
                boolean ok=p.teleportTo(level,spawn.getX()+0.5,spawn.getY(),spawn.getZ()+0.5,Set.of(),0,0);
                if(!ok||p.serverLevel()!=level||p.position().distanceToSqr(Vec3.atBottomCenterOf(spawn))>1.0)
                    throw new IllegalStateException("Teleport rejected for "+p.getGameProfile().getName());
            }
            return true;
        }catch(RuntimeException ex){
            LOG.warn("Lockout fresh teleport failed; restoring previous positions",ex);
            for(var previous:moved){
                try{previous.player().teleportTo(previous.level(),previous.pos().x,previous.pos().y,previous.pos().z,Set.of(),previous.yaw(),previous.pitch());}
                catch(RuntimeException rollback){LOG.warn("Could not restore a player after rejected teleport",rollback);}
            }
            return false;
        }
    }
    private void resetPlayer(ServerPlayer p,BlockPos spawn){
        p.getInventory().clearContent();p.inventoryMenu.setCarried(ItemStack.EMPTY);
        p.setExperiencePoints(0);p.setExperienceLevels(0);p.totalExperience=0;
        p.removeAllEffects();p.setHealth(p.getMaxHealth());
        p.getFoodData().setFoodLevel(20);p.getFoodData().setSaturation(5);
        p.clearFire();p.fallDistance=0;p.setDeltaMovement(Vec3.ZERO);
        p.setRespawnPosition(Level.OVERWORLD,spawn,0,true,false);
        p.inventoryMenu.broadcastChanges();
    }
    private boolean counting(ServerPlayer p){return match!=null&&match.active&&match.countdown>0&&match.sides.containsKey(p.getUUID());}
    private void signal(MinecraftServer server,String text,boolean go){
        for(ServerPlayer p:server.getPlayerList().getPlayers()){
            if(!match.sides.containsKey(p.getUUID()))continue;
            p.connection.send(new ClientboundSetTitlesAnimationPacket(0,go?25:18,go?10:0));
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(text).withStyle(go?net.minecraft.ChatFormatting.GREEN:net.minecraft.ChatFormatting.GOLD)));
            p.playNotifySound(go?SoundEvents.NOTE_BLOCK_BELL.value():SoundEvents.NOTE_BLOCK_HAT.value(),SoundSource.MASTER,0.9f,go?1.3f:0.85f);
        }
    }
    private void rightClickBlock(PlayerInteractEvent.RightClickBlock e){if(e.getEntity() instanceof ServerPlayer p&&counting(p))e.setCanceled(true);}
    private void rightClickItem(PlayerInteractEvent.RightClickItem e){if(e.getEntity() instanceof ServerPlayer p&&counting(p))e.setCanceled(true);}
    private void attack(AttackEntityEvent e){if(e.getEntity() instanceof ServerPlayer p&&counting(p))e.setCanceled(true);}
    private void broken(BlockEvent.BreakEvent e){
        if(!(e.getPlayer() instanceof ServerPlayer p))return;
        if(counting(p)){e.setCanceled(true);return;}
        if(!eligible(p)||e.isCanceled()||!(e.getLevel() instanceof ServerLevel level))return;
        ResourceLocation block=BuiltInRegistries.BLOCK.getKey(e.getState().getBlock());
        if(match.goals.stream().noneMatch(g->g.kind().equals("mine")&&Rules.miningMatches(g.target(),block.toString())))return;
        match.pendingBreaks.add(new PendingBreak(p,level,e.getPos().immutable(),block));
    }
    private void killed(LivingDeathEvent e){
        if(e.isCanceled()||!(e.getSource().getEntity() instanceof ServerPlayer p)||!eligible(p))return;
        ResourceLocation mob=BuiltInRegistries.ENTITY_TYPE.getKey(e.getEntity().getType());
        eventProgress(p,"kill",mob);
    }
    private void eventProgress(ServerPlayer p,String kind,ResourceLocation target){
        if(!eligible(p))return;
        int[] progress=match.eventProgress.get(p.getUUID());if(progress==null)return;
        for(int i=0;i<match.goals.size()&&match.active;i++){
            Goal g=match.goals.get(i);
            if(match.owners[i]>=0||!g.kind().equals(kind))continue;
            if(kind.equals("mine")?!Rules.miningMatches(g.target(),target.toString()):!id(g.target()).equals(target))continue;
            if(++progress[i]>=g.amount())claim(p,i);
        }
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
            case "mine","kill"->0;
            case "custom"->stats.getValue(Stats.CUSTOM.get(BuiltInRegistries.CUSTOM_STAT.get(t)));
            default->0;
        };
    }
    private int count(ServerPlayer p,Goal g){int n=0;var inv=p.getInventory();var item=BuiltInRegistries.ITEM.get(id(g.target()));for(int i=0;i<inv.getContainerSize();i++){ItemStack stack=inv.getItem(i);if(stack.is(item))n+=stack.getCount();}return n;}
    private boolean met(ServerPlayer p,Goal g,int base){
        return switch(g.kind()){
            case "hold"->count(p,g)>=g.amount();
            case "craft","custom"->(long)stat(p,g)-base>=g.amount();
            case "mine","kill"->false;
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
    private boolean eligible(ServerPlayer p){return match!=null&&match.active&&match.countdown==0&&match.sides.containsKey(p.getUUID())&&(match.solo||!p.isCreative())&&!p.isSpectator()&&p.isAlive();}
    private void tick(PlayerTickEvent.Post e){
        if(!(e.getEntity() instanceof ServerPlayer p))return;
        if(counting(p)){
            Vec3 anchor=match.anchors.get(p.getUUID());
            if(anchor!=null&&match.freshSpawn!=null){
                if(p.position().distanceToSqr(anchor)>0.0025)p.connection.teleport(anchor.x,anchor.y,anchor.z,p.getYRot(),p.getXRot());
                p.setDeltaMovement(Vec3.ZERO);p.fallDistance=0;
            }
            return;
        }
        if(!eligible(p))return;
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
    private void serverTick(ServerTickEvent.Post e){
        if(match==null||!match.active)return;
        MinecraftServer server=e.getServer();
        if(match.countdown>0){
            match.countdown--;
            if(match.countdown==40||match.countdown==20){signal(server,Integer.toString(match.countSeconds()),false);sync(server);}
            if(match.countdown==0){
                for(ServerPlayer p:server.getPlayerList().getPlayers()){
                    int[] base=match.baseline.get(p.getUUID());if(base==null)continue;
                    for(int i=0;i<base.length;i++)base[i]=stat(p,match.goals.get(i));
                }
                match.timer=new Stopwatch();signal(server,"GO!",true);sync(server);
            }
            return;
        }
        if(!match.pendingBreaks.isEmpty()){
            var pending=List.copyOf(match.pendingBreaks);match.pendingBreaks.clear();
            for(PendingBreak b:pending){
                if(!match.active)break;
                if(!BuiltInRegistries.BLOCK.getKey(b.level().getBlockState(b.pos()).getBlock()).equals(b.block()))eventProgress(b.player(),"mine",b.block());
            }
        }
        if(match.active&&++match.ticks%20==0)sync(server);
    }
    private void login(PlayerEvent.PlayerLoggedInEvent e){if(e.getEntity() instanceof ServerPlayer p){send(p);sendPreset(p,false);}}
    private void stopped(ServerStoppedEvent e){match=null;settings=Presets.defaults();}
    private static String formatTime(int s){return String.format(Locale.ROOT,"%02d:%02d",s/60,s%60);}
    private void announce(MinecraftServer server,String text){server.getPlayerList().broadcastSystemMessage(Component.literal("[Lockout] "+text),false);}
    private void sync(MinecraftServer server){for(ServerPlayer p:server.getPlayerList().getPlayers())send(p);}
    private void send(ServerPlayer p){
        BoardPacket.View v=match==null?null:new BoardPacket.View(match.size,match.goals,match.owners,match.names,match.scores,match.sides.getOrDefault(p.getUUID(),-1),match.winner,match.active,match.seconds(),match.solo,match.countSeconds());
        PacketDistributor.sendToPlayer(p,BoardPacket.of(v));
    }
}
