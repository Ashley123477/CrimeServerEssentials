package uk.co.crimecraft.crimeserveressentials.permission;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import java.util.IdentityHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.ClientCommandSourceStack;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ClientCommandTreeTest {
    private IEventBus bus;
    private PermissionService permissions;
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @BeforeEach void setup() {
        permissions=mock(PermissionService.class); bus=BusBuilder.builder().build();
        CommandGate.register(permissions,bus);
    }
    @AfterEach void cleanup() { stopGate(); }
    private void stopGate() { bus.post(new ServerStoppedEvent(mock(MinecraftServer.class))); }

    static CommandSourceStack clientSource() {
        return new ClientCommandSourceStack(CommandSource.NULL,Vec3.ZERO,Vec2.ZERO,0,"Client",Component.literal("Client"),null);
    }
    static RootCommandNode<CommandSourceStack> merge(CommandDispatcher<CommandSourceStack> dispatcher,CommandSourceStack source) {
        var result=new RootCommandNode<CommandSourceStack>();
        var mapping=new IdentityHashMap<CommandNode<CommandSourceStack>,CommandNode<CommandSourceStack>>();
        net.neoforged.neoforge.server.command.CommandHelper.mergeCommandNode(dispatcher.getRoot(),result,mapping,source,c->0,provider->provider);
        return result;
    }

    @ParameterizedTest @ValueSource(booleans={false,true})
    void loginCopiesAnEmptyClientTreeWithoutRequestingAServer(boolean activeGate) {
        if(!activeGate) stopGate();
        var source=clientSource();
        assertThrows(UnsupportedOperationException.class,source::getServer);
        assertTrue(assertDoesNotThrow(()->merge(new CommandDispatcher<>(),source)).getChildren().isEmpty());
        verifyNoInteractions(permissions);
    }

    @Test void clientMergeRetainsNativeRequirementsAndRedirectsWithoutElevatingPermission() {
        var source=clientSource(); var dispatcher=new CommandDispatcher<CommandSourceStack>();
        var visible=dispatcher.register(Commands.literal("local").requires(s->s.hasPermission(0)).executes(c->1));
        dispatcher.register(Commands.literal("alias").redirect(visible));
        dispatcher.register(Commands.literal("denied").requires(s->false).executes(c->1));
        dispatcher.register(Commands.literal("admin").requires(s->s.hasPermission(2)).executes(c->1));
        var result=assertDoesNotThrow(()->merge(dispatcher,source));
        assertNotNull(result.getChild("local")); assertSame(result.getChild("local"),result.getChild("alias").getRedirect());
        assertNull(result.getChild("denied")); assertNull(result.getChild("admin"));
        assertFalse(source.hasPermission(2)); verifyNoInteractions(permissions);
    }

    @Test void directClientVisibilityChecksAndNestedScopesNeverInspectServerState() {
        var source=clientSource(); var ran=new AtomicInteger();
        var allowed=Commands.literal("local").executes(c->1).build();
        var denied=Commands.literal("denied").requires(s->false).build();
        assertEquals(7,CommandGate.queryTreeEvaluation(source,()->{
            CommandGate.withTreeEvaluation(source,ran::incrementAndGet);
            assertTrue(CommandGate.allowsNode(allowed,source));
            assertTrue(CommandGate.canUse(allowed,source)); assertFalse(CommandGate.canUse(denied,source));
            return 7;
        }));
        assertEquals(1,ran.get()); verifyNoInteractions(permissions);
    }

    @Test void clientPredicateFailuresPropagateAndDoNotLeaveServerEvaluationStateBehind() {
        var source=clientSource(); var dispatcher=new CommandDispatcher<CommandSourceStack>();
        dispatcher.register(Commands.literal("broken").requires(s->{throw new IllegalStateException("broken client requirement");}));
        assertEquals("broken client requirement",assertThrows(IllegalStateException.class,()->merge(dispatcher,source)).getMessage());
        assertTrue(merge(new CommandDispatcher<>(),source).getChildren().isEmpty()); verifyNoInteractions(permissions);
    }
}
