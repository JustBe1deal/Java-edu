import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

class Task2Test {
    @Test
    void courseCardIncludesIdTitleAndHours() {
        Task2.Course course = new Task2.Course("net", "Сети", 16);
        assertEquals("net: Сети (16 ч.)", Task2.toCard(course).render());
    }

    @Test
    void asyncLookupReturnsFlatTypedEnrollmentsEvenOnOneWorker() throws Exception {
        try (ExecutorService loader = Executors.newSingleThreadExecutor()) {
            CompletableFuture<List<Task2.Enrollment>> future = Task2.enrollmentsForUser(loader);
            assertEquals(List.of(new Task2.Enrollment(7, "java"),
                    new Task2.Enrollment(7, "git")), future.get(2, TimeUnit.SECONDS));
        }
    }
}
