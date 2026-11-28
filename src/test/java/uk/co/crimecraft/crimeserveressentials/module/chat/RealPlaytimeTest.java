package uk.co.crimecraft.crimeserveressentials.module.chat;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class RealPlaytimeTest {
    @Test void laggedTicksStillCountRealElapsedTime(){
        var clock=new RealPlaytime.Clock(0,1_000_000_000L);
        assertEquals(10_000,clock.advance(11_000_000_000L));assertEquals(200,clock.units());
        assertEquals(86_400_000,clock.advance(86_401_000_000_000L));assertEquals(1_728_000,clock.units());
    }
    @Test void reconnectDoesNotCountOfflineTimeAndPreservesSavedProgress(){
        var first=new RealPlaytime.Clock(60000,1000);long saved=first.advance(1_000_001_000L);
        var resumed=new RealPlaytime.Clock(saved,9_000_000_000_000L);
        assertEquals(61000,resumed.advance(9_000_000_000_000L));assertEquals(62000,resumed.advance(9_001_000_000_000L));
    }
    @Test void fractionalMillisecondsAreRetainedAndOverflowClamps(){
        var clock=new RealPlaytime.Clock(0,0);for(int i=1;i<=10;i++)clock.advance(i*100_000L);assertEquals(1,clock.millis);
        var full=new RealPlaytime.Clock(Long.MAX_VALUE-1,0);assertEquals(Long.MAX_VALUE,full.advance(5_000_000L));assertEquals(Integer.MAX_VALUE,full.units());
    }
}
