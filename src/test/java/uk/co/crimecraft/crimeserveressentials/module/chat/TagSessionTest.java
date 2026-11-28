package uk.co.crimecraft.crimeserveressentials.module.chat;

import com.mojang.authlib.GameProfile;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.module.chat.network.TagActionPayload;
import uk.co.crimecraft.crimeserveressentials.module.chat.network.TagSession;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TagSessionTest {
    private ServerPlayer player;
    private ChatService service;
    private ChatPlayerData data;
    private final Set<String> grants = new HashSet<>();
    private TagSession session;
    private long now;

    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @BeforeEach void setup() {
        player = mock(ServerPlayer.class);
        var uuid = UUID.randomUUID();
        when(player.getUUID()).thenReturn(uuid);
        when(player.getGameProfile()).thenReturn(new GameProfile(uuid, "Tester"));
        var permissions = mock(PermissionService.class);
        when(permissions.has(eq(player), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)));
        when(permissions.prefix(player)).thenReturn("");
        grants.add(Permissions.TAGS);
        var tags = java.util.stream.IntStream.range(0, 20).mapToObj(i -> new TagDefinition("tag" + i, "[Tag " + i + "]", "Description", "minecraft:paper", i)).toList();
        var catalog = mock(TagCatalog.class);
        when(catalog.search(anyString())).thenAnswer(call -> tags.stream().filter(tag -> tag.id().contains((String) call.getArgument(0))).toList());
        when(catalog.find(anyString())).thenAnswer(call -> tags.stream().filter(tag -> tag.id().equals(call.getArgument(0))).findFirst().orElse(null));
        data = new ChatPlayerData();
        service = new ChatService(permissions, catalog, () -> true, ignored -> data);
        now = 1_000_000_000L;
        session = new TagSession("", now);
    }

    private uk.co.crimecraft.crimeserveressentials.module.chat.network.TagSnapshotPayload action(String action, String value, int page) {
        now += 200_000_000;
        return session.handle(player, service, new TagActionPayload(session.token(), action, value, page), now);
    }

    @Test void serverRechecksSelectionAndReturnsOnlyAuthoritativePermissions() {
        var locked = action("select", "tag0", 0);
        assertEquals("", data.tag(player.getUUID()));
        assertTrue(locked.cards().isEmpty());
        assertEquals(0, locked.total());
        grants.add(Permissions.tag("tag0"));
        var selected = action("select", "tag0", 0);
        assertEquals("tag0", selected.selected());
        assertEquals(1, selected.total());
        assertEquals("tag0", selected.cards().getFirst().id());
        assertTrue(selected.cards().getFirst().unlocked());
        grants.remove(Permissions.tag("tag0"));
        var revoked = action("refresh", "", 0);
        assertTrue(revoked.cards().isEmpty());
        assertEquals(0, revoked.total());
        assertEquals("", revoked.selected());
        assertTrue(action("select", "tag0", 0).cards().isEmpty());
        assertEquals("[Tester] Hello everyone", action("refresh", "", 0).preview().getString());
    }

    @Test void searchRequiresPermissionAndPageNumbersAreClamped() {
        java.util.stream.IntStream.range(0, 20).forEach(i -> grants.add(Permissions.tag("tag" + i)));
        assertEquals(20, action("query", "tag1", 0).total());
        grants.add(Permissions.TAGS_SEARCH);
        assertEquals(11, action("query", "tag1", 0).total());
        assertEquals(1, action("page", "", Integer.MAX_VALUE).page());
        assertEquals(0, action("page", "", -100).page());
        grants.remove(Permissions.TAGS_SEARCH);
        assertEquals("", action("refresh", "", 0).query());
    }

    @Test void invalidSessionTokenExpiredSessionAndRapidRequestsCannotAct() {
        grants.add(Permissions.tag("tag0"));
        assertNull(session.handle(player, service, new TagActionPayload(UUID.randomUUID(), "select", "tag0", 0), now));
        action("refresh", "", 0);
        assertNull(session.handle(player, service, new TagActionPayload(session.token(), "select", "tag0", 0), now + 1));
        assertEquals("", data.tag(player.getUUID()));
        assertNull(session.handle(player, service, new TagActionPayload(session.token(), "select", "tag0", 0), now + 301_000_000_000L));
    }

    @Test void revokingBasePermissionClosesAccessAndClearRemovesSelection() {
        grants.add(Permissions.tag("tag0"));
        action("select", "tag0", 0);
        assertEquals("", action("clear", "", 0).selected());
        grants.remove(Permissions.TAGS);
        assertFalse(action("refresh", "", 0).allowed());
    }

    @Test void pagesContainOnlyNineCardsAndUnknownActionsDoNothing() {
        java.util.stream.IntStream.range(0, 20).forEach(i -> grants.add(Permissions.tag("tag" + i)));
        assertEquals(9, session.snapshot(player, service, true, "").cards().size());
        assertEquals("tag9", action("page", "", 1).cards().getFirst().id());
        assertNull(action("op", "Tester", 0));
        assertEquals("", data.tag(player.getUUID()));
    }

    @Test void hiddenTagsDoNotMatchSearchOrConsumePageSlots() {
        grants.add(Permissions.TAGS_SEARCH);
        java.util.stream.IntStream.range(10, 20).forEach(i -> grants.add(Permissions.tag("tag" + i)));
        var first = session.snapshot(player, service, true, "");
        assertEquals(10, first.total());
        assertEquals(java.util.stream.IntStream.range(10, 19).mapToObj(i -> "tag" + i).toList(),
                first.cards().stream().map(card -> card.id()).toList());
        assertEquals("tag19", action("page", "", 1).cards().getFirst().id());
        assertEquals(0, action("query", "tag0", 0).total());
        assertTrue(action("refresh", "", 0).cards().isEmpty());
        assertEquals(10, action("query", "tag1", 0).total());
        action("page", "", 1);
        grants.remove(Permissions.tag("tag19"));
        var revoked = action("refresh", "", 0);
        assertEquals(9, revoked.total());
        assertEquals(0, revoked.page());
        assertEquals(9, revoked.cards().size());
    }

    @Test void refreshRevealsNewlyGrantedTagsWithoutReopening() {
        assertTrue(session.snapshot(player, service, true, "").cards().isEmpty());
        grants.add(Permissions.tag("tag5"));
        var refreshed = action("refresh", "", 0);
        assertEquals(1, refreshed.total());
        assertEquals("tag5", refreshed.cards().getFirst().id());
    }
}
