import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Task2 {
    record Course(String id, String title, int hours) {}
    record CourseCard(String heading, int hours) {
        String render() {
            return "%s (%d ч.)".formatted(heading, hours);
        }
    }
    record Trace(String stage, String thread) {
        static void log(String stage) {
            Trace event = new Trace(stage, Thread.currentThread().getName());
            System.out.printf("[%s] %s%n", event.thread(), event.stage());
        }
    }
    record User(int id, String name) {}
    record Enrollment(int userId, String courseId) {}

    static final Course JAVA = new Course("java", "Основы Java", 24);
    static final Course GIT = new Course("git", "Основы Git", 12);

    public static void main(String[] args) {
        try (ExecutorService loader = Executors.newFixedThreadPool(
                2, Thread.ofPlatform().name("lab10-loader-", 1).factory())) {
            showCourseCard(loader);
            List<Enrollment> enrollments = enrollmentsForUser(loader).join();
            if (!enrollments.equals(List.of(new Enrollment(7, "java"), new Enrollment(7, "git")))) {
                throw new AssertionError("Неожиданный список записей: " + enrollments);
            }
            System.out.println("Записи пользователя: " + enrollments);

            // thenApply передаёт тип результата функции без «распаковки».
            CompletableFuture<CompletableFuture<List<Enrollment>>> nested = loadUser(loader)
                    .thenApply(user -> loadEnrollmentsAsync(user, loader));
            if (!nested.join().join().equals(enrollments)) {
                throw new AssertionError("Обе цепочки должны загрузить одинаковые записи");
            }
            System.out.println("thenApply с асинхронной функцией требует распаковать два Future.");
        }
    }

    private static void showCourseCard(ExecutorService loader) {
        CountDownLatch chainReady = new CountDownLatch(1);
        CompletableFuture<Void> card = CompletableFuture
                .supplyAsync(() -> {
                    awaitChain(chainReady);
                    Trace.log("supplyAsync: загружаем курс; исполнитель lab10-loader");
                    return JAVA;
                }, loader)
                .thenApply(course -> {
                    Trace.log("thenApply: собираем поля карточки; без отдельного исполнителя");
                    return toCard(course);
                })
                .thenApply(fields -> {
                    Trace.log("thenApply: форматируем карточку; без отдельного исполнителя");
                    return fields.render();
                })
                .thenAccept(formatted -> {
                    Trace.log("thenAccept: выводим карточку; без отдельного исполнителя");
                    System.out.println(formatted);
                });
        // Для воспроизводимости регистрируем стадии до того, как загрузка сможет завершиться.
        chainReady.countDown();
        card.join();
    }

    static CourseCard toCard(Course course) {
        return new CourseCard(course.id() + ": " + course.title(), course.hours());
    }

    static CompletableFuture<List<Enrollment>> enrollmentsForUser(ExecutorService loader) {
        return loadUser(loader).thenCompose(user -> loadEnrollmentsAsync(user, loader));
    }

    private static CompletableFuture<User> loadUser(ExecutorService loader) {
        return CompletableFuture.supplyAsync(() -> {
            Trace.log("Загрузка пользователя; исполнитель lab10-loader");
            return new User(7, "Алекс");
        }, loader);
    }

    private static CompletableFuture<List<Enrollment>> loadEnrollmentsAsync(
            User user, ExecutorService loader) {
        return CompletableFuture.supplyAsync(() -> {
            Trace.log("Загрузка записей для " + user.name() + "; исполнитель lab10-loader");
            return List.of(JAVA, GIT).stream()
                    .map(course -> new Enrollment(user.id(), course.id()))
                    .toList();
        }, loader);
    }

    private static void awaitChain(CountDownLatch chainReady) {
        try {
            chainReady.await();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Загрузка курса прервана", interrupted);
        }
    }
}
