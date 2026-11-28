package uk.co.crimecraft.crimeserveressentials.presentation;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.*;

/** Shared server-side presentation; works with ordinary Minecraft clients. */
public final class ServerMessages {
    public static final int ACCENT=0x00b88c, CYAN=0x00a4d0, TEXT=0xf4f8f7, MUTED=0x9cb6b9, GREEN=0x67e1b3, AMBER=0xe6ba65, RED=0xf18a8a;
    private ServerMessages() {}
    public static MutableComponent text(String value,int color){return Component.literal(value).withStyle(s->s.withColor(color));}
    public static MutableComponent afkBadge(){return text("[AFK]",CYAN).withStyle(s->s.withBold(true));}
    public static MutableComponent badge(String section){return text(section,ACCENT).withStyle(s->s.withBold(true)).append(text(" » ",MUTED));}
    public static MutableComponent notice(String section,String message){return badge(section).append(text(message,TEXT));}
    public static MutableComponent error(String message){return badge("CRIME").append(text(message,RED));}
    public static MutableComponent state(String feature,String player,boolean enabled){
        return badge("CRIME").append(text(feature+" ",TEXT).withStyle(s->s.withBold(true)))
            .append(text(enabled?"ENABLED":"DISABLED",enabled?GREEN:RED).withStyle(s->s.withBold(true)))
            .append(text(" for ",MUTED)).append(text(player,TEXT)).append(text(".",MUTED));
    }
    public static MutableComponent title(String section,String title){return badge(section).append(text(title,TEXT).withStyle(s->s.withBold(true)));}
    public static MutableComponent row(String label,String value,int color){return text("  "+label+"  ",MUTED).append(text(value,color));}
    public static MutableComponent button(String label,String command,String hint){
        return text("["+label+"]",CYAN).withStyle(s->s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,command))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,text(hint,TEXT))));
    }
    public static void send(CommandSourceStack source,Component component){source.sendSuccess(()->component,false);}
    public static String dimension(String id){return switch(id){case "minecraft:overworld"->"Overworld";case "minecraft:the_nether"->"Nether";case "minecraft:the_end"->"The End";default->id;};}
}
