import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;

class Task1Test {
    @Test
    void timedGetReturnsValuesAndDistinguishesFailureFromTimeout() throws Exception {
        FutureTask<Integer> completed = new FutureTask<>(() -> 42);
        completed.run();
        assertEquals(42, Task1.getWithin(completed, 0, TimeUnit.NANOSECONDS).intValue());

        IOException cause = new IOException("failed");
        FutureTask<Integer> failed = new FutureTask<>(() -> { throw cause; });
        failed.run();
        ExecutionException wrapped = assertThrows(ExecutionException.class,
                () -> Task1.getWithin(failed, 0, TimeUnit.NANOSECONDS));
        assertSame(cause, wrapped.getCause());

        FutureTask<Integer> pending = new FutureTask<>(() -> 42);
        assertThrows(TimeoutException.class,
                () -> Task1.getWithin(pending, 0, TimeUnit.NANOSECONDS));
        assertFalse(pending.isDone());
    }

    @Test
    void cancellingRunningTaskReleasesReader(@TempDir Path dir) throws Exception {
        Path input = Files.writeString(dir.resolve("number.txt"), "42");
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch blocked = new CountDownLatch(1);
        CountDownLatch closed = new CountDownLatch(1);
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<Integer> job = pool.submit(() -> Task1.interruptibleWait(input, entered, blocked, closed));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            assertTrue(job.cancel(true));
            assertTrue(closed.await(2, TimeUnit.SECONDS));
            assertTrue(job.isCancelled());
        } finally {
            blocked.countDown();
            Task1.shutdownAndAwait(pool);
        }
        assertTrue(pool.isTerminated());
        Files.delete(input);
    }
}
