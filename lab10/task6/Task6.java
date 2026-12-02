import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

public class Task6 {
    record AbsoluteDeadline(long expiresAt) {
        static AbsoluteDeadline after(Duration budget) {
            if (budget.isNegative()) throw new IllegalArgumentException("Negative budget");
            return new AbsoluteDeadline(System.nanoTime() + budget.toNanos());
        }
        long remainingNanos() { return expiresAt - System.nanoTime(); }
    }

    static <T> List<T> awaitAll(List<Future<T>> work, AbsoluteDeadline deadline)
            throws InterruptedException, ExecutionException, TimeoutException {
        var values = new ArrayList<T>(work.size());
        boolean success = false;
        try {
            for (var job : work) {
                long timeLeft = deadline.remainingNanos();
                if (timeLeft <= 0) throw new TimeoutException("Shared deadline expired");
                values.add(job.get(timeLeft, TimeUnit.NANOSECONDS));
            }
            success = true;
            return values;
        } finally {
            if (!success) work.forEach(job -> { if (!job.isDone()) job.cancel(true); });
        }
    }

    static <T> List<T> run(List<Callable<T>> actions, Duration budget)
            throws InterruptedException, ExecutionException, TimeoutException {
        var deadline = AbsoluteDeadline.after(budget); // submission counts towards budget
        var jobs = new ArrayList<Future<T>>(actions.size());
        var exits = new Phaser(1); // owning thread plus each accepted runnable
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                for (var action : actions) {
                    if (deadline.remainingNanos() <= 0) throw new TimeoutException("Deadline before submission");
                    var job = new FutureTask<>(action);
                    exits.register();
                    try {
                        pool.execute(() -> {
                            try { job.run(); }
                            finally { exits.arriveAndDeregister(); }
                        });
                    } catch (RuntimeException | Error rejected) {
                        exits.arriveAndDeregister();
                        throw rejected;
                    }
                    jobs.add(job);
                }
                return awaitAll(jobs, deadline);
            } finally {
                jobs.forEach(job -> { if (!job.isDone()) job.cancel(true); });
                pool.shutdown();
                // A cancelled Future is marked done before its action necessarily exits.
                // Wait for the wrapper's finally, including any cleanup in the action.
                // Cleanup is separate from the deadline for getting the results.
                exits.arriveAndAwaitAdvance();
            }
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("Within the budget: " + run(List.of(() -> "course", () -> "enrollment"), Duration.ofSeconds(2)));
        try {
            run(List.of(() -> {
                try {
                    new CountDownLatch(1).await(); // mock I/O which never responds
                    return "unexpected";
                } finally {
                    System.out.println("Blocked task exited; cleanup finished.");
                }
            }), Duration.ofMillis(200));
            throw new AssertionError("The shared deadline should have expired");
        } catch (TimeoutException e) {
            System.out.println("Deadline expired; all task wrappers have exited.");
        }
        try {
            run(List.of(() -> { throw new IOException("Source unavailable"); }), Duration.ofSeconds(2));
        } catch (ExecutionException e) {
            System.out.println("Different from a timeout: " + e.getCause());
        }
    }
}
