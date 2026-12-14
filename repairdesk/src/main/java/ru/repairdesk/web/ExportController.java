package ru.repairdesk.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.*;
import ru.repairdesk.application.TicketService;
import ru.repairdesk.files.WorkloadCsv;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;

@RestController
public class ExportController {
    private final TicketService service;
    private final WorkloadCsv csv;

    public ExportController(TicketService service, WorkloadCsv csv) {
        this.service = service;
        this.csv = csv;
    }

    @PostMapping("/reports/workload/export")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void export() throws IOException {
        csv.publish(service.workload());
    }

    @ExceptionHandler(IOException.class)
    public ProblemDetail exportFailed(IOException error) {
        String detail = error instanceof AtomicMoveNotSupportedException
                ? "The report directory does not support atomic moves"
                : "Cannot publish workload.csv";
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, detail);
        problem.setProperty("code", "REPORT_EXPORT_FAILED");
        return problem;
    }
}
