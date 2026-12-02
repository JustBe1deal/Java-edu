import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.TimeoutException;

class Task6Test {
    @Test void returnsOrderedValuesWithinBudget() throws Exception {
        assertEquals(List.of(1, 2), Task6.run(List.of(() -> 1, () -> 2), Duration.ofSeconds(2)));
    }

    @Test void deadlineCancelsUnfinishedWorkWithoutResettingTheBudget() {
        var done = CompletableFuture.completedFuture(1);
        var pending = new CompletableFuture<Integer>();
        var alsoPending = new CompletableFuture<Integer>();
        List<Future<Integer>> jobs = List.of(done, pending, alsoPending);
        assertThrows(TimeoutException.class,
            () -> Task6.awaitAll(jobs, Task6.AbsoluteDeadline.after(Duration.ofMillis(40))));
        assertFalse(done.isCancelled());
        assertTrue(pending.isCancelled());
        assertTrue(alsoPending.isCancelled());
    }
    @Test void aFailureReturnsOnlyAfterOtherTaskCleansUp() {
        var entered = new java.util.concurrent.CountDownLatch(1);
        var cleaned = new java.util.concurrent.atomic.AtomicBoolean();
        List<java.util.concurrent.Callable<Integer>> actions = List.of(
            () -> { entered.await(); throw new java.io.IOException("first"); },
            () -> {
                entered.countDown();
                try { new java.util.concurrent.CountDownLatch(1).await(); return 0; }
                finally { cleaned.set(true); }
            }
        );
        assertThrows(java.util.concurrent.ExecutionException.class,
            () -> Task6.run(actions, Duration.ofSeconds(2)));
        assertTrue(cleaned.get());
    }
}
