package uk.co.crimecraft.crimeserveressentials.licence;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import net.luckperms.api.*;
import net.luckperms.api.cacheddata.*;
import net.luckperms.api.context.ContextManager;
import net.luckperms.api.model.user.*;
import net.luckperms.api.query.QueryOptions;
import net.luckperms.api.util.Tristate;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OfflineLicencePermissionsTest {
    private LuckPerms api; private UserManager manager; private ContextManager contexts; private User user;
    private CachedPermissionData data; private OfflineLicencePermissions permissions; private AtomicLong clock;
    private QueryOptions query;
    private final UUID id = UUID.randomUUID();
    @BeforeEach void setup() {
        api = mock(LuckPerms.class); manager = mock(UserManager.class); contexts = mock(ContextManager.class);
        when(api.getUserManager()).thenReturn(manager); when(api.getContextManager()).thenReturn(contexts);
        user = mock(User.class); var cache = mock(CachedDataManager.class); data = mock(CachedPermissionData.class);
        query = mock(QueryOptions.class);
        when(user.getCachedData()).thenReturn(cache); when(contexts.getStaticQueryOptions()).thenReturn(query);
        when(cache.getPermissionData(query)).thenReturn(data); when(data.checkPermission(anyString())).thenReturn(Tristate.FALSE);
        clock = new AtomicLong(); permissions = new OfflineLicencePermissions(() -> api, clock::get);
    }
    @AfterEach void close() { permissions.close(); }
    @Test void pausesUntilAsyncOfflineLoadCompletesThenUsesStaticContexts() {
        var future = new CompletableFuture<User>(); when(manager.loadUser(id)).thenReturn(future);
        assertFalse(permissions.has(id, "test.licence")); assertEquals(1, permissions.pendingLoads());
        verify(manager, times(1)).loadUser(id); assertFalse(permissions.has(id, "test.licence"));
        when(data.checkPermission("test.licence")).thenReturn(Tristate.TRUE); future.complete(user);
        assertTrue(permissions.has(id, "test.licence")); assertEquals(0, permissions.pendingLoads());
        verify(contexts, never()).getQueryOptions(user);
    }
    @Test void revocationAppliesToRetainedOfflineUser() {
        when(manager.loadUser(id)).thenReturn(CompletableFuture.completedFuture(user));
        when(data.checkPermission("test.licence")).thenReturn(Tristate.TRUE, Tristate.FALSE);
        assertTrue(permissions.has(id, "test.licence")); assertFalse(permissions.has(id, "test.licence"));
    }
    @Test void unloadedUserMustReloadInsteadOfReusingAnOldGrant() {
        var reload = new CompletableFuture<User>();
        when(manager.loadUser(id)).thenReturn(CompletableFuture.completedFuture(user), reload);
        when(data.checkPermission("test.licence")).thenReturn(Tristate.TRUE);
        assertTrue(permissions.has(id, "test.licence"));
        // LP no longer has the user (for example another offline-user operation unloaded it).
        assertFalse(permissions.has(id, "test.licence"));
        var replacement = mock(User.class, RETURNS_DEEP_STUBS);
        when(replacement.getCachedData().getPermissionData(query).checkPermission("test.licence")).thenReturn(Tristate.FALSE);
        reload.complete(replacement); when(manager.getUser(id)).thenReturn(replacement);
        assertFalse(permissions.has(id, "test.licence")); verify(manager, times(2)).loadUser(id);
    }
    @Test void onlineUsersUseSameStaticQueryWithoutLoadingAndReplacementWins() {
        when(manager.getUser(id)).thenReturn(user); when(data.checkPermission("test.licence")).thenReturn(Tristate.TRUE);
        assertTrue(permissions.has(id, "test.licence")); verify(manager, never()).loadUser(any(UUID.class));
        var replacement = mock(User.class, RETURNS_DEEP_STUBS); when(manager.getUser(id)).thenReturn(replacement);
        when(replacement.getCachedData().getPermissionData(query).checkPermission("test.licence")).thenReturn(Tristate.FALSE);
        assertFalse(permissions.has(id, "test.licence"));
    }
    @Test void boundsConcurrentLoadsAndRetriesFailuresWithBackoff() {
        when(manager.loadUser(any(UUID.class))).thenAnswer(c -> new CompletableFuture<User>());
        for(int i=0;i<100;i++) assertFalse(permissions.has(UUID.randomUUID(), "test.licence"));
        assertEquals(32, permissions.pendingLoads()); assertEquals(32, permissions.retainedUsers());
        permissions.close(); permissions = new OfflineLicencePermissions(() -> api, clock::get);
        when(manager.loadUser(id)).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("storage unavailable")));
        assertFalse(permissions.has(id, "test.licence")); assertFalse(permissions.has(id, "test.licence")); verify(manager, times(1)).loadUser(id);
        clock.addAndGet(30_001); when(manager.loadUser(id)).thenReturn(CompletableFuture.completedFuture(user));
        when(data.checkPermission("test.licence")).thenReturn(Tristate.TRUE); assertTrue(permissions.has(id, "test.licence"));
    }
    @Test void idleEntriesAndShutdownReleaseOnlyUsersLoadedByThisService() {
        var future = new CompletableFuture<User>(); when(manager.loadUser(id)).thenReturn(future); permissions.has(id, "test.licence");
        clock.addAndGet(300_001); permissions.prune(); assertEquals(0, permissions.retainedUsers());
        future.complete(user); verify(manager).cleanupUser(user);
        permissions.close(); assertFalse(permissions.has(id, "test.licence"));
    }
}
