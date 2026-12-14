package ru.repairdesk.files;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import ru.repairdesk.application.WorkloadReport;
import ru.repairdesk.domain.Status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

@Component
public class WorkloadCsv {
    private final Path directory;

    public WorkloadCsv(@Value("${repair.reports.directory}") Path directory) {
        this.directory = directory;
    }

    public void publish(WorkloadReport report) throws IOException {
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, "workload-", ".tmp");
        try {
            Files.writeString(temporary, format(report), StandardCharsets.UTF_8);
            replace(temporary, directory.resolve("workload.csv"));
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    void replace(Path temporary, Path target) throws IOException {
        // A non-atomic fallback could expose a partial report to readers.
        Files.move(temporary, target, ATOMIC_MOVE, REPLACE_EXISTING);
    }

    private String format(WorkloadReport report) {
        StringBuilder csv = new StringBuilder("metric,count\r\n");
        for (Status status : Status.values()) {
            csv.append(status).append(',').append(report.byStatus().get(status)).append("\r\n");
        }
        return csv.append("overdueCount,").append(report.overdueCount()).append("\r\n").toString();
    }
}
