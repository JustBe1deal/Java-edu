import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

class Task3Test {
    @Test
    void partialResultRetainsInputOrderForBothGroups() throws Exception {
        var ids = List.of("sql", "unknown-1", "java", "unknown-2", "git");
        try (var executor = Executors.newFixedThreadPool(ids.size())) {
            var releaseSql = new CountDownLatch(1);
            try {
                var jobs = ids.stream().map(id -> Task3.start(id, executor, releaseSql)).toList();
                assertEquals("java", jobs.get(2).result().get(3, TimeUnit.SECONDS).id());
                var pending = Task3.partial(jobs);
                assertFalse(pending.isDone());

                releaseSql.countDown();
                var result = pending.get(3, TimeUnit.SECONDS);
                assertEquals(List.of("sql", "java", "git"),
                        result.successes().stream().map(Task3.Success::courseId).toList());
                assertEquals(List.of("unknown-1", "unknown-2"),
                        result.failures().stream().map(Task3.Failure::courseId).toList());
                result.failures().forEach(failure -> assertInstanceOf(IOException.class, failure.cause()));
            } finally {
                releaseSql.countDown();
            }
        }
    }

    @Test
    void failFastDoesNotWaitForAnotherBlockedLoad() throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            var releaseSql = new CountDownLatch(1);
            try {
                var sql = Task3.prepare("sql", releaseSql);
                var missing = Task3.prepare("missing", releaseSql);
                var failure = assertThrows(ExecutionException.class,
                        () -> Task3.failFast(executor, List.of(sql, missing)).get(3, TimeUnit.SECONDS));
                var cause = assertInstanceOf(IOException.class, failure.getCause());
                assertEquals("Курс не найден: missing", cause.getMessage());
                assertEquals(1L, releaseSql.getCount());
            } finally {
                releaseSql.countDown();
            }
        }
    }
}
