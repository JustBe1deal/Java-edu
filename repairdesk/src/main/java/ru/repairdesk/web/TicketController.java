package ru.repairdesk.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ru.repairdesk.application.TicketService;
import ru.repairdesk.application.WorkloadReport;
import ru.repairdesk.domain.Priority;
import ru.repairdesk.domain.Status;
import ru.repairdesk.domain.Ticket;

@RestController
public class TicketController {
    private final TicketService service;
    private final TicketMapper mapper;

    public TicketController(TicketService service, TicketMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @PostMapping("/tickets")
    public ResponseEntity<TicketDto> create(@Valid @RequestBody CreateTicketRequest request) {
        Ticket ticket = service.create(request.deviceName(), request.issueDescription(), request.priority());
        return ResponseEntity.created(URI.create("/tickets/" + ticket.id())).body(mapper.toDto(ticket));
    }

    @GetMapping("/tickets/{id}")
    public TicketDto get(@PathVariable long id) {
        return mapper.toDto(service.get(id));
    }

    @GetMapping("/tickets")
    public List<TicketDto> list(@RequestParam(required = false) Status status,
                                @RequestParam(required = false) Priority priority) {
        return service.list(status, priority).stream().map(mapper::toDto).toList();
    }

    @PatchMapping("/tickets/{id}/status")
    public TicketDto changeStatus(@PathVariable long id, @Valid @RequestBody ChangeStatusRequest request) {
        Ticket ticket = service.changeStatus(id, request.status(), request.technicianId(), request.resolution());
        return mapper.toDto(ticket);
    }

    @GetMapping("/reports/workload")
    public WorkloadReport workload() {
        return service.workload();
    }

    public record CreateTicketRequest(@NotBlank String deviceName, @NotBlank String issueDescription,
                                      Priority priority) { }

    public record ChangeStatusRequest(@NotNull Status status, Long technicianId, String resolution) { }
}
