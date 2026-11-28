package uk.co.crimecraft.crimeserveressentials.network;

import java.lang.reflect.Method;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConfigurationHandoverTimeoutTest {
    private static final long CLOSED_AT = 1000L;

    private <T extends ServerCommonPacketListenerImpl> T closed(Class<T> type) throws Exception {
        T listener = mock(type, CALLS_REAL_METHODS);
        doNothing().when(listener).disconnect(any(Component.class));
        var closed = ServerCommonPacketListenerImpl.class.getDeclaredField("closed");
        closed.setAccessible(true);
        closed.setBoolean(listener, true);
        var time = ServerCommonPacketListenerImpl.class.getDeclaredField("closedListenerTime");
        time.setAccessible(true);
        time.setLong(listener, CLOSED_AT);
        return listener;
    }

    private boolean check(ServerCommonPacketListenerImpl listener, long elapsed) throws Exception {
        Method check = ServerCommonPacketListenerImpl.class.getDeclaredMethod("checkIfClosed", long.class);
        check.setAccessible(true);
        return (boolean) check.invoke(listener, CLOSED_AT + elapsed);
    }

    @Test void configurationHandoverWaitsSixtySecondsThenStillTimesOut() throws Exception {
        var listener = closed(ServerConfigurationPacketListenerImpl.class);
        for (long elapsed : new long[] {14999L, 15000L, 24000L, 59999L}) {
            assertFalse(check(listener, elapsed));
            verify(listener, never()).disconnect(any(Component.class));
        }
        assertFalse(check(listener, 60000L));
        verify(listener).disconnect(any(Component.class));
    }

    @Test void gameplayListenerRetainsItsNativeFifteenSecondDeadline() throws Exception {
        var listener = closed(ServerGamePacketListenerImpl.class);
        assertFalse(check(listener, 14999L));
        verify(listener, never()).disconnect(any(Component.class));
        assertFalse(check(listener, 15000L));
        verify(listener).disconnect(any(Component.class));
    }

    @Test void activeConfigurationListenersRemainOpen() throws Exception {
        var listener = closed(ServerConfigurationPacketListenerImpl.class);
        var closed = ServerCommonPacketListenerImpl.class.getDeclaredField("closed");
        closed.setAccessible(true);
        closed.setBoolean(listener, false);
        assertTrue(check(listener, 120000L));
        verify(listener, never()).disconnect(any(Component.class));
    }
}
