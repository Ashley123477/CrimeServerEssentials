package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.*;
import net.minecraft.nbt.*;
import uk.co.crimecraft.crimeserveressentials.permission.*;
import static uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.*;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.*;

public final class StaffNoteCommands {
    private final PermissionService permissions;
    private final BooleanSupplier enabled;
    public StaffNoteCommands(PermissionService permissions, BooleanSupplier enabled) { this.permissions=permissions; this.enabled=enabled; }
    private boolean has(CommandSourceStack source, String action) {
        return enabled.getAsBoolean() && permissions.has(source,Permissions.PREFIX+"dossier.notes") &&
                (action.isEmpty() || permissions.has(source,Permissions.PREFIX+"dossier.notes."+action));
    }
    private void require(CommandSourceStack source,String action) throws CommandSyntaxException {
        if (!has(source,action)) throw CommandSupport.error("Missing staff-note permission.");
    }
    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var root=Commands.literal("staffnote").requires(s->has(s,""));
        root.then(addTarget()); // Retain /staffnote <player> <text>.
        root.then(Commands.literal("add").requires(s->has(s,"add")).then(addTarget()));
        root.then(Commands.literal("list").then(Commands.argument("target",StringArgumentType.word())
                .executes(c->list(c.getSource(),StringArgumentType.getString(c,"target"),1))
                .then(Commands.argument("page",IntegerArgumentType.integer(1,125)).executes(c->list(c.getSource(),StringArgumentType.getString(c,"target"),IntegerArgumentType.getInteger(c,"page"))))));
        root.then(Commands.literal("history").then(Commands.argument("target",StringArgumentType.word())
                .then(Commands.argument("id",StringArgumentType.word()).executes(c->history(c.getSource(),StringArgumentType.getString(c,"target"),StringArgumentType.getString(c,"id"),1))
                        .then(Commands.argument("page",IntegerArgumentType.integer(1,13)).executes(c->history(c.getSource(),StringArgumentType.getString(c,"target"),StringArgumentType.getString(c,"id"),IntegerArgumentType.getInteger(c,"page")))))));
        root.then(Commands.literal("correct").requires(s->has(s,"correct")).then(Commands.argument("target",StringArgumentType.word())
                .then(Commands.argument("id",StringArgumentType.word()).then(Commands.argument("reason",StringArgumentType.string())
                        .then(Commands.argument("text",StringArgumentType.greedyString()).executes(c->revise(c.getSource(),StringArgumentType.getString(c,"target"),StringArgumentType.getString(c,"id"),StringArgumentType.getString(c,"text"),StringArgumentType.getString(c,"reason"),false)))))));
        root.then(Commands.literal("withdraw").requires(s->has(s,"withdraw")).then(Commands.argument("target",StringArgumentType.word())
                .then(Commands.argument("id",StringArgumentType.word()).then(Commands.argument("reason",StringArgumentType.greedyString())
                        .executes(c->revise(c.getSource(),StringArgumentType.getString(c,"target"),StringArgumentType.getString(c,"id"),"",StringArgumentType.getString(c,"reason"),true))))));
        dispatcher.register(root);
    }
    private com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack,String> addTarget() {
        return Commands.argument("target",StringArgumentType.word()).requires(s->has(s,"add"))
                .then(Commands.argument("note",StringArgumentType.greedyString()).executes(c->{
                    var source=c.getSource();require(source,"add");var subject=profile(source.getServer(),StringArgumentType.getString(c,"target"));
                    try { var id=StaffNotes.add(source,subject.getId(),StringArgumentType.getString(c,"note"));return reply(source,"Staff note #"+id+" added for "+subject.getName()+"."); }
                    catch(IllegalArgumentException invalid){throw CommandSupport.error(invalid.getMessage());}
                }));
    }
    private static UUID id(String value) throws CommandSyntaxException {
        try { return UUID.fromString(value); } catch(IllegalArgumentException invalid) { throw CommandSupport.error("Use the complete note UUID from /staffnote list."); }
    }
    private int revise(CommandSourceStack source,String target,String value,String replacement,String reason,boolean withdraw) throws CommandSyntaxException {
        require(source,withdraw?"withdraw":"correct");var subject=profile(source.getServer(),target);
        try { StaffNotes.revise(source,subject.getId(),id(value),replacement,reason,withdraw); }
        catch(IllegalArgumentException invalid){throw CommandSupport.error(invalid.getMessage());}
        return reply(source,"Staff note #"+value+(withdraw?" withdrawn":" corrected")+". Original and revision history retained.");
    }
    private int list(CommandSourceStack source,String target,int page) throws CommandSyntaxException {
        require(source,"");var subject=profile(source.getServer(),target);var notes=StaffNotes.entries(AdminData.get(source.getServer()),subject.getId());
        int pages=Math.max(1,(notes.size()+7)/8);if(page>pages)throw CommandSupport.error("Page must be between 1 and "+pages+".");
        send(source,title("CRIME",subject.getName()+" staff notes • "+page+" / "+pages));
        for(int i=(page-1)*8;i<Math.min(page*8,notes.size());i++){
            var note=notes.getCompound(notes.size()-1-i);String key=note.getUUID("noteId").toString();
            send(source,text("#"+key+" ["+StaffNotes.status(note)+"] ",CYAN).append(button("History","/staffnote history "+subject.getId()+" "+key,"Original note and attributed corrections/withdrawal")));
            send(source,text(StaffNotes.currentText(note),TEXT));
        }
        navigation(source,"/staffnote list "+subject.getId(),page,pages);return 1;
    }
    private int history(CommandSourceStack source,String target,String value,int page) throws CommandSyntaxException {
        require(source,"");var subject=profile(source.getServer(),target);CompoundTag note;
        try { note=StaffNotes.find(AdminData.get(source.getServer()),subject.getId(),id(value)); }
        catch(IllegalArgumentException invalid){throw CommandSupport.error(invalid.getMessage());}
        var revisions=note.getList("revisions",Tag.TAG_COMPOUND);int pages=Math.max(1,(revisions.size()+7)/8);
        if(page>pages)throw CommandSupport.error("Page must be between 1 and "+pages+".");
        send(source,title("CRIME","Note #"+value+" ["+StaffNotes.status(note)+"]"));
        detail(source,"Original",note);send(source,text(note.getString("reason"),TEXT));
        for(int i=(page-1)*8;i<Math.min(page*8,revisions.size());i++){
            var revision=revisions.getCompound(i);detail(source,"Revision "+(i+1)+" • "+revision.getString("action"),revision);
            send(source,text("Reason: "+revision.getString("reason"),AMBER));
            if(revision.contains("text"))send(source,text("Replacement: "+revision.getString("text"),TEXT));
        }
        navigation(source,"/staffnote history "+subject.getId()+" "+value,page,pages);return 1;
    }
    private static void detail(CommandSourceStack source,String label,CompoundTag entry) {
        send(source,text(label+" • "+entry.getString("staff")+" • "+java.time.Instant.ofEpochMilli(entry.getLong("time"))+" • staff UUID: "+entry.getString("staffId"),MUTED));
    }
    private static void navigation(CommandSourceStack source,String command,int page,int pages) {
        if(page>1)send(source,button("Previous",command+" "+(page-1),"Previous page"));
        if(page<pages)send(source,button("Next",command+" "+(page+1),"Next page"));
    }
}
