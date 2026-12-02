import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class Task1 {
    public static void main(String[] args) throws IOException {
        Path data = Files.createTempFile("lab10-task1-", ".txt");
        try {
            Files.writeString(data, "42", StandardCharsets.UTF_8);
            ExecutorService pool = Executors.newSingleThreadExecutor();
            try {
                demonstrateResultAndError(pool, data);
                demonstrateTimeoutAndCancellation(pool, data);
            } finally {
                shutdownAndAwait(pool);
            }
            System.out.println("Исполнитель завершён.");
        } catch (InterruptedException interrupted) {
            // main не передаёт InterruptedException дальше, поэтому восстанавливаем флаг.
            Thread.currentThread().interrupt();
            System.err.println("Главный поток получил запрос на прерывание.");
        } catch (ExecutionException | TimeoutException unexpected) {
            throw new IllegalStateException("Демонстрация не завершилась штатно", unexpected);
        } finally {
            Files.deleteIfExists(data);
        }
    }

    private static void demonstrateResultAndError(ExecutorService pool, Path data)
            throws InterruptedException, ExecutionException, TimeoutException {
        Runnable action = () -> System.out.println("Runnable: действие без результата.");
        Future<?> actionResult = pool.submit(action);
        System.out.println("Результат Future от Runnable: "
                + getWithin(actionResult, 2, TimeUnit.SECONDS));

        Callable<Integer> readNumber = () -> Integer.parseInt(
                Files.readString(data, StandardCharsets.UTF_8));
        Future<Integer> number = pool.submit(readNumber);
        System.out.println("Callable: " + getWithin(number, 2, TimeUnit.SECONDS));

        Callable<Integer> failing = () -> {
            throw new IOException("Пример проверяемого исключения из Callable");
        };
        Future<Integer> failed = pool.submit(failing);
        try {
            getWithin(failed, 2, TimeUnit.SECONDS);
            throw new AssertionError("Ожидалась ошибка задачи");
        } catch (ExecutionException error) {
            if (!(error.getCause() instanceof IOException)) {
                throw error;
            }
            System.out.println("Ошибка задачи (ExecutionException): " + error.getCause());
        }
    }

    private static void demonstrateTimeoutAndCancellation(ExecutorService pool, Path data)
            throws InterruptedException, ExecutionException, TimeoutException {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch workGate = new CountDownLatch(1);
        CountDownLatch cleanedUp = new CountDownLatch(1);

        Future<Integer> slow = pool.submit(() -> interruptibleWait(data, started, workGate, cleanedUp));

        try {
            requireSignal(started, "Долгая задача не запустилась");
            try {
                getWithin(slow, 100, TimeUnit.MILLISECONDS);
                throw new AssertionError("Блокирующая задача не должна завершиться сама");
            } catch (TimeoutException timeout) {
                System.out.println("Тайм-аут ожидания (TimeoutException), задача ещё работает.");
                if (!slow.cancel(true)) {
                    throw new AssertionError("Запрос отмены не принят");
                }
                // После cancel(true) Future уже отменён, но поток может ещё завершаться.
                requireSignal(cleanedUp, "Задача не освободила ресурс");
                if (!slow.isCancelled()) {
                    throw new AssertionError("Future не помечен отменённым");
                }
                System.out.println("Future отменён; ресурс закрыт. Повторного ожидания результата нет.");
            } catch (CancellationException unexpected) {
                throw new AssertionError("Задачу отменили до демонстрации", unexpected);
            }
        } finally {
            slow.cancel(true);
        }
    }

    static int interruptibleWait(Path data, CountDownLatch started, CountDownLatch workGate,
            CountDownLatch cleanedUp) throws IOException, InterruptedException {
        try (BufferedReader reader = Files.newBufferedReader(data, StandardCharsets.UTF_8)) {
            started.countDown();
            workGate.await();
            return Integer.parseInt(reader.readLine());
        } catch (InterruptedException interrupted) {
            System.out.println("Задача получила InterruptedException и выходит.");
            // Callable.call допускает checked exception: передаём его, а не глотаем.
            throw interrupted;
        } finally {
            // Срабатывает после закрытия reader, отдельно от статуса Future.
            cleanedUp.countDown();
        }
    }

    static <T> T getWithin(Future<T> future, long duration, TimeUnit unit)
            throws InterruptedException, ExecutionException, TimeoutException {
        return future.get(duration, unit);
    }

    static void shutdownAndAwait(ExecutorService executor) {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(2, TimeUnit.SECONDS)) {
                executor.shutdownNow();
                if (!executor.awaitTermination(2, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Исполнитель не завершил работу");
                }
            }
        } catch (InterruptedException interrupted) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private static void requireSignal(CountDownLatch signal, String failure)
            throws InterruptedException, TimeoutException {
        if (!signal.await(2, TimeUnit.SECONDS)) {
            throw new TimeoutException(failure);
        }
    }
}
