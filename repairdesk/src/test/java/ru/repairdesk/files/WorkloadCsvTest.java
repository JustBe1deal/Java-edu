package ru.repairdesk.files;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.repairdesk.application.WorkloadReport;
import ru.repairdesk.domain.Status;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WorkloadCsvTest {
    @TempDir
    Path directory;

    @Test
    void failedAtomicMoveKeepsPublishedReportAndCleansUpTemporaryFile() throws IOException {
        WorkloadCsv csv = new WorkloadCsv(directory);
        csv.publish(report(1));
        csv.publish(report(2));
        Path target = directory.resolve("workload.csv");
        String published = Files.readString(target);
        assertEquals("metric,count\r\nRECEIVED,2\r\nIN_PROGRESS,1\r\nREADY,0\r\nISSUED,0\r\noverdueCount,1\r\n",
                published);

        WorkloadCsv failing = new WorkloadCsv(directory) {
            @Override
            void replace(Path temporary, Path destination) throws IOException {
                assertEquals(directory, temporary.getParent());
                assertTrue(Files.readString(temporary).contains("RECEIVED,3"));
                throw new AtomicMoveNotSupportedException(temporary.toString(), destination.toString(), "Test");
            }
        };
        assertThrows(AtomicMoveNotSupportedException.class, () -> failing.publish(report(3)));
        assertEquals(published, Files.readString(target));
        try (var files = Files.list(directory)) {
            assertEquals(1, files.count());
        }
    }

    private WorkloadReport report(long received) {
        return new WorkloadReport(Map.of(Status.RECEIVED, received, Status.IN_PROGRESS, 1L,
                Status.READY, 0L, Status.ISSUED, 0L), 1L);
    }
}
