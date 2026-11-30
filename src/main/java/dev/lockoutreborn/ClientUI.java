package dev.lockoutreborn;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.client.gui.screens.Screen;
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
    private static ItemStack icon(Goal goal){return ICONS.computeIfAbsent(goal.icon(),s->{var item=BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(s));return new ItemStack(item==Items.AIR?Items.PAPER:item);});}
    private static int alpha(int c,int a){return (c&0xffffff)|(a<<24);}
    private static void cell(GuiGraphics g,BoardPacket.View v,int i,int x,int y,int size,boolean hud){
        int owner=v.owners()[i]; int c=color(owner);
        g.fill(x,y,x+size,y+size,owner<0?(hud?0x70202429:0xff252a31):alpha(c,hud?115:155));
        g.renderOutline(x,y,size,size,alpha(c,owner<0?100:255));
        g.renderItem(icon(v.goals().get(i)),x+(size-16)/2,y+(size-16)/2);
        if(owner>=0){g.fill(x+1,y+size-3,x+size-1,y+size-1,c);g.drawString(Minecraft.getInstance().font,Integer.toString(owner+1),x+2,y+1,0xffffffff,true);}
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event){
        Minecraft mc=Minecraft.getInstance();var v=BoardPacket.clientView;
        if(v==null||mc.player==null||mc.screen!=null||mc.options.hideGui)return;
        GuiGraphics g=event.getGuiGraphics(); int s=20, pitch=21, x=5,y=5;
        float scale=Math.min(0.85f,Math.min((g.guiWidth()*0.37f)/(v.size()*pitch+10),(g.guiHeight()*0.57f)/(v.size()*pitch+50)));
        g.pose().pushPose();g.pose().scale(scale,scale,1);
        String title=v.solo()?(v.active()?"SOLO  ":"DONE  ")+time(v.seconds()):v.active()?"LOCKOUT  "+time(v.seconds()):v.winner()==-2?"LOCKOUT  DRAW":"LOCKOUT  FINISHED";
        g.drawString(mc.font,title,x,y,0xffdddddd,true);y+=12;
        for(int i=0;i<v.goals().size();i++)cell(g,v,i,x+(i%v.size())*pitch,y+(i/v.size())*pitch,s,true);
        y+=v.size()*pitch+2;
        if(v.solo())g.drawString(mc.font,v.scores()[0]+" / "+Rules.majority(v.goals().size())+" objectives",x,y,color(0),true);
        else for(int i=0;i<v.names().size();i+=2){int row=i/2;String a=(i+1)+": "+v.scores()[i]+(v.you()==i?"*":"");g.drawString(mc.font,a,x,y+row*10,color(i),true);if(i+1<v.names().size())g.drawString(mc.font,(i+2)+": "+v.scores()[i+1]+(v.you()==i+1?"*":""),x+48,y+row*10,color(i+1),true);}
        g.pose().popPose();
    }
    private static String time(int s){return String.format(Locale.ROOT,"%02d:%02d",s/60,s%60);}
    @SubscribeEvent public static void inventory(ScreenEvent.Init.Post e){
        if(e.getScreen() instanceof InventoryScreen parent && PresetPacket.clientView!=null){
            e.addListener(Button.builder(Component.literal("Lockout v"),b->Minecraft.getInstance().setScreen(new BoardScreen(parent))).bounds(5,5,82,20).build());
        }
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){BoardPacket.clientView=null;PresetPacket.clientView=null;PresetPacket.pendingCopy=null;ICONS.clear();}
    @SubscribeEvent public static void clientTick(ClientTickEvent.Post e){
        String copy=PresetPacket.pendingCopy;if(copy!=null){PresetPacket.pendingCopy=null;Minecraft.getInstance().keyboardHandler.setClipboard(copy);}
    }
    private static final class BoardScreen extends Screen {
        private final Screen parent; private int selected=-1;
        BoardScreen(Screen parent){super(Component.literal("Lockout Board"));this.parent=parent;}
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
        @Override public boolean mouseClicked(double x,double y,int button){var v=BoardPacket.clientView;if(v!=null&&button==0){int i=at(v,x,y);if(i>=0){selected=i;return true;}}return super.mouseClicked(x,y,button);}
        @Override public void render(GuiGraphics g,int mx,int my,float partial){
            g.fill(0,0,width,height,0xe0101318);var v=BoardPacket.clientView;
            if(v==null){g.drawCenteredString(font,"No active board — use All objectives to edit the preset",width/2,height/2,0xffffffff);super.render(g,mx,my,partial);return;}
            String title=v.solo()?(v.active()?"SOLO / ":"FINISHED / ")+time(v.seconds()):v.active()?"LOCKOUT / "+time(v.seconds()):v.winner()==-2?"DRAW":v.names().get(v.winner())+" WINS";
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
                if(hover>=0){g.renderTooltip(font,List.of(Component.literal(goal.title()),Component.literal(state)),Optional.empty(),mx,my);}
            }else g.drawString(font,"Hover or click a square to inspect its objective.",6,detail,0xffcccccc,true);
            super.render(g,mx,my,partial);
        }
    }
    private static final class ObjectiveScreen extends Screen {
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
        ObjectiveScreen(Screen parent,String selected){super(Component.literal("Objective browser"));this.parent=parent;this.selected=selected;}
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
