package uk.co.crimecraft.crimeserveressentials.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;
import uk.co.crimecraft.crimeserveressentials.module.disclaimer.DisclaimerPayload;

/** Scrollable first-join policy panel with separate acknowledgement and age/consent controls. */
public final class DisclaimerScreen extends Screen {
    private static DisclaimerPayload waiting;
    private static final int TEXT=0xffedf0f5,MUTED=0xffa4adbc,ACCENT=0xff00b88c;
    private final DisclaimerPayload state;
    private List<FormattedCharSequence> lines;
    private int left,top,panelWidth,panelHeight,viewTop,viewHeight,scroll;
    private boolean reachedEnd,read,age,sent;
    private boolean draggingScrollbar;
    private double scrollbarGrab;
    private String feedback="";
    private PanelButton accept,readButton,ageButton;
    public DisclaimerScreen(DisclaimerPayload state){super(Component.literal("Server disclaimer"));this.state=state;}
    public static void receive(DisclaimerPayload payload){
        var mc=Minecraft.getInstance();if(mc.player==null)return;
        if(payload.open())waiting=payload;
        else if(mc.screen instanceof DisclaimerScreen screen&&screen.state.token().equals(payload.token())){
            if(payload.accepted())mc.setScreen(null);else{screen.sent=false;screen.feedback=payload.feedback();screen.updateControls();}
        }
    }
    public static void registerEvents(net.neoforged.bus.api.IEventBus bus){
        bus.addListener((net.neoforged.neoforge.client.event.ClientTickEvent.Post event)->{
            var mc=Minecraft.getInstance();
            if(waiting!=null&&mc.player!=null&&(mc.screen==null||mc.screen instanceof DisclaimerScreen)){var next=waiting;waiting=null;mc.setScreen(new DisclaimerScreen(next));}
        });
        bus.addListener((net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event)->waiting=null);
    }
    @Override protected void init(){
        panelWidth=Math.min(680,width-20);panelHeight=Math.min(500,height-16);left=(width-panelWidth)/2;top=(height-panelHeight)/2;
        viewTop=top+60;viewHeight=Math.max(20,panelHeight-190);lines=font.split(Component.literal(state.text()),panelWidth-54);
        draggingScrollbar=false;scroll=Math.min(scroll,maxScroll());reachedEnd|=scroll==maxScroll();
        int footer=top+panelHeight-104;
        readButton=addRenderableWidget(new PanelButton(left+20,footer,panelWidth-40,21,Component.empty(),()->{if(reachedEnd){read=!read;updateControls();}}));
        ageButton=addRenderableWidget(new PanelButton(left+20,footer+25,panelWidth-40,21,Component.empty(),()->{age=!age;updateControls();}));
        int buttonWidth=(panelWidth-52)/3,buttons=top+panelHeight-39;
        accept=addRenderableWidget(new PanelButton(left+20,buttons,buttonWidth,24,Component.literal("Accept & join"),()->respond(false)));
        addRenderableWidget(new PanelButton(left+26+buttonWidth,buttons,buttonWidth,24,Component.literal("Decline & leave"),()->respond(true)));
        if(!state.url().isEmpty())addRenderableWidget(new PanelButton(left+32+buttonWidth*2,buttons,buttonWidth,24,Component.literal("Original page"),()->{
            try{var uri=java.net.URI.create(state.url());if("https".equalsIgnoreCase(uri.getScheme())&&uri.getHost()!=null&&uri.getUserInfo()==null)ConfirmLinkScreen.confirmLinkNow(this,state.url());}catch(IllegalArgumentException ignored){}
        }));
        updateControls();
    }
    private int maxScroll(){return Math.max(0,lines.size()*11-viewHeight);}
    private int thumbHeight(){return Math.min(viewHeight,Math.max(12,viewHeight*viewHeight/Math.max(1,lines.size()*11)));}
    private int thumbTop(){return viewTop+(viewHeight-thumbHeight())*scroll/Math.max(1,maxScroll());}
    private void setScroll(int next){scroll=Math.clamp(next,0,maxScroll());reachedEnd|=scroll==maxScroll();updateControls();}
    private void dragScrollbar(double y){
        int travel=viewHeight-thumbHeight();
        if(travel>0)setScroll((int)Math.round((y-viewTop-scrollbarGrab)*maxScroll()/travel));
    }
    private void updateControls(){
        readButton.setMessage(Component.literal((read?"[x] ":"[ ] ")+"I have read and acknowledge the disclaimer"));readButton.active=reachedEnd&&!sent;
        ageButton.setMessage(Component.literal((age?"[x] ":"[ ] ")+"I am 18+, or have parent/guardian consent"));ageButton.active=!sent;
        accept.active=reachedEnd&&read&&age&&!sent;
    }
    private void respond(boolean decline){
        if(sent||!decline&&(!read||!age||!reachedEnd))return;
        if(minecraft!=null&&minecraft.getConnection()!=null){sent=true;PacketDistributor.sendToServer(new DisclaimerPayload.Acknowledge(state.token(),read,age,decline));updateControls();}
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(x>=left+20&&x<=left+panelWidth-20&&y>=viewTop&&y<=viewTop+viewHeight){setScroll(scroll-(int)(dy*33));return true;}
        return super.mouseScrolled(x,y,dx,dy);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button==0&&maxScroll()>0&&x>=left+panelWidth-30&&x<=left+panelWidth-20&&y>=viewTop&&y<viewTop+viewHeight){
            int thumb=thumbTop();
            boolean grabbing=y>=thumb&&y<thumb+thumbHeight();
            scrollbarGrab=grabbing?y-viewTop-(viewHeight-thumbHeight())*(double)scroll/maxScroll():thumbHeight()/2.0;
            draggingScrollbar=true;if(!grabbing)dragScrollbar(y);return true;
        }
        return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(button==0&&draggingScrollbar){dragScrollbar(y);return true;}
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int button){
        if(button==0&&draggingScrollbar){draggingScrollbar=false;return true;}
        return super.mouseReleased(x,y,button);
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(key==264||key==265||key==266||key==267||key==269){
            int next=key==269?maxScroll():scroll+(key==264?11:key==265?-11:key==266?-viewHeight:viewHeight);
            setScroll(next);return true;
        }
        return super.keyPressed(key,scan,modifiers);
    }
    @Override public void render(GuiGraphics g,int x,int y,float delta){
        g.fill(0,0,width,height,0xe80a0d14);g.fill(left,top,left+panelWidth,top+panelHeight,0xff101b1e);g.fill(left,top,left+panelWidth,top+3,ACCENT);
        g.drawString(font,font.plainSubstrByWidth(state.title(),panelWidth-40),left+20,top+19,TEXT,false);
        g.drawString(font,"Please read before entering the server",left+20,top+37,MUTED,false);
        g.fill(left+20,viewTop-5,left+panelWidth-20,viewTop+viewHeight+5,0xff101722);
        g.enableScissor(left+22,viewTop,left+panelWidth-30,viewTop+viewHeight);
        for(int i=Math.max(0,scroll/11);i<lines.size()&&i*11-scroll<viewHeight;i++)g.drawString(font,lines.get(i),left+26,viewTop+i*11-scroll,TEXT,false);
        g.disableScissor();
        if(maxScroll()>0){int thumb=thumbTop();g.fill(left+panelWidth-28,viewTop,left+panelWidth-22,viewTop+viewHeight,0xff303b4b);g.fill(left+panelWidth-28,thumb,left+panelWidth-22,thumb+thumbHeight(),ACCENT);}
        String status=feedback.isEmpty()?(reachedEnd?"Confirm both statements to continue.":"Scroll to the end to enable acknowledgement."):feedback;
        g.drawString(font,font.plainSubstrByWidth(status,panelWidth-40),left+20,top+panelHeight-116,ACCENT,false);
        super.render(g,x,y,delta);
    }
    @Override public void onClose(){respond(true);}
    @Override public void renderBackground(GuiGraphics graphics,int mouseX,int mouseY,float delta){}
    @Override public boolean isPauseScreen(){return false;}
    private class PanelButton extends AbstractButton {
        private final Runnable action;
        PanelButton(int x,int y,int w,int h,Component label,Runnable action){super(x,y,w,h,label);this.action=action;}
        @Override public void onPress(){action.run();}
        @Override protected void renderWidget(GuiGraphics g,int x,int y,float delta){
            g.fill(getX(),getY(),getX()+getWidth(),getY()+getHeight(),active&&isHoveredOrFocused()?0xff354154:0xff232d3c);
            g.drawString(font,net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(getMessage(),getWidth()-12)),getX()+6,getY()+(getHeight()-8)/2,active?TEXT:0xff667388,false);
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput output){defaultButtonNarrationText(output);}
    }
}
