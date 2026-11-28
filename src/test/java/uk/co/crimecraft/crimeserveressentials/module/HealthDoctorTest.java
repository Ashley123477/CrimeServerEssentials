package uk.co.crimecraft.crimeserveressentials.module;

import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class HealthDoctorTest {
    @TempDir Path directory;
    @Test void storageAccountingIncludesWalAndSharedMemoryAndAllowsMissingFiles() throws Exception {
        Path database = directory.resolve("audit.sqlite");
        assertEquals(0, HealthDoctor.databaseSize(database));
        Files.write(database, new byte[20]);
        Files.write(directory.resolve("audit.sqlite-wal"), new byte[7]);
        Files.write(directory.resolve("audit.sqlite-shm"), new byte[3]);
        assertEquals(30, HealthDoctor.databaseSize(database));
        Files.delete(directory.resolve("audit.sqlite-wal"));
        assertEquals(23, HealthDoctor.databaseSize(database));
    }
    @Test void alertsReportFirstFailureThrottleRepeatsAndReportRecoveryOnce() {
        assertFalse(HealthDoctor.shouldAlert(false, false, 0, 0));
        assertTrue(HealthDoctor.shouldAlert(true, false, 1, 100));
        assertFalse(HealthDoctor.shouldAlert(true, true, 99, 100));
        assertTrue(HealthDoctor.shouldAlert(true, true, 100, 100));
        assertTrue(HealthDoctor.shouldAlert(false, true, 2, 100));
        assertFalse(HealthDoctor.shouldAlert(false, false, 3, 100));
    }
}
