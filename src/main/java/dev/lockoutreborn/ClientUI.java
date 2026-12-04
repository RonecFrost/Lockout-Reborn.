package dev.lockoutreborn;

import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import java.util.*;

@EventBusSubscriber(modid="lockoutreborn",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.GAME)
public final class ClientUI {
    private static final int[] COLORS={0xff59bafa,0xffee6b64,0xff7adf8a,0xfff0ce65,0xffc391fa,0xfff49b5f,0xff77e4dd,0xffe88bc2};
    private static final Map<String,ItemStack> ICONS=new HashMap<>();
    private static int color(int i){return i<0?0xff888888:COLORS[i%COLORS.length];}
    private static ItemStack icon(Goal goal){return ICONS.computeIfAbsent(Set.of("hold","craft").contains(goal.kind())?goal.target():goal.icon(),s->{var item=BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(s));return new ItemStack(item==Items.AIR?Items.PAPER:item);});}
    private static int alpha(int c,int a){return (c&0xffffff)|(a<<24);}
    private static final int HUD_TILE=26, HUD_PITCH=27;
    private static final float MIN_SCALE=0.25f,MAX_SCALE=2f;
    private static boolean hudHidden=false;
    private static float gameScale=1f,inventoryScale=1f;
    private static boolean displayLoaded=false;
    private static java.nio.file.Path displayPath(){return net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("lockout-reborn-client.properties");}
    private static float readScale(String s){
        try{float v=Float.parseFloat(s);return Float.isFinite(v)?Math.max(MIN_SCALE,Math.min(MAX_SCALE,v)):1f;}catch(RuntimeException ignored){return 1f;}
    }
    private static void loadDisplay(){
        if(displayLoaded)return;displayLoaded=true;
        try(var in=java.nio.file.Files.newInputStream(displayPath())){
            var props=new java.util.Properties();props.load(in);
            gameScale=readScale(props.getProperty("gameScale","1"));inventoryScale=readScale(props.getProperty("inventoryScale","1"));
            hudHidden=Boolean.parseBoolean(props.getProperty("hudHidden","false"));
        }catch(java.io.IOException ignored){}
    }
    private static void saveDisplay(){
        var props=new java.util.Properties();props.setProperty("gameScale",Float.toString(gameScale));props.setProperty("inventoryScale",Float.toString(inventoryScale));props.setProperty("hudHidden",Boolean.toString(hudHidden));
        try{java.nio.file.Files.createDirectories(displayPath().getParent());try(var out=java.nio.file.Files.newOutputStream(displayPath())){props.store(out,"Lockout Reborn client display settings");}}
        catch(java.io.IOException ex){com.mojang.logging.LogUtils.getLogger().warn("Could not save Lockout display settings",ex);}
    }
    private static Item marker(String kind){
        return switch(kind){
            case "hold"->Items.CHEST;
            case "craft"->Items.CRAFTING_TABLE;
            case "kill"->Items.IRON_SWORD;
            case "mine"->Items.IRON_PICKAXE;
            case "advancement"->Items.NETHER_STAR;
            case "biome"->Items.COMPASS;
            case "dimension"->Items.ENDER_EYE;
            case "custom"->Items.CLOCK;
            case "state"->Items.GOLDEN_APPLE;
            default->Items.PAPER;
        };
    }
    private static String category(String kind){
        return switch(kind){
            case "hold"->"Obtain / collect";
            case "craft"->"Craft";
            case "kill"->"Kill";
            case "mine"->"Mine / break";
            case "advancement"->"Advancement";
            case "biome"->"Visit biome";
            case "dimension"->"Visit dimension";
            case "custom"->"Activity";
            case "state"->"Player condition";
            default->"Objective";
        };
    }
    private static final Map<String,ItemStack> MARKERS=new HashMap<>();
    private static void smallItem(GuiGraphics g,ItemStack item,int x,int y,int size){
        g.pose().pushPose();
        g.pose().translate(x,y,0);
        g.pose().scale(size/16f,size/16f,1);
        g.renderItem(item,0,0);
        g.pose().popPose();
    }
    private static void typeBadge(GuiGraphics g,Goal goal,int x,int y,int size){
        g.pose().pushPose();g.pose().translate(0,0,180);
        g.fill(x-1,y-1,x+size+1,y+size+1,0xff15191f);
        g.renderOutline(x-1,y-1,size+2,size+2,0xffa7adb5);
        smallItem(g,MARKERS.computeIfAbsent(goal.kind(),k->new ItemStack(marker(k))),x,y,size);
        g.pose().popPose();
    }
    private static void cell(GuiGraphics g,BoardPacket.View v,int i,int x,int y,int size,boolean hud){
        int owner=v.owners()[i]; int c=color(owner);Goal goal=v.goals().get(i);
        g.fill(x,y,x+size,y+size,owner<0?(hud?0x70202429:0xff252a31):alpha(c,hud?115:155));
        g.renderOutline(x,y,size,size,alpha(c,owner<0?100:255));
        int main=Math.min(16,size-5),badge=Math.max(7,Math.min(11,size/2-1));
        smallItem(g,icon(goal),x+Math.max(1,(size-main)/2-2),y+Math.max(1,(size-main)/2-2),main);
        if(owner>=0){
            g.fill(x+1,y+size-3,x+size-1,y+size-1,c);
            g.pose().pushPose();g.pose().translate(0,0,175);
            g.drawString(Minecraft.getInstance().font,Integer.toString(owner+1),x+size-7,y+1,0xffffffff,true);
            g.pose().popPose();
        }
        typeBadge(g,goal,x+size-badge-2,y+size-badge-2,badge);
    }
    private record HudLayout(int x,int y,float scale){
        int hover(BoardPacket.View v,double mx,double my){
            double lx=(mx-x)/scale,ly=(my-y)/scale-12;
            if(lx<0||ly<0||lx>=v.size()*HUD_PITCH||ly>=v.size()*HUD_PITCH)return -1;
            int col=(int)(lx/HUD_PITCH),row=(int)(ly/HUD_PITCH);
            if(lx-col*HUD_PITCH>=HUD_TILE||ly-row*HUD_PITCH>=HUD_TILE)return -1;
            return row*v.size()+col;
        }
    }
    private static HudLayout fit(BoardPacket.View v,int x,int y,int availableWidth,int availableHeight,float cap){
        int logicalWidth=Math.max(116,v.size()*HUD_PITCH);
        int logicalHeight=14+v.size()*HUD_PITCH+(v.solo()?12:((v.names().size()+1)/2)*10)+4;
        float scale=Math.min(cap,Math.min(availableWidth/(float)logicalWidth,availableHeight/(float)logicalHeight));
        return scale>0?new HudLayout(x,y,scale):null;
    }
    private static HudLayout inventoryLayout(InventoryScreen screen,BoardPacket.View v,int width,int height){
        int left=screen.getGuiLeft(),right=left+screen.getXSize();
        int leftRoom=left-10,rightRoom=width-right-10;
        if(screen.getRecipeBookComponent().isVisible())leftRoom=0;
        // Prefer the familiar left HUD position. Move to the right if the recipe book occupies it.
        if(leftRoom>=Math.min(100,rightRoom)||leftRoom>=rightRoom)
            return fit(v,5,52,leftRoom,height-57,inventoryScale);
        return fit(v,right+5,52,rightRoom,height-57,inventoryScale);
    }
    private static HudLayout pauseLayout(BoardPacket.View v,int width,int height){
        return fit(v,5,52,Math.max(0,(width-210)/2-10),height-57,inventoryScale);
    }
    private static void drawHud(GuiGraphics g,BoardPacket.View v,HudLayout layout,boolean hud){
        if(layout==null)return;
        Minecraft mc=Minecraft.getInstance();
        g.pose().pushPose();g.pose().translate(layout.x(),layout.y(),0);g.pose().scale(layout.scale(),layout.scale(),1);
        int y=0;
        String title=v.countdown()>0?"START IN "+v.countdown():v.solo()?(v.active()?"SOLO  ":"DONE  ")+time(v.seconds()):v.active()?"LOCKOUT  "+time(v.seconds()):v.winner()==-2?"LOCKOUT  DRAW":"LOCKOUT  FINISHED";
        g.drawString(mc.font,title,0,y,0xffdddddd,true);y+=12;
        for(int i=0;i<v.goals().size();i++)cell(g,v,i,(i%v.size())*HUD_PITCH,y+(i/v.size())*HUD_PITCH,HUD_TILE,hud);
        y+=v.size()*HUD_PITCH+2;
        if(v.solo())g.drawString(mc.font,v.scores()[0]+" / "+Rules.majority(v.goals().size())+" objectives",0,y,color(0),true);
        else for(int i=0;i<v.names().size();i+=2){int row=i/2;String a=(i+1)+": "+v.scores()[i]+(v.you()==i?"*":"");g.drawString(mc.font,a,0,y+row*10,color(i),true);if(i+1<v.names().size())g.drawString(mc.font,(i+2)+": "+v.scores()[i+1]+(v.you()==i+1?"*":""),48,y+row*10,color(i+1),true);}
        g.pose().popPose();
    }
    private static void goalTooltip(GuiGraphics g,BoardPacket.View v,int idx,int mx,int my){
        Goal goal=v.goals().get(idx);int owner=v.owners()[idx];
        var font=Minecraft.getInstance().font;
        List<Component> lines=new ArrayList<>();
        lines.add(Component.literal(goal.title()).withStyle(net.minecraft.ChatFormatting.WHITE));
        lines.add(Component.literal(category(goal.kind())+" | "+List.of("Easy","Medium","Hard").get(goal.difficulty())).withStyle(net.minecraft.ChatFormatting.GRAY));
        // Wrap without requiring a separate screen, including at large GUI scales.
        String rest=goal.description();int max=Math.max(60,Math.min(220,g.guiWidth()-36));
        while(!rest.isEmpty()){
            String line=font.plainSubstrByWidth(rest,max);
            if(line.isEmpty())break;
            if(line.length()<rest.length()){int space=line.lastIndexOf(' ');if(space>0)line=line.substring(0,space);}
            lines.add(Component.literal(line).withStyle(net.minecraft.ChatFormatting.GRAY));
            rest=rest.substring(line.length()).stripLeading();
        }
        lines.add(Component.literal(owner<0?"Unclaimed":"Claimed by "+v.names().get(owner)).withStyle(owner<0?net.minecraft.ChatFormatting.GRAY:owner==v.you()?net.minecraft.ChatFormatting.GREEN:net.minecraft.ChatFormatting.RED));
        lines.add(Component.literal("Click for objective guide").withStyle(net.minecraft.ChatFormatting.YELLOW));
        g.renderTooltip(font,lines,Optional.empty(),mx,my);
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event){
        Minecraft mc=Minecraft.getInstance();var v=BoardPacket.clientView;
        loadDisplay();if(v==null||mc.player==null||mc.screen!=null||mc.options.hideGui||hudHidden)return;
        GuiGraphics g=event.getGuiGraphics();
        HudLayout base=fit(v,5,5,(int)(g.guiWidth()*0.37f),(int)(g.guiHeight()*0.57f),0.85f);
        if(base!=null)drawHud(g,v,fit(v,5,5,(int)(g.guiWidth()*0.65f),(int)(g.guiHeight()*0.82f),base.scale()*gameScale),true);
    }
    @SubscribeEvent public static void menuHud(ScreenEvent.Render.Post event){
        var v=BoardPacket.clientView;var mc=Minecraft.getInstance();
        loadDisplay();if(v==null||mc.player==null||mc.options.hideGui)return;
        GuiGraphics g=event.getGuiGraphics();
        HudLayout layout;
        if(event.getScreen() instanceof InventoryScreen inventory)layout=inventoryLayout(inventory,v,g.guiWidth(),g.guiHeight());
        else if(event.getScreen() instanceof PauseScreen)layout=pauseLayout(v,g.guiWidth(),g.guiHeight());
        else return;
        if(layout==null)return;
        drawHud(g,v,layout,false);
        int hovered=layout.hover(v,event.getMouseX(),event.getMouseY());
        if(hovered>=0&&hovered<v.goals().size())goalTooltip(g,v,hovered,event.getMouseX(),event.getMouseY());
    }
    @SubscribeEvent public static void inventoryBoardClick(ScreenEvent.MouseButtonPressed.Pre e){
        var v=BoardPacket.clientView;var mc=Minecraft.getInstance();
        if(v==null||mc.options.hideGui)return;
        var window=mc.getWindow();int w=window.getGuiScaledWidth(),h=window.getGuiScaledHeight();
        HudLayout l;
        if(e.getScreen() instanceof InventoryScreen inventory)l=inventoryLayout(inventory,v,w,h);
        else if(e.getScreen() instanceof PauseScreen)l=pauseLayout(v,w,h);
        else return;
        int idx=l==null?-1:l.hover(v,e.getMouseX(),e.getMouseY());
        if(idx<0||idx>=v.goals().size())return;
        e.setCanceled(true);
        if(e.getButton()==0&&(mc.player==null||mc.player.containerMenu.getCarried().isEmpty()))
            mc.setScreen(new GuideScreen(e.getScreen(),v.goals().get(idx)));
    }
    private static String time(int s){return String.format(Locale.ROOT,"%02d:%02d",s/60,s%60);}
    @SubscribeEvent public static void inventory(ScreenEvent.Init.Post e){
        loadDisplay();
        Screen parent=e.getScreen();
        if(!(parent instanceof InventoryScreen||parent instanceof PauseScreen)||PresetPacket.clientView==null)return;
        e.addListener(Button.builder(Component.literal("Lockout"),b->Minecraft.getInstance().setScreen(new SetupScreen(parent))).bounds(5,5,62,20).build());
        e.addListener(Button.builder(Component.literal("Display"),b->Minecraft.getInstance().setScreen(new DisplayScreen(parent))).bounds(70,5,62,20).build());
        if(BoardPacket.clientView!=null&&PresetPacket.clientView.editable()){
            e.addListener(Button.builder(Component.literal(BoardPacket.clientView.active()?"Cancel round":"Clear board"),b->confirmCancel(parent)).bounds(5,28,100,20).build());
        }
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){BoardPacket.clientView=null;PresetPacket.clientView=null;PresetPacket.pendingCopy=null;MatchFeedbackPacket.latest=null;ICONS.clear();MARKERS.clear();}
    @SubscribeEvent public static void clientTick(ClientTickEvent.Post e){
        var mc=Minecraft.getInstance();var v=BoardPacket.clientView;loadDisplay();
        while(ClientKeys.TOGGLE.consumeClick()){
            if(mc.player==null||mc.screen!=null)continue;
            hudHidden=!hudHidden;saveDisplay();mc.player.displayClientMessage(Component.literal(hudHidden?"Lockout HUD hidden":"Lockout HUD visible"),true);
        }
        if(v!=null&&v.you()>=0&&v.countdown()>0&&(mc.screen instanceof SetupScreen||mc.screen instanceof InventoryScreen||mc.screen instanceof PauseScreen))mc.setScreen(null);
        String copy=PresetPacket.pendingCopy;if(copy!=null){PresetPacket.pendingCopy=null;Minecraft.getInstance().keyboardHandler.setClipboard(copy);}
    }
    /** Prevent Screen.render from drawing the vanilla dark/blur layer over custom text. */
    private abstract static class FlatScreen extends Screen {
        FlatScreen(String title){super(Component.literal(title));}
        @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    }
    private static void confirmCancel(Screen parent){
        var v=BoardPacket.clientView;if(v==null)return;
        if(!v.active()){PacketDistributor.sendToServer(new MatchActionPacket("stop","solo",5,"normal"));return;}
        Minecraft.getInstance().setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(yes->{
            if(yes)PacketDistributor.sendToServer(new MatchActionPacket("stop","solo",5,"normal"));
            Minecraft.getInstance().setScreen(parent);
        },Component.literal("Cancel current round?"),Component.literal("This ends the match for all participants and discards the board and scores. Player inventories and locations will not be restored.")));
    }
    private static final class ScaleSlider extends AbstractSliderButton {
        final boolean game;
        ScaleSlider(int x,int y,int w,boolean game){
            super(x,y,w,20,Component.empty(),((game?gameScale:inventoryScale)-MIN_SCALE)/(MAX_SCALE-MIN_SCALE));
            this.game=game;updateMessage();
        }
        @Override protected void updateMessage(){setMessage(Component.literal((game?"In-game HUD: ":"Inventory / pause: ")+Math.round((MIN_SCALE+value*(MAX_SCALE-MIN_SCALE))*100)+"%"));}
        @Override protected void applyValue(){float scale=Math.round((MIN_SCALE+value*(MAX_SCALE-MIN_SCALE))*20)/20f;
            if(game)gameScale=scale;else inventoryScale=scale;}
    }
    private static final class DisplayScreen extends FlatScreen {
        private final Screen parent;
        private Button visibility;
        DisplayScreen(Screen parent){super("Lockout display");this.parent=parent;}
        @Override protected void init(){
            loadDisplay();int w=Math.min(260,width-16),l=(width-w)/2,t=30;
            addRenderableWidget(new ScaleSlider(l,t,w,true));
            addRenderableWidget(new ScaleSlider(l,t+26,w,false));
            visibility=addRenderableWidget(Button.builder(Component.literal("HUD"),b->{hudHidden=!hudHidden;saveDisplay();}).bounds(l,t+52,w,20).build());
            addRenderableWidget(Button.builder(Component.literal("Reset display defaults"),b->{gameScale=1;inventoryScale=1;hudHidden=false;saveDisplay();Minecraft.getInstance().setScreen(new DisplayScreen(parent));}).bounds(l,t+78,w,20).build());
            addRenderableWidget(Button.builder(Component.literal("Done"),b->onClose()).bounds(l,height-26,w,20).build());
        }
        @Override public boolean isPauseScreen(){return false;}
        @Override public void onClose(){saveDisplay();Minecraft.getInstance().setScreen(parent);}
        @Override public void removed(){saveDisplay();}
        @Override public void render(GuiGraphics g,int mx,int my,float partial){
            g.fill(0,0,width,height,0xff15191f);g.drawCenteredString(font,"LOCKOUT / Display",width/2,10,0xffffffff);
            visibility.setMessage(Component.literal(hudHidden?"In-game HUD: Hidden":"In-game HUD: Visible"));
            int w=Math.min(260,width-16),l=(width-w)/2;
            g.drawWordWrap(font,Component.literal("Scales are independent. 100% is the original automatic size; larger inventory boards are limited by available space. Toggle HUD: "+ClientKeys.TOGGLE.getTranslatedKeyMessage().getString()+" (Controls > Lockout Reborn)."),l,134,w,0xffcbd5df);
            super.render(g,mx,my,partial);
        }
    }
    private static final Map<String,String> GUIDE=loadGuide();
    private static Map<String,String> loadGuide(){
        Map<String,String> map=new HashMap<>();
        try(var in=ClientUI.class.getResourceAsStream("/lockout-guide.tsv")){
            if(in!=null)try(var reader=new java.io.BufferedReader(new java.io.InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8))){
                for(String line;(line=reader.readLine())!=null;){if(line.startsWith("#")||line.isBlank())continue;String[] p=line.split("\\t",2);if(p.length==2)map.put(p[0],p[1]);}
            }
        }catch(java.io.IOException ex){com.mojang.logging.LogUtils.getLogger().warn("Could not load Lockout guide",ex);}
        return Map.copyOf(map);
    }
    private static final class GuideScreen extends FlatScreen {
        private final Screen parent;private final Goal goal;
        private List<RecipeHolder<?>> recipes=List.of();private int recipeIndex=0,scroll=0;private boolean recipePage=false,loaded=false;
        private Button info,recipe,prev,next;
        GuideScreen(Screen parent,Goal goal){super("Objective guide");this.parent=parent;this.goal=goal;}
        private int panel(){return Math.min(width-16,400);}
        private int left(){return (width-panel())/2;}
        private int bottom(){return height-32;}
        private void loadRecipes(){
            if(loaded)return;loaded=true;
            var mc=Minecraft.getInstance();if(mc.level==null||mc.getConnection()==null||!Set.of("hold","craft").contains(goal.kind()))return;
            var item=BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(goal.target()));
            List<RecipeHolder<?>> found=new ArrayList<>();
            for(var holder:mc.getConnection().getRecipeManager().getRecipes()){
                try{
                    var r=holder.value();
                    if(r.isSpecial()||r.getIngredients().isEmpty())continue;
                    if(goal.kind().equals("craft")&&r.getType()!=RecipeType.CRAFTING)continue;
                    if(!r.getResultItem(mc.level.registryAccess()).is(item))continue;
                    found.add(holder);
                }catch(RuntimeException ignored){}
            }
            found.sort(Comparator.comparing(h->h.id().toString()));recipes=List.copyOf(found);
        }
        @Override protected void init(){
            loadRecipes();int l=left(),w=panel();
            addRenderableWidget(Button.builder(Component.literal("Back"),b->onClose()).bounds(l+w-44,5,44,20).build());
            info=addRenderableWidget(Button.builder(Component.literal("Guide"),b->{recipePage=false;scroll=0;}).bounds(l,30,w/2-2,20).build());
            recipe=addRenderableWidget(Button.builder(Component.literal("Recipes ("+recipes.size()+")"),b->{recipePage=true;scroll=0;}).bounds(l+w/2+2,30,w-w/2-2,20).build());
            recipe.active=!recipes.isEmpty();
            prev=addRenderableWidget(Button.builder(Component.literal("<"),b->{recipeIndex=Math.floorMod(recipeIndex-1,recipes.size());scroll=0;}).bounds(l,bottom()+5,28,20).build());
            next=addRenderableWidget(Button.builder(Component.literal(">"),b->{recipeIndex=(recipeIndex+1)%recipes.size();scroll=0;}).bounds(l+32,bottom()+5,28,20).build());
            if(goal.kind().equals("biome")){
                String page=Arrays.stream(goal.target().split("_")).map(x->x.substring(0,1).toUpperCase(Locale.ROOT)+x.substring(1)).collect(java.util.stream.Collectors.joining("_"));
                addRenderableWidget(Button.builder(Component.literal("Biome pictures / wiki"),b->{
                    String url="https://minecraft.wiki/w/"+page;
                    Minecraft.getInstance().setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(yes->{if(yes)net.minecraft.Util.getPlatform().openUri(java.net.URI.create(url));Minecraft.getInstance().setScreen(this);},Component.literal("Open Minecraft Wiki?"),Component.literal(url)));
                }).bounds(l+64,bottom()+5,w-64,20).build());
            }
        }
        @Override public boolean isPauseScreen(){return false;}
        @Override public void onClose(){Minecraft.getInstance().setScreen(parent);}
        @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
            if(!recipePage){scroll=Math.max(0,scroll+(vertical>0?-24:24));return true;}return super.mouseScrolled(x,y,horizontal,vertical);
        }
        private int paragraph(GuiGraphics g,String label,String value,int x,int y,int w){
            g.drawString(font,label,x,y,0xff8ac3ff,false);y+=12;
            var lines=font.split(Component.literal(value),w);
            for(var line:lines){g.drawString(font,line,x,y,0xffe2e6ed,false);y+=10;}
            return y+10;
        }
        private String hint(){
            String value=GUIDE.get(goal.id());if(value!=null)return value;
            return switch(goal.kind()){
                case "craft"->"Use the Recipes tab to see the crafting pattern. You must craft the item yourself; finding it in a chest does not count.";
                case "mine"->"Break the specified block yourself during the match. The drop is not the objective.";
                case "kill"->"Find and kill the named mob yourself. Player-attributed projectile kills also count.";
                case "advancement"->goal.description();
                case "dimension"->goal.target().equals("nether")?"Build and light a Nether portal, then travel through it.":"Locate a stronghold, fill its End portal frames with Eyes of Ender, and enter.";
                default->goal.description();
            };
        }
        @Override public void render(GuiGraphics g,int mx,int my,float partial){
            g.fill(0,0,width,height,0xff15191f);int l=left(),w=panel(),top=56;
            g.renderItem(icon(goal),l,6);
            g.drawString(font,font.plainSubstrByWidth(goal.title(),Math.max(10,w-72)),l+22,10,0xffffffff,true);
            prev.visible=next.visible=recipePage&&!recipes.isEmpty();prev.active=next.active=recipes.size()>1;
            ItemStack hover=ItemStack.EMPTY;
            if(!recipePage){
                int y=top-scroll;g.enableScissor(l,top,l+w,bottom());
                y=paragraph(g,"Objective",category(goal.kind())+" | "+List.of("Easy","Medium","Hard").get(goal.difficulty())+" | Target: "+goal.amount(),l,y,w);
                y=paragraph(g,"Completion requirement",goal.description(),l,y,w);
                y=paragraph(g,goal.kind().equals("biome")?"What to look for":"How to complete it",hint(),l,y,w);
                if(goal.kind().equals("hold")||goal.kind().equals("craft"))y=paragraph(g,"Exact item ID",ResourceLocation.withDefaultNamespace(goal.target()).toString(),l,y,w);
                if(goal.kind().equals("biome"))y=paragraph(g,"Check your location","The F3 debug screen shows your current biome. Enter the exact named biome; nearby lookalikes do not count.",l,y,w);
                g.disableScissor();scroll=Math.min(scroll,Math.max(0,y+scroll-bottom()));
            }else if(!recipes.isEmpty()){
                var holder=recipes.get(recipeIndex);var r=holder.value();var ingredients=r.getIngredients();var mc=Minecraft.getInstance();
                int cols=r instanceof ShapedRecipe shape?shape.getWidth():Math.min(3,Math.max(1,ingredients.size()));
                int rows=r instanceof ShapedRecipe shape?shape.getHeight():(ingredients.size()+cols-1)/cols;
                int side=Math.max(10,Math.min(22,Math.min((w-64)/Math.max(1,cols),(bottom()-top-24)/Math.max(1,rows))));
                String type=BuiltInRegistries.RECIPE_TYPE.getKey(r.getType()).getPath().replace('_',' ');
                g.drawString(font,"Recipe "+(recipeIndex+1)+"/"+recipes.size()+" | "+type+(r instanceof ShapedRecipe?" (shaped)":r.getType()==RecipeType.CRAFTING?" (shapeless)":""),l,top,0xff8ac3ff,false);
                int y=top+15, gx=l+4;
                for(int i=0;i<cols*rows;i++){
                    int x=gx+i%cols*side,yy=y+i/cols*side;g.fill(x,yy,x+side-1,yy+side-1,0xff343d47);
                    if(i>=ingredients.size())continue;ItemStack[] alternatives=ingredients.get(i).getItems();
                    if(alternatives.length==0)continue;
                    ItemStack stack=alternatives[(int)((System.currentTimeMillis()/1200)%alternatives.length)];
                    smallItem(g,stack,x+1,yy+1,Math.min(16,side-2));
                    if(mx>=x&&mx<x+side&&my>=yy&&my<yy+side)hover=stack;
                }
                int outX=gx+cols*side+20,outY=y+Math.max(0,(rows*side-20)/2);
                g.drawString(font,">",outX-13,outY+5,0xffdddddd,true);g.fill(outX,outY,outX+22,outY+22,0xff343d47);
                ItemStack result=r.getResultItem(mc.level.registryAccess());
                g.renderItem(result,outX+3,outY+3);g.renderItemDecorations(font,result,outX+3,outY+3);
                if(mx>=outX&&mx<outX+22&&my>=outY&&my<outY+22)hover=result;
                int note=y+rows*side+4;if(note+10<bottom())g.drawString(font,"Hover ingredients for names; alternatives rotate.",l,note,0xffaab7c7,false);
            }
            super.render(g,mx,my,partial);
            if(!hover.isEmpty())g.renderTooltip(font,hover,mx,my);
        }
    }
    private static final class SetupScreen extends FlatScreen {
        private final Screen parent;
        private int boardSize=5, difficulty=2, mode=0;
        private boolean initialized=false, fresh=false;
        private final String[] modes={"Solo","Free-for-all","Teams"};
        private final String[] modeIds={"solo","ffa","teams"};
        private final String[] presets={"Easy","Quick","Normal","Long"};
        private final String[] presetIds={"easy","quick","normal","long"};
        private final int[] sizes={3,5,7,9};
        private final List<Button> choices=new ArrayList<>();
        private Button start,stop,board,objectives,freshButton;
        private long pendingUntil=0;
        SetupScreen(Screen parent){super("Lockout");this.parent=parent;}
        private int panelWidth(){return Math.min(360,width-12);}
        private int left(){return (width-panelWidth())/2;}
        private int top(){return Math.max(2,(height-226)/2);}
        private boolean editable(){var v=PresetPacket.clientView;return v!=null&&v.editable();}
        private void row(int y,String[] labels,java.util.function.IntConsumer select){
            int l=left(),w=panelWidth();
            for(int i=0;i<labels.length;i++){final int idx=i;int x=l+i*w/labels.length;int end=l+(i+1)*w/labels.length;
                choices.add(addRenderableWidget(Button.builder(Component.literal(labels[i]),b->select.accept(idx)).bounds(x+2,y,end-x-4,20).build()));}
        }
        @Override protected void init(){
            choices.clear();
            if(!initialized){var p=PresetPacket.clientView;if(p!=null){boardSize=p.data().size();int d=Arrays.asList(presetIds).indexOf(p.data().difficulty());difficulty=d<0?2:d;}
                var connection=Minecraft.getInstance().getConnection();mode=connection!=null&&connection.getOnlinePlayers().size()>1?1:0;initialized=true;}
            int l=left(),w=panelWidth(),t=top();
            addRenderableWidget(Button.builder(Component.literal("Back"),b->onClose()).bounds(l+w-45,t,43,20).build());
            row(t+29,modes,i->mode=i);
            row(t+59,new String[]{"3 x 3","5 x 5","7 x 7","9 x 9"},i->boardSize=sizes[i]);
            row(t+89,presets,i->difficulty=i);
            freshButton=addRenderableWidget(Button.builder(Component.literal("Fresh start: OFF"),b->fresh=!fresh).bounds(l+2,t+113,w-4,20).build());
            start=addRenderableWidget(Button.builder(Component.literal("Start match"),b->startSelected()).bounds(l+2,t+140,w/2-4,22).build());
            stop=addRenderableWidget(Button.builder(Component.literal("Cancel round"),b->confirmCancel(this)).bounds(l+w/2+2,t+140,w-w/2-4,22).build());
            board=addRenderableWidget(Button.builder(Component.literal("Current board"),b->Minecraft.getInstance().setScreen(new BoardScreen(this))).bounds(l+2,t+166,w/2-4,20).build());
            objectives=addRenderableWidget(Button.builder(Component.literal("All objectives"),b->Minecraft.getInstance().setScreen(new ObjectiveScreen(this,null))).bounds(l+w/2+2,t+166,w-w/2-4,20).build());
        }
        private void startSelected(){
            if(!fresh){request("start");return;}
            Minecraft.getInstance().setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(yes->{
                Minecraft.getInstance().setScreen(this);if(yes)request("fresh");
            },Component.literal("Erase participant inventories?"),Component.literal("Fresh start permanently clears every participant's items and XP, then moves them to a new shared spawn.")));
        }
        private void request(String action){
            MatchFeedbackPacket.latest=null;
            pendingUntil=System.currentTimeMillis()+4000;
            PacketDistributor.sendToServer(new MatchActionPacket(action,modeIds[mode],boardSize,presetIds[difficulty]));
        }
        @Override public boolean isPauseScreen(){return false;}
        @Override public void onClose(){Minecraft.getInstance().setScreen(parent);}
        @Override public void render(GuiGraphics g,int mx,int my,float partial){
            int l=left(),w=panelWidth(),t=top();
            g.fill(0,0,width,height,0xff15191f);
            g.drawString(font,"LOCKOUT / Match setup",l+4,t+6,0xffffffff,true);
            g.drawString(font,"Game mode",l+4,t+18,0xffb6c2d1,false);
            g.drawString(font,"Board size",l+4,t+48,0xffb6c2d1,false);
            String target=Rules.majority(boardSize*boardSize)+" / "+(boardSize*boardSize)+" for majority";
            g.drawString(font,target,l+w-4-font.width(target),t+48,0xff92e0a7,false);
            g.drawString(font,"Difficulty",l+4,t+78,0xffb6c2d1,false);
            var v=BoardPacket.clientView;
            var feedback=MatchFeedbackPacket.latest;
            if(feedback!=null)pendingUntil=0;
            boolean pending=System.currentTimeMillis()<pendingUntil;
            String info=mode==0?"Solo stopwatch / "+Rules.majority(boardSize*boardSize)+" objectives":mode==1?"All eligible players / free-for-all":"Vanilla scoreboard teams / 2 or more teams";
            
            String status=v==null?(fresh?"Fresh spawn / inventory and XP reset":info):v.countdown()>0?"Starting in "+v.countdown():(v.active()?"Running: ":"Finished: ")+(v.solo()?"Solo":"Multiplayer")+" / "+time(v.seconds());
            if(!editable())status="Read only: host or operator required";
            g.drawString(font,font.plainSubstrByWidth(status,w-8),l+4,t+190,0xffcbd5df,false);
            String msg=pending?"Waiting for server...":feedback==null?"":feedback.message();
            if(!msg.isEmpty())g.drawWordWrap(font,Component.literal(msg),l+4,t+202,w-8,feedback!=null&&!feedback.success()?0xffff8b8b:0xff9bdfae);
            for(int i=0;i<choices.size();i++){Button b=choices.get(i);boolean selected=i<3?i==mode:i<7?sizes[i-3]==boardSize:i-7==difficulty;b.active=editable()&&!pending;
                String label=i<3?modes[i]:i<7?sizes[i-3]+" x "+sizes[i-3]:presets[i-7];b.setMessage(Component.literal((selected?"> ":"")+label));}
            freshButton.active=editable()&&!pending;freshButton.setMessage(Component.literal(fresh?"Fresh start: ON (clears items & XP)":"Fresh start: OFF (keep items & XP)"));
            start.active=editable()&&!pending&&(v==null||!v.active());
            stop.active=editable()&&!pending&&v!=null;stop.setMessage(Component.literal(v!=null&&v.active()?"Cancel round":"Clear board"));board.active=v!=null;
            super.render(g,mx,my,partial);
            for(int i=0;i<choices.size();i++){Button b=choices.get(i);boolean selected=i<3?i==mode:i<7?sizes[i-3]==boardSize:i-7==difficulty;if(selected)g.renderOutline(b.getX(),b.getY(),b.getWidth(),b.getHeight(),0xff78b9ff);}
        }
    }
    private static final class BoardScreen extends FlatScreen {
        private final Screen parent; private int selected=-1;
        BoardScreen(Screen parent){super("Lockout Board");this.parent=parent;}
        private int tile(BoardPacket.View v){return Math.max(18,Math.min(35,Math.min((width-30)/v.size(),(height-87)/v.size())));}
        private int left(BoardPacket.View v){return (width-tile(v)*v.size())/2;}
        private int top(){return 30;}
        private int at(BoardPacket.View v,double x,double y){int l=left(v),t=top(),s=tile(v);if(x<l||y<t||x>=l+s*v.size()||y>=t+s*v.size())return -1;return (int)((y-t)/s)*v.size()+(int)((x-l)/s);}
        @Override protected void init(){
            addRenderableWidget(Button.builder(Component.literal("Back"),b->onClose()).bounds(width-48,5,43,20).build());
            addRenderableWidget(Button.builder(Component.literal("All objectives"),b->{var v=BoardPacket.clientView;String id=v!=null&&selected>=0&&selected<v.goals().size()?v.goals().get(selected).id():null;Minecraft.getInstance().setScreen(new ObjectiveScreen(this,id));}).bounds(width-144,5,92,20).build());
        }
        @Override public boolean isPauseScreen(){return false;}
        @Override public void onClose(){Minecraft.getInstance().setScreen(parent);}
        @Override public boolean mouseClicked(double x,double y,int button){var v=BoardPacket.clientView;if(v!=null&&button==0){int i=at(v,x,y);if(i>=0){selected=i;Minecraft.getInstance().setScreen(new GuideScreen(this,v.goals().get(i)));return true;}}return super.mouseClicked(x,y,button);}
        @Override public void render(GuiGraphics g,int mx,int my,float partial){
            g.fill(0,0,width,height,0xff101318);var v=BoardPacket.clientView;
            if(v==null){g.drawCenteredString(font,"No active board — use All objectives to edit the preset",width/2,height/2,0xffffffff);super.render(g,mx,my,partial);return;}
            String title=v.countdown()>0?"START IN "+v.countdown():v.solo()?(v.active()?"SOLO / ":"FINISHED / ")+time(v.seconds()):v.active()?"LOCKOUT / "+time(v.seconds()):v.winner()==-2?"DRAW":v.names().get(v.winner())+" WINS";
            g.drawString(font,font.plainSubstrByWidth(title,Math.max(20,width-154)),6,10,0xffffffff,true);int s=tile(v),l=left(v),t=top();
            for(int i=0;i<v.goals().size();i++){int x=l+(i%v.size())*s,y=t+(i/v.size())*s;cell(g,v,i,x,y,s-1,false);if(i==selected)g.renderOutline(x,y,s-1,s-1,0xffffffff);}
            int bottom=t+s*v.size()+3; int cols=Math.min(4,v.names().size());
            if(v.solo())g.drawString(font,v.scores()[0]+" / "+Rules.majority(v.goals().size())+" objectives",6,bottom,color(0),true);
            else for(int i=0;i<v.names().size();i++){int w=width/cols;String a=(i+1)+". "+v.names().get(i)+" "+v.scores()[i]+(i==v.you()?" *":"");g.drawString(font,font.plainSubstrByWidth(a,w-8),4+(i%cols)*w,bottom+(i/cols)*10,color(i),true);}
            int hover=at(v,mx,my);int idx=hover>=0?hover:selected;int detail=bottom+((v.names().size()+cols-1)/cols)*10+3;
            if(idx>=0&&idx<v.goals().size()){
                Goal goal=v.goals().get(idx);int owner=v.owners()[idx];
                g.drawString(font,goal.title()+" / "+List.of("Easy","Medium","Hard").get(goal.difficulty()),6,detail,0xffffffff,true);
                g.drawWordWrap(font,Component.literal(goal.description()),6,detail+11,width-12,0xffdddddd);
                String state=owner<0?"Unclaimed":"Claimed by "+v.names().get(owner);g.drawString(font,state,6,height-12,color(owner),true);
                
            }else g.drawString(font,"Hover or click a square to inspect its objective.",6,detail,0xffcccccc,true);
            super.render(g,mx,my,partial);
            if(hover>=0)goalTooltip(g,v,hover,mx,my);
        }
    }
    private static final class ObjectiveScreen extends FlatScreen {
        private static final List<Goal> ALL=Goals.load();
        private static final String[] KINDS={"All","hold","craft","kill","mine","biome","dimension","advancement","custom","state"};
        private static final String[] KIND_LABELS={"All types","Obtain","Craft","Kill","Mine","Biomes","Dimensions","Advancements","Activities","Conditions"};
        private static final String[] DIFFICULTIES={"Any difficulty","Easy","Medium","Hard"};
        private static final String[] STATES={"Any status","Enabled","Disabled"};
        private static final String[] SORTS={"A-Z","Z-A","Difficulty","Type"};
        private final Screen parent;
        private String selected,query="",notice="";
        private int category=0,difficulty=0,state=0,sort=0,offset=0;
        private EditBox search;
        private Button typeButton,diffButton,stateButton,sortButton,toggle,copy,prev,next;
        private List<Goal> filtered=List.of();
        private PresetPacket.View lastView;
        ObjectiveScreen(Screen parent,String selected){super("Objective browser");this.parent=parent;this.selected=selected;}
        private int listTop(){return 76;}
        private int listBottom(){return Math.max(listTop()+23,height-75);}
        private int visible(){return Math.max(1,(listBottom()-listTop())/23);}
        private Set<String> disabled(){var v=PresetPacket.clientView;return v==null?Set.of():v.data().disabled();}
        private boolean editable(){var v=PresetPacket.clientView;return v!=null&&v.editable();}
        private Goal selectedGoal(){return ALL.stream().filter(g->g.id().equals(selected)).findFirst().orElse(null);}
        private void refresh(){
            var exclusions=disabled();String q=query.toLowerCase(Locale.ROOT).trim();
            Comparator<Goal> byName=Comparator.comparing(Goal::title,String.CASE_INSENSITIVE_ORDER).thenComparing(Goal::id);
            Comparator<Goal> comparator=switch(sort){case 1->byName.reversed();case 2->Comparator.comparingInt(Goal::difficulty).thenComparing(byName);case 3->Comparator.comparing(Goal::kind).thenComparing(byName);default->byName;};
            filtered=ALL.stream().filter(g->category==0||g.kind().equals(KINDS[category]))
                .filter(g->difficulty==0||g.difficulty()==difficulty-1)
                .filter(g->state==0||(state==2)==exclusions.contains(g.id()))
                .filter(g->q.isEmpty()||Arrays.stream(q.split("\\s+")).allMatch(word->(g.title()+" "+g.description()+" "+g.id()).toLowerCase(Locale.ROOT).contains(word)))
                .sorted(comparator).toList();
            offset=Math.max(0,Math.min(offset,Math.max(0,filtered.size()-visible())));
            lastView=PresetPacket.clientView;
        }
        private void changed(){offset=0;refresh();}
        @Override protected void init(){
            addRenderableWidget(Button.builder(Component.literal("Back"),b->onClose()).bounds(width-47,5,42,20).build());
            copy=addRenderableWidget(Button.builder(Component.literal("Copy preset"),b->{var v=PresetPacket.clientView;if(v!=null){Minecraft.getInstance().keyboardHandler.setClipboard(Presets.export(v.data()));notice="Preset copied to clipboard.";}}).bounds(width-133,5,82,20).build());
            search=new EditBox(font,6,28,width-12,18,Component.literal("Search objectives"));search.setMaxLength(160);search.setValue(query);search.setResponder(s->{query=s;changed();});addRenderableWidget(search);
            int w=(width-15)/4;
            typeButton=addRenderableWidget(Button.builder(Component.literal(KIND_LABELS[category]),b->{category=(category+1)%KINDS.length;b.setMessage(Component.literal(KIND_LABELS[category]));changed();}).bounds(6,49,w,20).build());
            diffButton=addRenderableWidget(Button.builder(Component.literal(DIFFICULTIES[difficulty]),b->{difficulty=(difficulty+1)%DIFFICULTIES.length;b.setMessage(Component.literal(DIFFICULTIES[difficulty]));changed();}).bounds(7+w,49,w,20).build());
            stateButton=addRenderableWidget(Button.builder(Component.literal(STATES[state]),b->{state=(state+1)%STATES.length;b.setMessage(Component.literal(STATES[state]));changed();}).bounds(8+2*w,49,w,20).build());
            sortButton=addRenderableWidget(Button.builder(Component.literal(SORTS[sort]),b->{sort=(sort+1)%SORTS.length;b.setMessage(Component.literal(SORTS[sort]));changed();}).bounds(9+3*w,49,w,20).build());
            prev=addRenderableWidget(Button.builder(Component.literal("<"),b->{offset=Math.max(0,offset-visible());}).bounds(width-50,listBottom()+2,20,16).build());
            next=addRenderableWidget(Button.builder(Component.literal(">"),b->{offset=Math.min(Math.max(0,filtered.size()-visible()),offset+visible());}).bounds(width-26,listBottom()+2,20,16).build());
            toggle=addRenderableWidget(Button.builder(Component.literal("Disable"),b->{Goal goal=selectedGoal();if(goal!=null&&editable()){PacketDistributor.sendToServer(new PresetEditPacket(goal.id(),disabled().contains(goal.id())));notice="Change applies to future boards.";}}).bounds(width-89,height-22,83,17).build());
            refresh();if(selected!=null){for(int i=0;i<filtered.size();i++)if(filtered.get(i).id().equals(selected)){offset=Math.min(i,Math.max(0,filtered.size()-visible()));break;}}
        }
        @Override public boolean isPauseScreen(){return false;}
        @Override public void onClose(){Minecraft.getInstance().setScreen(parent);}
        @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
            if(y>=listTop()&&y<=listBottom()){offset=Math.max(0,Math.min(Math.max(0,filtered.size()-visible()),offset+(vertical>0?-3:3)));return true;}return super.mouseScrolled(x,y,horizontal,vertical);
        }
        @Override public boolean mouseClicked(double x,double y,int button){
            if(button==0&&x>=6&&x<width-6&&y>=listTop()&&y<listTop()+visible()*23){int i=offset+(int)(y-listTop())/23;if(i<filtered.size()){selected=filtered.get(i).id();if(x>=width-73&&editable()){PacketDistributor.sendToServer(new PresetEditPacket(selected,disabled().contains(selected)));notice="Change applies to future boards.";}return true;}}
            return super.mouseClicked(x,y,button);
        }
        @Override public void render(GuiGraphics g,int mx,int my,float partial){
            if(lastView!=PresetPacket.clientView)refresh();
            g.fill(0,0,width,height,0xff171b21);
            g.drawString(font,"Objectives ("+ALL.size()+")",6,10,0xffffffff,true);
            Set<String> exclusions=disabled();
            for(int row=0;row<visible()&&offset+row<filtered.size();row++){
                Goal goal=filtered.get(offset+row);int y=listTop()+row*23;boolean off=exclusions.contains(goal.id());
                g.fill(6,y,width-6,y+22,goal.id().equals(selected)?0xff384655:row%2==0?0xff242b34:0xff20262e);
                g.renderItem(icon(goal),9,y+3);
                typeBadge(g,goal,18,y+12,7);
                g.drawString(font,font.plainSubstrByWidth(goal.title(),Math.max(10,width-108)),29,y+2,off?0xff9b9b9b:0xffffffff,false);
                String meta=KIND_LABELS[Arrays.asList(KINDS).indexOf(goal.kind())]+" / "+DIFFICULTIES[goal.difficulty()+1];
                g.drawString(font,font.plainSubstrByWidth(meta,Math.max(10,width-108)),29,y+12,0xffaab7c7,false);
                g.drawString(font,off?"Disabled":"Enabled",width-67,y+7,off?0xffe98282:0xff8adf9b,false);
            }
            if(filtered.isEmpty())g.drawCenteredString(font,"No matching objectives",width/2,listTop()+8,0xffbbbbbb);
            g.drawString(font,(filtered.isEmpty()?0:offset+1)+"-"+Math.min(offset+visible(),filtered.size())+" / "+filtered.size()+"  |  "+exclusions.size()+" disabled",6,listBottom()+6,0xffc8d0dc,false);
            Goal goal=selectedGoal();int detail=listBottom()+22;
            if(goal!=null){g.drawString(font,font.plainSubstrByWidth(goal.title()+" ["+goal.id()+"]",width-12),6,detail,0xffffffff,false);g.drawWordWrap(font,Component.literal(goal.description()),6,detail+10,width-12,0xffc8d0dc);}
            else g.drawString(font,"Select a goal to see its description.",6,detail,0xffc8d0dc,false);
            String msg=!editable()?"Read only — host/operator can edit":notice.isEmpty()?"Changes affect future boards only":notice;
            g.drawString(font,font.plainSubstrByWidth(msg,width-100),6,height-17,0xffaab7c7,false);
            toggle.active=goal!=null&&editable();toggle.setMessage(Component.literal(goal!=null&&exclusions.contains(goal.id())?"Enable":"Disable"));copy.active=PresetPacket.clientView!=null;prev.active=offset>0;next.active=offset+visible()<filtered.size();
            super.render(g,mx,my,partial);
        }
    }
}
