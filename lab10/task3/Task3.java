import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

public class Task3 {
    record Course(String id, String title) {}
    record Job(String id, CompletableFuture<Course> result, FutureTask<Void> running) {}
    record Success(String courseId, Course course) {}
    record Failure(String courseId, Throwable cause) {}
    record Batch(List<Success> successes, List<Failure> failures) {}
    record Item(Success success, Failure failure) {}

    static Job start(String id, ExecutorService executor, CountDownLatch releaseSlow) {
        var job = prepare(id, releaseSlow);
        executor.execute(job.running());
        return job;
    }

    static Job prepare(String id, CountDownLatch releaseSlow) {
        var result = new CompletableFuture<Course>();
        var running = new FutureTask<Void>(() -> {
            try {
                result.complete(loadCourse(id, releaseSlow));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                result.completeExceptionally(e);
            } catch (Throwable e) {
                result.completeExceptionally(e);
            }
        }, null);
        return new Job(id, result, running);
    }

    static Course loadCourse(String id, CountDownLatch releaseSlow)
            throws IOException, InterruptedException {
        return switch (id) {
            case "java" -> new Course(id, "Java");
            case "git" -> new Course(id, "Git");
            case "sql" -> {
                if (!releaseSlow.await(10, TimeUnit.SECONDS)) {
                    throw new IOException("Не дождались ответа сервиса SQL");
                }
                yield new Course(id, "SQL");
            }
            default -> throw new IOException("Курс не найден: " + id);
        };
    }

    static CompletableFuture<List<Course>> failFast(ExecutorService executor, List<Job> jobs) {
        var response = new CompletableFuture<List<Course>>();
        var results = jobs.stream().map(Job::result).toList();

        for (Job job : jobs) {
            job.result().whenComplete((course, error) -> {
                if (error != null && response.completeExceptionally(cause(error))) {
                    // CF.cancel меняет состояние обещания, но не прерывает поток.
                    // Прерывание запрашиваем у FutureTask, выполняемого в пуле.
                    for (Job other : jobs) {
                        if (other != job && !other.result().isDone()) {
                            other.running().cancel(true);
                            other.result().cancel(false);
                        }
                    }
                }
            });
        }

        allOf(results).thenRun(() -> {
            // Все результаты уже готовы; join здесь не блокирует.
            response.complete(results.stream().map(CompletableFuture::join).toList());
        });
        // Сначала подписываемся на каждый результат, только потом запускаем
        // работу. Даже мгновенная ошибка не теряется среди уже готовых ответов.
        jobs.forEach(job -> executor.execute(job.running()));
        return response;
    }

    static CompletableFuture<Batch> partial(List<Job> jobs) {
        List<CompletableFuture<Item>> outcomes = jobs.stream()
                .map(job -> job.result().handle((course, error) -> error == null
                        ? new Item(new Success(job.id(), course), null)
                        : new Item(null, new Failure(job.id(), cause(error)))))
                .toList();

        return allOf(outcomes).thenApply(ignored -> {
            List<Item> ordered = outcomes.stream().map(CompletableFuture::join).toList();
            var successes = ordered.stream().filter(x -> x.success() != null)
                    .map(Item::success).toList();
            var failures = ordered.stream().filter(x -> x.failure() != null)
                    .map(Item::failure).toList();
            return new Batch(successes, failures);
        });
    }

    private static CompletableFuture<Void> allOf(List<? extends CompletableFuture<?>> results) {
        return CompletableFuture.allOf(results.toArray(CompletableFuture<?>[]::new));
    }

    private static Throwable cause(Throwable error) {
        return error instanceof CompletionException && error.getCause() != null
                ? error.getCause() : error;
    }

    public static void main(String[] args) throws Exception {
        var ids = List.of("sql", "missing-a", "java", "missing-b", "git");

        try (var executor = Executors.newFixedThreadPool(ids.size())) {
            var releaseSql = new CountDownLatch(1);
            var jobs = ids.stream().map(id -> prepare(id, releaseSql)).toList();
            try {
                failFast(executor, jobs).get(3, TimeUnit.SECONDS);
                throw new AssertionError("Ожидалась ошибка загрузки курса");
            } catch (java.util.concurrent.ExecutionException e) {
                if (!(e.getCause() instanceof IOException)
                        || !e.getCause().getMessage().startsWith("Курс не найден:")) {
                    throw e;
                }
                // SQL всё ещё не разблокирован, поэтому allOf не мог дождаться
                // его естественного завершения перед выдачей ошибки.
                System.out.println("Fail-fast: " + e.getCause().getMessage());
            }
        }

        try (var executor = Executors.newFixedThreadPool(ids.size())) {
            var releaseSql = new CountDownLatch(1);
            var jobs = ids.stream().map(id -> start(id, executor, releaseSql)).toList();
            // SQL стоит первым во входе, но завершается после Java и Git.
            jobs.get(2).result().get(3, TimeUnit.SECONDS);
            jobs.get(4).result().get(3, TimeUnit.SECONDS);
            var response = partial(jobs);
            releaseSql.countDown();
            Batch batch = response.get(3, TimeUnit.SECONDS);
            var ok = batch.successes().stream().map(Success::courseId).toList();
            var failed = batch.failures().stream().map(Failure::courseId).toList();
            if (!ok.equals(List.of("sql", "java", "git"))
                    || !failed.equals(List.of("missing-a", "missing-b"))) {
                throw new AssertionError("Результаты потеряли порядок входных ID");
            }
            System.out.println("Частичный результат:");
            batch.successes().forEach(x -> System.out.println("  " + x.course()));
            batch.failures().forEach(x -> System.out.println("  " + x.cause().getMessage()));
        }

        try (var executor = Executors.newFixedThreadPool(2)) {
            var allOk = List.of("sql", "java").stream()
                    .map(id -> prepare(id, new CountDownLatch(0))).toList();
            var ok = failFast(executor, allOk).get(3, TimeUnit.SECONDS).stream().map(Course::id).toList();
            if (!ok.equals(List.of("sql", "java"))) {
                throw new AssertionError("Успешный пакет потерял порядок входных ID");
            }
        }
    }
}
