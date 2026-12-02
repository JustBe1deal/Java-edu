import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class Task5Test {
    @Test void allTasksReachTheGateAndUseCorrectThreadTypes() throws Exception {
        var comparison = Task5.compare(8);
        assertEquals(8, comparison.platform().waitingAtGate());
        assertEquals(8, comparison.virtual().waitingAtGate());
        assertEquals(8, comparison.platform().completed());
        assertEquals(8, comparison.virtual().completed());
        assertEquals(8, comparison.platform().newPlatformThreads());
        assertEquals(0, comparison.virtual().newPlatformThreads());
    }
}
