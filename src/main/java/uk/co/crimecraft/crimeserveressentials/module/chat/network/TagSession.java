package uk.co.crimecraft.crimeserveressentials.module.chat.network;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import uk.co.crimecraft.crimeserveressentials.module.chat.ChatService;
import uk.co.crimecraft.crimeserveressentials.module.chat.StyledText;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;

/** Server-owned GUI state. Clients send intents only; they never supply permissions or labels. */
public final class TagSession {
    private final UUID token = UUID.randomUUID();
    private String query;
    private int page;
    private long lastRequest;
    private long expires;
    private static final long TIMEOUT = 300_000_000_000L;

    public TagSession(String query, long now) { this.query = query.substring(0, Math.min(query.length(), 50)); expires = now + TIMEOUT; }
    public UUID token() { return token; }
    public boolean expired(long now) { return now > expires; }

    public TagSnapshotPayload snapshot(ServerPlayer player, ChatService service, boolean open, String feedback) {
        boolean allowed = service.has(player, Permissions.TAGS);
        boolean search = service.has(player, Permissions.TAGS_SEARCH);
        if (!search) query = "";
        // Filter before counting and paging so locked tags are never sent to the client.
        var matches = allowed ? service.catalog().search(query).stream()
                .filter(tag -> service.has(player, Permissions.tag(tag.id()))).toList()
                : List.<uk.co.crimecraft.crimeserveressentials.module.chat.TagDefinition>of();
        page = Math.max(0, Math.min(page, Math.max(0, (matches.size() - 1) / TagSnapshotPayload.PAGE_SIZE)));
        var cards = matches.stream().skip((long) page * TagSnapshotPayload.PAGE_SIZE).limit(TagSnapshotPayload.PAGE_SIZE)
                .map(tag -> new TagSnapshotPayload.Card(tag.id(), StyledText.parse(tag.display(), true, true), StyledText.plain(tag.description()),
                        tag.icon(), true)).toList();
        String selected = allowed ? service.selectedTag(player) : "";
        if (service.catalog().find(selected) == null || !service.has(player, Permissions.tag(selected))) selected = "";
        return new TagSnapshotPayload(token, open, allowed, search, query, page, matches.size(), selected,
                allowed ? service.header(player).append(" Hello everyone") : Component.empty(), cards, feedback);
    }

    public TagSnapshotPayload handle(ServerPlayer player, ChatService service, TagActionPayload action, long now) {
        if (!token.equals(action.session()) || expired(now)) return null;
        if (lastRequest != 0 && now - lastRequest < 100_000_000L) return null;
        lastRequest = now;
        expires = now + TIMEOUT;
        if (!service.has(player, Permissions.TAGS)) return snapshot(player, service, false, "Tag access revoked.");
        String feedback = "";
        try {
            switch (action.action()) {
                case "select" -> { service.selectTag(player, action.value()); feedback = "Tag selected."; }
                case "clear" -> { service.clearTag(player); feedback = "Tag cleared."; }
                case "query" -> {
                    if (!service.has(player, Permissions.TAGS_SEARCH)) feedback = "Search is not unlocked for your group.";
                    else { query = StyledText.plain(action.value()).strip(); page = 0; }
                }
                case "page" -> page = action.page();
                case "refresh" -> {}
                default -> { return null; }
            }
        } catch (CommandSyntaxException denied) { feedback = "This tag is locked for your group."; }
        return snapshot(player, service, false, feedback);
    }
}
