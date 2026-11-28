package uk.co.crimecraft.crimeserveressentials.presentation;

import com.mojang.brigadier.CommandDispatcher;
import java.util.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.permission.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CrimeHelpTest {
    private final PermissionService permissions=mock(PermissionService.class);
    private final CommandSourceStack first=mock(CommandSourceStack.class), second=mock(CommandSourceStack.class);
    private final Map<CommandSourceStack,Set<String>> grants=new HashMap<>();
    private final Set<String> modules=new HashSet<>(List.of("essentials","chat","audit","alts","disclaimer"));
    private final CommandDispatcher<CommandSourceStack> dispatcher=new CommandDispatcher<>();
    private final CrimeHelp help=new CrimeHelp(permissions,modules::contains,node->null);
    private final net.neoforged.bus.api.IEventBus gateBus=net.neoforged.bus.api.BusBuilder.builder().build();
    @BeforeEach void setup() {
        grants.put(first,new HashSet<>());grants.put(second,new HashSet<>());
        when(first.getEntity()).thenReturn(mock(ServerPlayer.class));when(second.getEntity()).thenReturn(mock(ServerPlayer.class));
        when(permissions.has(any(CommandSourceStack.class),anyString())).thenAnswer(call->grants.get(call.getArgument(0)).contains(call.getArgument(1)));
        // Isolate feature/help checks from the real gate installed by the NeoForge test launcher.
        when(permissions.has(any(ServerPlayer.class),anyString())).thenReturn(true);
        CommandGate.register(permissions,gateBus);
        for(String root:List.of("heal","speed","tags","broadcast","csaudit","reply","msg","csessentials"))dispatcher.register(Commands.literal(root).executes(c->1));
        dispatcher.register(Commands.literal("tags").then(Commands.literal("search")).then(Commands.literal("select")).then(Commands.literal("clear")));
        dispatcher.register(Commands.literal("broadcast").then(Commands.literal("screen")));
        dispatcher.register(Commands.literal("csaudit").then(Commands.literal("inspect")).then(Commands.literal("status")).then(Commands.literal("cancel")));
        dispatcher.register(Commands.literal("csessentials").then(Commands.literal("doctor")).then(Commands.literal("reload")));
        help.register(dispatcher);
    }
    @AfterEach void cleanupGate() { gateBus.post(new net.neoforged.neoforge.event.server.ServerStoppedEvent(mock(net.minecraft.server.MinecraftServer.class))); }
    private void grant(CommandSourceStack source,String...nodes) { for(String node:nodes)grants.get(source).add(Permissions.PREFIX+node); }
    private List<String> syntax(CommandSourceStack source) {return help.visible(dispatcher,source).stream().map(CrimeHelp.Entry::syntax).toList();}
    @Test void spawnMobHelpTracksTargetingStackPermissionsAndModuleSwitch() {
        dispatcher.register(Commands.literal("spawnmob"));
        grant(first,"spawnmob");
        assertEquals(List.of("/spawnmob <mob>[:data] [amount]"),syntax(first));
        grant(first,"spawnmob.others","spawnmob.stack");
        assertEquals(3,syntax(first).size());
        when(first.getEntity()).thenReturn(null);
        assertFalse(syntax(first).contains("/spawnmob <mob>[:data] [amount]"));
        modules.remove("essentials");
        assertTrue(syntax(first).isEmpty());
    }
    @Test void playersReceiveSeparateLiveListsWithOthersAndExplicitRevocation() {
        grant(first,"heal");grant(second,"heal","heal.others");
        assertEquals(List.of("/heal"),syntax(first));assertTrue(syntax(second).contains("/heal <player>"));
        grant(first,"heal.others");assertTrue(syntax(first).contains("/heal <player>"));
        grants.get(first).remove(Permissions.HEAL);assertTrue(syntax(first).isEmpty());assertFalse(syntax(second).isEmpty());
    }
    @Test void backHelpRequiresPermissionAndTheEssentialsModule() {
        dispatcher.register(Commands.literal("back"));
        assertFalse(syntax(first).contains("/back"));
        grant(first,"back"); assertTrue(syntax(first).contains("/back"));
        modules.remove("essentials"); assertFalse(syntax(first).contains("/back"));
    }
    @Test void specializedSubcommandsRequireEveryNodeAndDisabledModulesHideTheirEntries() {
        grant(first,"tags","broadcast","audit.inspect");
        assertFalse(syntax(first).contains("/tags search <query>"));assertFalse(syntax(first).contains("/broadcast screen <message>"));
        assertTrue(syntax(first).contains("/csaudit inspect"));assertFalse(syntax(first).contains("/csaudit status"));
        grant(first,"tags.search","broadcast.screen");assertTrue(syntax(first).contains("/tags search <query>"));
        modules.remove("chat");assertTrue(syntax(first).stream().noneMatch(s->s.startsWith("/tags")||s.startsWith("/broadcast")));
    }
    @Test void registeredRootRequirementsAreRespectedAndUnregisteredRootsAreHidden() {
        grant(first,"heal","fly");uk.co.crimecraft.crimeserveressentials.module.utility.CommandRoots.remove(dispatcher.getRoot(),"heal");
        dispatcher.register(Commands.literal("heal").requires(s->false));
        assertTrue(syntax(first).isEmpty());
    }
    @Test void replyRequiresBothNodesAndConsoleDoesNotSeePlayerOnlyForms() {
        grant(first,"reply");assertTrue(syntax(first).isEmpty());grant(first,"msg");assertTrue(syntax(first).contains("/reply <message>"));
        when(first.getEntity()).thenReturn(null);grant(first,"heal","heal.others");
        assertFalse(syntax(first).contains("/heal"));assertTrue(syntax(first).contains("/heal <player>"));assertFalse(syntax(first).contains("/reply <message>"));
    }
    @Test void helpHasNoExtraPermissionAndRechecksEvenAfterParsing() throws Exception {
        assertEquals(1,dispatcher.execute("crime help",first));
        grant(first,"heal");var parsed=dispatcher.parse("crime help player",first);grants.get(first).clear();
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,()->dispatcher.execute(parsed));
    }
    @Test void categoryCompletionDoesNotExposeStaffCategories() throws Exception {
        grant(first,"tags");var suggestions=dispatcher.getCompletionSuggestions(dispatcher.parse("crime help ",first)).get();
        var labels=suggestions.getList().stream().map(s->s.getText()).toList();
        assertTrue(labels.contains("chat"));assertFalse(labels.contains("staff"));assertFalse(labels.contains("audit"));
    }
    private List<String> output=new ArrayList<>();
    private List<Component> messages=new ArrayList<>();
    @SuppressWarnings("unchecked")
    private void capture(CommandSourceStack source) {
        doAnswer(call->{var message=((Supplier<Component>)call.getArgument(0)).get();messages.add(message);output.add(message.getString());return null;})
                .when(source).sendSuccess(any(),eq(false));
    }
    private List<String> entries(CommandSourceStack source,String search) {
        return help.entries(dispatcher,source,search).stream().map(CrimeHelp.Entry::syntax).toList();
    }
    @Test void standardHelpReplacesVanillaGreedyArgumentAndQuestionAlias() throws Exception {
        dispatcher.register(Commands.literal("help").then(Commands.argument("old",com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(c->{fail("Old help invoked");return 0;})));
        help.register(dispatcher);capture(first);grant(first,"heal");
        assertEquals(List.of("query"),dispatcher.getRoot().getChild("help").getChildren().stream().map(n->n.getName()).toList());
        assertEquals(1,dispatcher.execute("help",first));assertTrue(output.stream().anyMatch(s->s.contains("Page 1 of")));
        output.clear();assertEquals(1,dispatcher.execute("? csessentials",first));assertTrue(output.stream().anyMatch(s->s.startsWith("/heal —")));
        assertEquals(1,dispatcher.execute("?",first));
    }
    @Test void modTopicHasAllAllowedFormsAndAliasesWithoutLeakingAdminBranches() throws Exception {
        grant(first,"heal","reload");grant(second,"heal","heal.others","doctor");
        dispatcher.register(Commands.literal("cse").redirect(dispatcher.getRoot().getChild("csessentials")));
        assertTrue(entries(first,"csessentials").containsAll(List.of("/heal","/csessentials reload","/cse reload")));
        assertFalse(entries(first,"csessentials").contains("/heal <player>"));
        assertFalse(entries(first,"csessentials").contains("/csessentials doctor"));
        assertTrue(entries(second,"csessentials").containsAll(List.of("/heal <player>","/csessentials doctor","/cse doctor")));
        assertFalse(entries(second,"csessentials").contains("/csessentials reload"));
        assertEquals(entries(first,"csessentials"),entries(first,"crimeserveressentials"));
        assertEquals(entries(first,"csessentials"),entries(first,"cse"));
    }
    @Test void searchPageNavigationAndErrorsUseOnlyCurrentPermissions() throws Exception {
        capture(first);grant(first,"heal","heal.others","tags","broadcast","reload");
        assertEquals(1,dispatcher.execute("help csessentials 2",first));
        assertTrue(output.stream().anyMatch(s->s.contains("Page 2 of")));
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,()->dispatcher.execute("help 2",first)); // Only one mod in this fixture.
        output.clear();assertEquals(1,dispatcher.execute("help heal",first));
        assertEquals(2,output.stream().filter(s->s.startsWith("/heal")).count());
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,()->dispatcher.execute("help screen",first));
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,()->dispatcher.execute("help 0",first));
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,()->dispatcher.execute("help -1",first));
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,()->dispatcher.execute("help 9999999999999999999",first));
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,()->dispatcher.execute("help csessentials 999",first));
        var parsed=dispatcher.parse("help heal",first);grants.get(first).clear();
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,()->dispatcher.execute(parsed));
        assertEquals(1,dispatcher.execute("help csessentials",first)); // Help itself is public.
    }
    @Test void serverCommandsPruneDeniedRootsAndNestedBranchesIncludingRedirects() {
        dispatcher.register(Commands.literal("foreign").then(Commands.literal("read").executes(c->1))
                .then(Commands.literal("secret").requires(s->s==second).executes(c->1)));
        dispatcher.register(Commands.literal("denied").requires(s->false).executes(c->1));
        dispatcher.register(Commands.literal("aliasdenied").redirect(dispatcher.getRoot().getChild("denied")));
        assertTrue(entries(first,"").contains("/foreign read"));
        assertEquals(List.of("/foreign read"),entries(first,"foreign"));
        assertEquals(List.of("/foreign read","/foreign secret"),entries(second,"foreign"));
        assertTrue(entries(first,"denied").isEmpty());
        assertTrue(entries(first,"secret").isEmpty());
        grant(first,"reload");assertTrue(entries(first,"doctor").isEmpty()); // No generic shared-root fallback.
    }
    @Test void helpCompletionAndLiteralBranchChecksArePermissionFiltered() throws Exception {
        grant(first,"tags","tags.search","reload");
        uk.co.crimecraft.crimeserveressentials.module.utility.CommandRoots.remove(dispatcher.getRoot().getChild("tags"),"search");
        dispatcher.register(Commands.literal("tags").then(Commands.literal("search").requires(s->false)));
        assertFalse(entries(first,"csessentials").contains("/tags search <query>"));
        var labels=dispatcher.getCompletionSuggestions(dispatcher.parse("help ",first)).get().getList().stream().map(s->s.getText()).toList();
        assertTrue(labels.contains("csessentials"));assertFalse(labels.contains("tags"));assertFalse(labels.contains("csaudit"));assertFalse(labels.contains("heal"));
        grants.get(first).clear();
        var after=dispatcher.getCompletionSuggestions(dispatcher.parse("help t",first)).get().getList();
        assertTrue(after.isEmpty());
    }
    @Test void realModRegistrationIsCoveredByTheModTopicAndDisabledModulesAreExcluded() {
        var all=mock(PermissionService.class);when(all.has(any(CommandSourceStack.class),anyString())).thenReturn(true);
        var real=new CommandDispatcher<CommandSourceStack>();var event=mock(RegisterCommandsEvent.class);when(event.getDispatcher()).thenReturn(real);
        new uk.co.crimecraft.crimeserveressentials.module.ModuleManager(all).registerCommands(event);
        var guide=new CrimeHelp(all,id->true);
        var roots=guide.entries(real,first,"csessentials").stream().map(CrimeHelp.Entry::root).collect(java.util.stream.Collectors.toSet());
        var missing=real.getRoot().getChildren().stream().filter(n->n.canUse(first)).map(n->n.getName()).filter(n->!n.equals("?")&&!roots.contains(n)).toList();
        assertTrue(missing.isEmpty(),"Missing mod commands: "+missing);
        assertTrue(roots.containsAll(List.of("cartographytable","grindstone","loom","smithingtable","stonecutter","tell","w","r","trash","gc","ban-ip")));
        var syntax=guide.entries(real,first,"csessentials").stream().map(CrimeHelp.Entry::syntax).toList();
        assertTrue(syntax.containsAll(List.of("/snapshots confirm <token>","/snapshots cancel","/csaudit purge confirm <token>","/csaudit restore at <batch> <x y z>","/cse reload")));
        assertEquals(syntax.size(),new HashSet<>(syntax).size());
        assertTrue(new CrimeHelp(all,id->false).entries(real,first,"csessentials").stream().allMatch(e->e.module().isEmpty()));
    }
    @Test void hundredsOfWorldEditRootsProduceOneIndexRowAndScopedPages() throws Exception {
        var worldedit=new CommandHelpOwners.Topic("worldedit","WorldEdit");
        for(int i=0;i<300;i++)dispatcher.register(Commands.literal("/tool"+i).requires(s->s==first).executes(c->1));
        var grouped=new CrimeHelp(permissions,modules::contains,node->node.getName().startsWith("/tool")?worldedit:null);
        grouped.register(dispatcher);capture(first);
        assertEquals(1,dispatcher.execute("help",first));
        assertEquals(1,output.stream().filter(s->s.contains("/help worldedit")).count());
        assertTrue(output.stream().anyMatch(s->s.contains("Mods with commands • Page 1 of 1")));
        assertFalse(output.stream().anyMatch(s->s.contains("//tool")));
        var clicks=new ArrayList<String>();
        messages.forEach(message->message.visit((style,text)->{var click=style.getClickEvent();if(click!=null&&click.getAction()==net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND)clicks.add(click.getValue());return Optional.empty();},net.minecraft.network.chat.Style.EMPTY));
        assertTrue(clicks.contains("/help worldedit"));
        output.clear();assertEquals(1,dispatcher.execute("help WoRlDeDiT 2",first));
        assertTrue(output.stream().anyMatch(s->s.contains("Page 2 of 50")));
        assertEquals(6,output.stream().filter(s->s.startsWith("//tool")).count());
        assertTrue(grouped.entries(dispatcher,first,"worldedit").stream().allMatch(e->e.root().startsWith("/tool")));
        assertEquals(300,grouped.entries(dispatcher,first,"worldedit").size());
        assertEquals(1,dispatcher.execute("? worldedit 2",first));
        assertFalse(grouped.topics(dispatcher,second).containsKey(worldedit));
        var firstLabels=dispatcher.getCompletionSuggestions(dispatcher.parse("help w",first)).get().getList().stream().map(s->s.getText()).toList();
        assertEquals(List.of("worldedit"),firstLabels);
        assertTrue(dispatcher.getCompletionSuggestions(dispatcher.parse("help w",second)).get().getList().isEmpty());
    }
    @Test void categoryMembershipRechecksPermissionsAndPrunesAllDeniedBranches() throws Exception {
        var worldedit=new CommandHelpOwners.Topic("worldedit","WorldEdit");
        var enabled=new java.util.concurrent.atomic.AtomicBoolean(true);
        dispatcher.register(Commands.literal("selection").then(Commands.literal("change").requires(s->enabled.get()).executes(c->1)));
        var grouped=new CrimeHelp(permissions,modules::contains,node->node.getName().equals("selection")?worldedit:null);
        grouped.register(dispatcher);
        assertEquals(List.of("/selection change"),grouped.entries(dispatcher,first,"worldedit").stream().map(CrimeHelp.Entry::syntax).toList());
        var parsed=dispatcher.parse("help worldedit",first);enabled.set(false);
        assertFalse(grouped.topics(dispatcher,first).containsKey(worldedit));
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,()->dispatcher.execute(parsed));
        assertTrue(dispatcher.getCompletionSuggestions(dispatcher.parse("help w",first)).get().getList().isEmpty());
    }
    @Test void modIndexPaginationAndUnknownOwnershipStaySeparateFromMinecraft() throws Exception {
        for(int i=0;i<8;i++)dispatcher.register(Commands.literal("tool"+i).executes(c->1));
        dispatcher.register(Commands.literal("unknown").executes(c->1));
        var grouped=new CrimeHelp(permissions,modules::contains,node->node.getName().startsWith("tool")?new CommandHelpOwners.Topic(node.getName(),"Mod "+node.getName()):null);
        grouped.register(dispatcher);capture(first);
        assertEquals(1,dispatcher.execute("help 2",first));assertTrue(output.stream().anyMatch(s->s.contains("Mods with commands • Page 2 of 2")));
        assertTrue(grouped.topics(dispatcher,first).containsKey(CommandHelpOwners.OTHER));
        assertFalse(grouped.topics(dispatcher,first).containsKey(CommandHelpOwners.MINECRAFT));
        assertEquals(List.of("/unknown"),grouped.entries(dispatcher,first,"other").stream().map(CrimeHelp.Entry::syntax).toList());
    }
    @Test void aliasesFollowPermittedTargetOwnershipAndMixedRootsKeepTheirModBranches() {
        var worldedit=new CommandHelpOwners.Topic("worldedit","WorldEdit");
        dispatcher.register(Commands.literal("selection").then(Commands.literal("read").executes(c->1))
                .then(Commands.literal("secret").requires(s->s==second).executes(c->1)));
        dispatcher.register(Commands.literal("selectalias").redirect(dispatcher.getRoot().getChild("selection")));
        dispatcher.register(Commands.literal("shared").then(Commands.literal("vanilla").executes(c->1))
                .then(Commands.literal("modded").executes(c->1)));
        var grouped=new CrimeHelp(permissions,modules::contains,node->switch(node.getName()) {
            case "selection","modded"->worldedit;
            case "shared"->CommandHelpOwners.MINECRAFT;
            default->null;
        });
        var syntax=grouped.entries(dispatcher,first,"worldedit").stream().map(CrimeHelp.Entry::syntax).toList();
        assertTrue(syntax.containsAll(List.of("/selection read","/selectalias read","/shared modded")));
        assertFalse(syntax.stream().anyMatch(s->s.contains("secret")||s.contains("vanilla")));
        assertEquals(List.of("/shared vanilla"),grouped.entries(dispatcher,first,"minecraft").stream().map(CrimeHelp.Entry::syntax).toList());
    }
}
