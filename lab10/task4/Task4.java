import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

public class Task4 {
    // Для вычислений число рабочих потоков ограничено доступными процессорами.
    private static final int CORES = Math.max(1, Runtime.getRuntime().availableProcessors());
    // В демонстрации четыре platform-потока ограничивают число I/O-запросов.
    // При реальной работе значение зависит от задержек и лимитов сервиса.
    private static final int IO_WORKERS = 4;

    record ReadResult(String text, boolean virtualThread) {}

    static ExecutorService cpuExecutor() {
        var workerNumber = new AtomicInteger();
        return Executors.newFixedThreadPool(CORES, task ->
                Thread.ofPlatform().daemon(false)
                        .name("coursehub-cpu-" + workerNumber.incrementAndGet()).unstarted(task));
    }

    static long sum(int n) {
        long result = 0;
        for (int i = 1; i <= n; i++) {
            result += i;
        }
        return result;
    }

    static ReadResult read(Path file, CountDownLatch started, CountDownLatch responseReady)
            throws IOException, InterruptedException {
        // Защёлка воспроизводит ожидание ответа внешней системы без sleep.
        started.countDown();
        if (!responseReady.await(10, TimeUnit.SECONDS)) {
            throw new IOException("Не пришёл ответ сервиса файлов");
        }
        return new ReadResult(Files.readString(file).trim(), Thread.currentThread().isVirtual());
    }

    static void sharedPool(Path file) throws Exception {
        var started = new CountDownLatch(1);
        var ready = new CountDownLatch(1);

        try (var pool = Executors.newFixedThreadPool(1)) {
            var blockedIo = pool.submit(() -> read(file, started, ready));
            try {
                if (!started.await(3, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("I/O-задача не запустилась");
                }
                var cpu = pool.submit(() -> sum(100_000));
                try {
                    cpu.get(150, TimeUnit.MILLISECONDS);
                    throw new AssertionError("CPU-задача не должна была получить занятый поток");
                } catch (TimeoutException expected) {
                    System.out.println("Общий пул: CPU-задача за 150 мс не получила поток.");
                }
                ready.countDown();
                if (cpu.get(3, TimeUnit.SECONDS) != 5_000_050_000L) {
                    throw new AssertionError("Неверная сумма после разблокировки пула");
                }
                System.out.println("После разблокировки I/O общий пул завершил обе задачи.");
                blockedIo.get(3, TimeUnit.SECONDS);
            } finally {
                ready.countDown();
            }
        }
    }

    // Виртуальные потоки удобны для большого числа ожидающих задач:
    // при ожидании на защёлке виртуальный поток не занимает carrier thread.
    // Вычисления всё равно ограничены ядрами, поэтому CPU-пул остаётся прежним.
    static void splitPools(Path file, boolean virtualIo) throws Exception {
        var started = new CountDownLatch(1);
        var ready = new CountDownLatch(1);

        try (var cpu = cpuExecutor();
             ExecutorService io = virtualIo ? Executors.newVirtualThreadPerTaskExecutor()
                                            : Executors.newFixedThreadPool(IO_WORKERS)) {
            var ioResult = io.submit(() -> read(file, started, ready));
            try {
                if (!started.await(3, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("I/O-задача не запустилась");
                }
                long total = cpu.submit(() -> sum(100_000)).get(3, TimeUnit.SECONDS);
                if (total != 5_000_050_000L || ioResult.isDone()) {
                    throw new AssertionError("Вычисление должно закончиться до ответа I/O");
                }
                ready.countDown();
                ReadResult result = ioResult.get(3, TimeUnit.SECONDS);
                if (!result.text().equals("Java") || result.virtualThread() != virtualIo) {
                    throw new AssertionError("Неподходящий результат или тип I/O-потока");
                }
                System.out.printf("CPU (%d рабочих потоков): сумма %d готова до ответа I/O.%n",
                        CORES, total);
                System.out.printf("I/O (%s): курс %s.%n",
                        result.virtualThread() ? "виртуальный поток на задачу" :
                                "фиксированный пул из " + IO_WORKERS, result.text());

                var missing = file.resolveSibling("missing.txt");
                try {
                    io.submit(() -> read(missing, new CountDownLatch(0), ready))
                            .get(3, TimeUnit.SECONDS);
                    throw new AssertionError("Ожидалась ошибка чтения отсутствующего файла");
                } catch (ExecutionException e) {
                    if (!(e.getCause() instanceof IOException)) {
                        throw e;
                    }
                    System.out.println("Ошибка чтения обработана: "
                            + e.getCause().getClass().getSimpleName());
                }
            } finally {
                ready.countDown();
            }
        }
    }

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory("practice10-task4-");
        Path file = directory.resolve("course.txt");
        try {
            Files.writeString(file, "Java");
            sharedPool(file);
            splitPools(file, false);
            splitPools(file, true);
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(directory);
        }
    }
}
