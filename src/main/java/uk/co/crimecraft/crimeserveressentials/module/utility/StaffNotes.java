package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.*;

/** Original note fields never change; corrections and withdrawal append attributed revisions. */
public final class StaffNotes {
    public static final int MAX_REVISIONS = 100;
    private StaffNotes() {}
    private static void validate(String text) {
        if (text.isBlank() || text.length() > 256) throw new IllegalArgumentException("Text must be 1-256 characters.");
    }
    private static ListTag stored(AdminData data, UUID target) {
        var owner = data.player(target); var notes = owner.getList("staffNotes", Tag.TAG_COMPOUND); boolean changed = false;
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.getCompound(i);
            if (!note.hasUUID("noteId")) { note.putUUID("noteId", UUID.randomUUID()); changed = true; }
        }
        if (changed) { owner.put("staffNotes", notes); data.setDirty(); }
        return notes;
    }
    private static void attribute(CompoundTag entry, CommandSourceStack source) {
        entry.putString("staff", source.getTextName());
        entry.putString("staffId", source.getEntity() == null ? "" : source.getEntity().getUUID().toString());
        entry.putLong("time", System.currentTimeMillis());
    }
    public static UUID add(CommandSourceStack source, UUID target, String text) {
        validate(text); var data = AdminData.get(source.getServer()); var notes = stored(data, target);
        var note = new CompoundTag(); UUID id = UUID.randomUUID(); note.putUUID("noteId", id);
        note.putString("action", "note"); note.putString("reason", text); attribute(note, source); notes.add(note);
        while (notes.size() > 1000) notes.remove(0);
        data.player(target).put("staffNotes", notes); data.setDirty(); return id;
    }
    public static void revise(CommandSourceStack source, UUID target, UUID id, String replacement, String reason, boolean withdraw) {
        validate(reason); if (!withdraw) validate(replacement);
        var data = AdminData.get(source.getServer()); var notes = stored(data, target);
        for (int i = 0; i < notes.size(); i++) {
            var note = notes.getCompound(i); if (!note.getUUID("noteId").equals(id)) continue;
            if (status(note).equals("withdrawn")) throw new IllegalArgumentException("This note is already withdrawn.");
            var revisions = note.getList("revisions", Tag.TAG_COMPOUND);
            if (!withdraw && revisions.size() >= MAX_REVISIONS) throw new IllegalArgumentException("Revision limit reached; add a new note referencing this ID.");
            var revision = new CompoundTag(); revision.putString("action", withdraw ? "withdrawal" : "correction");
            revision.putString("reason", reason); if (!withdraw) revision.putString("text", replacement);
            attribute(revision, source); revisions.add(revision); note.put("revisions", revisions);
            data.setDirty(); return;
        }
        throw new IllegalArgumentException("No retained note with that ID belongs to this player.");
    }
    public static String status(CompoundTag note) {
        var revisions = note.getList("revisions", Tag.TAG_COMPOUND);
        return revisions.isEmpty() ? "original" : revisions.getCompound(revisions.size()-1).getString("action").equals("withdrawal") ? "withdrawn" : "corrected";
    }
    public static String currentText(CompoundTag note) {
        var revisions = note.getList("revisions", Tag.TAG_COMPOUND);
        for (int i = revisions.size()-1; i >= 0; i--) if (revisions.getCompound(i).getString("action").equals("correction")) return revisions.getCompound(i).getString("text");
        return note.getString("reason");
    }
    public static CompoundTag find(AdminData data, UUID target, UUID id) {
        var notes = stored(data, target);
        for (int i = 0; i < notes.size(); i++) if (notes.getCompound(i).getUUID("noteId").equals(id)) return notes.getCompound(i).copy();
        throw new IllegalArgumentException("No retained note with that ID belongs to this player.");
    }
    public static ListTag entries(AdminData data, UUID target) { return stored(data, target).copy(); }
}
