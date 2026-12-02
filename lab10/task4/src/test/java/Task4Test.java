import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class Task4Test {
    @TempDir
    Path directory;

    @Test
    void cpuExecutorUsesNamedNonDaemonPlatformThreads() throws Exception {
        try (var cpu = Task4.cpuExecutor()) {
            var worker = cpu.submit(() -> { return Thread.currentThread(); }).get(3, TimeUnit.SECONDS);
            assertFalse(worker.isVirtual());
            assertFalse(worker.isDaemon());
            assertTrue(worker.getName().matches("coursehub-cpu-\\d+"));
        }
    }

    @Test
    void blockingIoDoesNotStarveSeparateCpuPools() throws Exception {
        var file = Files.writeString(directory.resolve("course.txt"), "Java");
        Task4.sharedPool(file); // verifies the expected timeout before releasing I/O
        Task4.splitPools(file, false);
        Task4.splitPools(file, true);
    }
}
