import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public class Task5 {
    record Run(int submitted, int waitingAtGate, int completed, int newPlatformThreads,
               int extraPeakPlatformThreads, long heapDeltaKiB, Duration elapsed) {}
    record Comparison(Run platform, Run virtual) {}

    static Run measure(int n, boolean virtual) throws Exception {
        var waiting = new CountDownLatch(n);
        var release = new CountDownLatch(1);
        var platformCreated = new AtomicInteger();
        var threads = ManagementFactory.getThreadMXBean(); // JVM platform threads only
        var heap = ManagementFactory.getMemoryMXBean();
        var jobs = new ArrayList<Future<Boolean>>(n);
        int baseline = threads.getThreadCount();
        threads.resetPeakThreadCount();
        long heapAtStart = heap.getHeapMemoryUsage().getUsed();
        long start = System.nanoTime();
        try (var pool = virtual ? Executors.newVirtualThreadPerTaskExecutor()
                : Executors.newCachedThreadPool(r ->
                    Thread.ofPlatform().name("task5-platform-" + platformCreated.incrementAndGet()).unstarted(r))) {
            try {
                for (int i = 0; i < n; i++) {
                    jobs.add(pool.submit(() -> {
                        waiting.countDown();
                        release.await(); // real blocking, not a CPU simulation
                        return Thread.currentThread().isVirtual();
                    }));
                }
                if (!waiting.await(15, TimeUnit.SECONDS)) {
                    throw new TimeoutException("Only " + (n - waiting.getCount()) + " tasks reached the gate");
                }
                int extraPeak = Math.max(0, threads.getPeakThreadCount() - baseline);
                long heapDelta = (heap.getHeapMemoryUsage().getUsed() - heapAtStart) / 1024;
                release.countDown();
                int done = 0;
                for (var job : jobs) {
                    if (job.get(15, TimeUnit.SECONDS) != virtual) throw new IllegalStateException("Wrong thread type");
                    done++;
                }
                return new Run(n, n, done, platformCreated.get(), extraPeak, heapDelta,
                        Duration.ofNanos(System.nanoTime() - start));
            } finally {
                release.countDown(); // also unblock the pool if a submit or wait fails
            }
        }
    }

    static Comparison compare(int n) throws Exception {
        if (n < 1 || n > 256) throw new IllegalArgumentException("n must be in 1..256");
        return new Comparison(measure(n, false), measure(n, true));
    }

    private static void print(String type, Run r) {
        System.out.printf("%-8s submitted=%d at gate=%d complete=%d dedicated platform=%d " +
                        "JVM platform peak increase=%d heap delta=%+d KiB time=%.2f ms%n",
                type, r.submitted(), r.waitingAtGate(), r.completed(), r.newPlatformThreads(),
                r.extraPeakPlatformThreads(), r.heapDeltaKiB(), r.elapsed().toNanos() / 1_000_000.0);
    }

    public static void main(String[] args) throws Exception {
        int n = args.length == 0 ? 96 : Integer.parseInt(args[0]);
        var runs = compare(n);
        print("platform", runs.platform());
        print("virtual", runs.virtual());
        System.out.println("JVM peak includes background threads; heap delta is not RSS or total resource cost.");
        System.out.println("This is an illustration of blocked concurrency, not a performance benchmark.");
    }
}
