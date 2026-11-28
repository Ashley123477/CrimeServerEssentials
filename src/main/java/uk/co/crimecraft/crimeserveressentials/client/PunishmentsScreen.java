package uk.co.crimecraft.crimeserveressentials.client;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import uk.co.crimecraft.crimeserveressentials.module.utility.history.HistoryPayload;

/** Staff-only read-only history panel. Server permissions control every page/filter request. */
public final class PunishmentsScreen extends Screen {
    private static final int TEXT=0xffedf0f5,MUTED=0xff99a5b8,ACCENT=0xff00b88c;
    private static final List<String> FILTERS=List.of("all","active","notes","warn","mute","ban","freeze","removals");
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm").withZone(ZoneId.systemDefault());
    private HistoryPayload state;
    private EditBox target,search;private int left,top,w,h,scroll,viewHeight;
    private Button previous,next,filter;
    private final ArrayDeque<HistoryPayload.Action> queue=new ArrayDeque<>();
    private long nextRequest,searchDue;private String pendingSearch;private int ticks;
    public PunishmentsScreen(HistoryPayload state){super(Component.literal("Player dossier"));this.state=state;}
    public static void receive(HistoryPayload payload){
        var mc=Minecraft.getInstance();if(mc.player==null)return;
        if(payload.open()&&payload.allowed())mc.setScreen(new PunishmentsScreen(payload));
        else if(mc.screen instanceof PunishmentsScreen screen&&screen.state.token().equals(payload.token())){
            if(!payload.allowed()){mc.setScreen(null);mc.player.displayClientMessage(Component.literal(payload.feedback()),false);}
            else{boolean changed=!screen.state.entries().equals(payload.entries())||!screen.state.target().equals(payload.target())||screen.state.page()!=payload.page();screen.state=payload;if(changed)screen.scroll=0;screen.updateControls();}
        }
    }
    @Override protected void init(){
        w=Math.min(720,width-20);h=Math.min(460,height-20);left=(width-w)/2;top=(height-h)/2;viewHeight=Math.max(30,h-184);
        String oldTarget=target==null?state.target():target.getValue(),oldSearch=search==null?state.query():search.getValue();
        target=new EditBox(font,left+20,top+42,w-134,20,Component.literal("Player name or UUID"));target.setMaxLength(48);target.setValue(oldTarget);target.setHint(Component.literal("Player name or UUID"));addRenderableWidget(target);
        addRenderableWidget(new Button(left+w-106,top+42,86,20,"Load player",()->request("target",target.getValue(),0)));
        search=new EditBox(font,left+20,top+70,w-154,20,Component.literal("Search reasons or staff"));search.setMaxLength(64);search.setValue(oldSearch);search.setHint(Component.literal("Search action, staff or reason"));
        search.setResponder(value->{pendingSearch=value;searchDue=System.nanoTime()+300_000_000L;});addRenderableWidget(search);
        filter=addRenderableWidget(new Button(left+w-126,top+70,106,20,"",()->{int index=FILTERS.indexOf(state.filter());request("filter",FILTERS.get((index+1)%FILTERS.size()),0);}));
        addRenderableWidget(new Button(left+20,top+h-65,84,20,"Audit (7d)",()->request("audit","",0)));
        addRenderableWidget(new Button(left+110,top+h-65,84,20,"Snapshots",()->request("snapshots","",0)));
        previous=addRenderableWidget(new Button(left+20,top+h-38,28,20,"<",()->request("page","",state.page()-1)));
        next=addRenderableWidget(new Button(left+54,top+h-38,28,20,">",()->request("page","",state.page()+1)));
        addRenderableWidget(new Button(left+w-92,top+h-38,72,20,"Close",this::onClose));updateControls();
    }
    private void updateControls(){if(filter==null)return;filter.setMessage(Component.literal("Type: "+state.filter()));previous.active=state.page()>0;next.active=(state.page()+1)*HistoryPayload.PAGE_SIZE<state.total();}
    private void request(String action,String value,int page){
        if(queue.size()>=8)return;
        if(action.equals("query"))queue.removeIf(p->p.action().equals("query"));
        queue.addLast(new HistoryPayload.Action(state.token(),action,value,page));
    }
    @Override public void tick(){
        long now=System.nanoTime();if(pendingSearch!=null&&now>=searchDue){request("query",pendingSearch,0);pendingSearch=null;}
        if(++ticks>=40){ticks=0;if(queue.isEmpty()&&pendingSearch==null)request("refresh","",state.page());}
        if(!queue.isEmpty()&&now>=nextRequest&&minecraft.getConnection()!=null){PacketDistributor.sendToServer(queue.removeFirst());nextRequest=now+350_000_000L;}
    }
    private String fit(String text,int space){return font.width(text)<=space?text:font.plainSubstrByWidth(text,Math.max(0,space-font.width("...")))+"...";}
    @Override public void render(GuiGraphics g,int x,int y,float delta){
        g.fill(0,0,width,height,0xd80a0d14);g.fill(left,top,left+w,top+h,0xff101b1e);g.fill(left,top,left+w,top+3,ACCENT);
        g.drawString(font,"Player dossier",left+20,top+17,TEXT,false);
        String heading=state.target().isEmpty()?"Load a player to view their history":state.target()+" • "+state.total()+" records • "+(state.filter().equals("active")?"current restrictions":state.filter().equals("notes")?"staff notes":"historical actions");
        g.drawString(font,fit(heading,w-40),left+20,top+100,MUTED,false);
        int viewTop=top+116;g.enableScissor(left+20,viewTop,left+w-20,viewTop+viewHeight);
        for(int i=0;i<state.entries().size();i++){
            var entry=state.entries().get(i);int row=viewTop+i*52-scroll;g.fill(left+20,row,left+w-20,row+47,0xff182b30);
            g.drawString(font,fit(entry.action()+" — "+entry.staff()+" — "+DATE.format(Instant.ofEpochMilli(entry.time())),w-56),left+28,row+6,entry.action().equals("note-withdrawn")?0xfff3b165:ACCENT,false);
            g.drawString(font,fit(entry.reason(),w-56),left+28,row+20,TEXT,false);
            String expiry=entry.action().startsWith("note")?"Staff note":entry.expiry()==Long.MAX_VALUE?"Duration: indefinite":entry.expiry()>0?"Recorded expiry: "+DATE.format(Instant.ofEpochMilli(entry.expiry())):"No expiry recorded";
            g.drawString(font,fit(expiry,w-56),left+28,row+34,MUTED,false);
        }
        g.disableScissor();
        int contentHeight=state.entries().size()*52;
        if(contentHeight>viewHeight){
            int thumb=Math.max(14,viewHeight*viewHeight/contentHeight),offset=scroll*(viewHeight-thumb)/(contentHeight-viewHeight);
            g.fill(left+w-16,viewTop,left+w-13,viewTop+viewHeight,0xff263245);
            g.fill(left+w-16,viewTop+offset,left+w-13,viewTop+offset+thumb,ACCENT);
        }
        super.render(g,x,y,delta);
        g.drawString(font,fit(state.feedback().isEmpty()?"Page "+(state.page()+1)+" / "+Math.max(1,(state.total()+HistoryPayload.PAGE_SIZE-1)/HistoryPayload.PAGE_SIZE):state.feedback(),w-190),left+96,top+h-32,MUTED,false);
        if(x>=left+20&&x<=left+w-20&&y>=viewTop&&y<viewTop+viewHeight){int index=(y-viewTop+scroll)/52;if(index>=0&&index<state.entries().size()){
            var entry=state.entries().get(index);g.renderTooltip(font,font.split(Component.literal(entry.action()+"\nStaff: "+entry.staff()+"\n"+entry.reason()+(entry.noteId().isEmpty()?"":"\nNote ID: "+entry.noteId()+"\nClick for original and revision history in chat")),Math.max(100,Math.min(360,width-40))),x,y);
        }}
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button==0&&state.filter().equals("notes")&&x>=left+20&&x<=left+w-20&&y>=top+116&&y<top+116+viewHeight){
            int index=((int)y-top-116+scroll)/52;
            if(index>=0&&index<state.entries().size()&&!state.entries().get(index).noteId().isEmpty()){
                request("notehistory",state.entries().get(index).noteId(),0);return true;
            }
        }
        return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){if(y>=top+116&&y<=top+116+viewHeight){scroll=Math.clamp(scroll-(int)(dy*24),0,Math.max(0,state.entries().size()*52-viewHeight));return true;}return super.mouseScrolled(x,y,dx,dy);}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float delta){}
    @Override public void onClose(){minecraft.setScreen(null);}
    @Override public void removed(){if(minecraft.getConnection()!=null)PacketDistributor.sendToServer(new HistoryPayload.Action(state.token(),"close","",0));}
    @Override public boolean isPauseScreen(){return false;}
    private class Button extends AbstractButton {
        private final Runnable action;
        Button(int x,int y,int w,int h,String label,Runnable action){super(x,y,w,h,Component.literal(label));this.action=action;}
        @Override public void onPress(){action.run();}
        @Override protected void renderWidget(GuiGraphics g,int x,int y,float delta){g.fill(getX(),getY(),getX()+getWidth(),getY()+getHeight(),active&&isHoveredOrFocused()?0xff39465a:0xff263245);g.drawString(font,getMessage(),getX()+5,getY()+(getHeight()-8)/2,active?TEXT:0xff667388,false);}
        @Override protected void updateWidgetNarration(NarrationElementOutput output){defaultButtonNarrationText(output);}
    }
}
