package uk.co.crimecraft.crimeserveressentials.module.chat;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChatServiceTest {
    private ServerPlayer player;
    private CommandSourceStack actor;
    private PermissionService permissions;
    private ChatService service;
    private ChatPlayerData data;
    private final Set<String> grants = new HashSet<>();

    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @BeforeEach void setup() {
        player = mock(ServerPlayer.class);
        var uuid = UUID.randomUUID();
        when(player.getUUID()).thenReturn(uuid);
        when(player.getGameProfile()).thenReturn(new GameProfile(uuid, "RealName"));
        actor = mock(CommandSourceStack.class);
        when(actor.getEntity()).thenReturn(player);
        permissions = mock(PermissionService.class);
        when(permissions.has(eq(player), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)));
        when(permissions.has(eq(actor), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)));
        when(permissions.prefix(player)).thenReturn("&c[Admin]");
        var catalog = mock(TagCatalog.class);
        when(catalog.find("vip")).thenReturn(new TagDefinition("vip", "&6[VIP]", "", "minecraft:paper", 1));
        data = new ChatPlayerData();
        service = new ChatService(permissions, catalog, () -> true, ignored -> data);
    }

    @Test void headerShowsPrefixTagAndNicknameInRequestedOrderWithRealNameHover() throws CommandSyntaxException {
        grants.addAll(Set.of(Permissions.TAGS, Permissions.tag("vip"), Permissions.NICK, Permissions.NICK_COLOR));
        service.selectTag(player, "vip");
        service.nickname(actor, player, "&bAlias");
        assertEquals("[Admin] [VIP] [Alias]", service.header(player).getString());
        service.name(player).visit((style, text) -> {
            if (!text.isEmpty()) assertEquals("Original name: RealName", style.getHoverEvent().getValue(HoverEvent.Action.SHOW_TEXT).getString());
            return java.util.Optional.empty();
        }, Style.EMPTY);
    }

    @Test void colorIsNotGrantedByDefaultAndDoesNotAffectTrustedPrefix() {
        var message = service.message(player, "&cHi");
        assertEquals("Hi", message.getString());
        message.visit((style, text) -> { assertNull(style.getColor()); return java.util.Optional.empty(); }, Style.EMPTY);
        assertEquals("[Admin] [RealName]", service.header(player).getString());
    }

    @Test void tabUsesPrefixAuthorizedTagAndAccountNameAndDropsRevokedTag()throws CommandSyntaxException {
        grants.addAll(Set.of(Permissions.TAGS,Permissions.tag("vip"),Permissions.NICK));
        service.selectTag(player,"vip");service.nickname(actor,player,"Alias");
        assertEquals("[Admin] [VIP] RealName",service.tabName(player).getString());
        grants.remove(Permissions.tag("vip"));assertEquals("[Admin] RealName",service.tabName(player).getString());
    }

    @Test void afkReplacesTabTagAndRestoresSelectionWithoutChangingChat() throws CommandSyntaxException {
        grants.addAll(Set.of(Permissions.TAGS,Permissions.tag("vip")));
        service.selectTag(player,"vip");
        assertEquals("[Admin] [AFK] RealName",service.tabName(player,true).getString());
        assertEquals("vip",service.selectedTag(player));
        assertEquals("[Admin] [VIP] [RealName]",service.header(player).getString());
        assertEquals("[Admin] [VIP] RealName",service.tabName(player,false).getString());
        grants.remove(Permissions.tag("vip"));
        assertEquals("[Admin] RealName",service.tabName(player,false).getString());
    }
    @Test void afkShowsWithoutTagPermissionsOrChatModuleAndHasThemeColor() {
        when(permissions.prefix(player)).thenReturn("");
        var name=service.tabName(player,true);
        assertEquals("[AFK] RealName",name.getString());
        assertEquals(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.CYAN,
                name.getSiblings().getFirst().getStyle().getColor().getValue());
        assertTrue(name.getSiblings().getFirst().getStyle().isBold());
        var disabled=new ChatService(permissions,mock(TagCatalog.class),()->false,ignored->data);
        assertEquals("[AFK] RealName",disabled.tabName(player,true).getString());
    }
    @Test void tagPermissionsAreRecheckedForSelectionAndEveryMessage() throws CommandSyntaxException {
        grants.add(Permissions.TAGS);
        assertThrows(CommandSyntaxException.class, () -> service.selectTag(player, "vip"));
        grants.add(Permissions.tag("vip"));
        service.selectTag(player, "vip");
        grants.remove(Permissions.tag("vip"));
        assertEquals("[Admin] [RealName]", service.header(player).getString());
        assertEquals("vip", service.selectedTag(player));
    }

    @Test void nicknamesRejectUnauthorizedStylingAndInvalidVisibleNames() {
        grants.add(Permissions.NICK);
        assertThrows(CommandSyntaxException.class, () -> service.nickname(actor, player, "&cAlias"));
        assertThrows(CommandSyntaxException.class, () -> service.nickname(actor, player, "&lAlias"));
        assertThrows(CommandSyntaxException.class, () -> service.nickname(actor, player, "Alias Name"));
        assertThrows(CommandSyntaxException.class, () -> service.nickname(actor, player, "&r"));
        assertEquals("", data.nickname(player.getUUID()));
    }

    @Test void nickStylePermissionsAreRecheckedAndResetUsesRealName() throws CommandSyntaxException {
        grants.addAll(Set.of(Permissions.NICK, Permissions.NICK_COLOR));
        service.nickname(actor, player, "&cAlias");
        grants.remove(Permissions.NICK_COLOR);
        service.name(player).visit((style, text) -> { assertNull(style.getColor()); return java.util.Optional.empty(); }, Style.EMPTY);
        grants.remove(Permissions.NICK);
        assertEquals("RealName", service.name(player).getString());
        grants.add(Permissions.NICK);
        service.nickname(actor, player, "off");
        assertEquals("RealName", service.name(player).getString());
    }

    @Test void nicknameOthersRequiresSeparatePermission() throws CommandSyntaxException {
        grants.add(Permissions.NICK);
        when(actor.getEntity()).thenReturn(null);
        assertThrows(CommandSyntaxException.class, () -> service.nickname(actor, player, "Alias"));
        grants.add(Permissions.others(Permissions.NICK));
        service.nickname(actor, player, "Alias");
        assertEquals("Alias", data.nickname(player.getUUID()));
    }

    @Test void missingPrefixAndNoSelectedTagLeaveNoEmptyBracketsOrLeadingSpaces() {
        when(permissions.prefix(player)).thenReturn("");
        assertEquals("[RealName]", service.header(player).getString());
    }
}
