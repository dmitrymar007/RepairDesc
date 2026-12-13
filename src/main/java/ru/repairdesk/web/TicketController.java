package ru.repairdesk.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ru.repairdesk.application.TicketService;
import ru.repairdesk.domain.Priority;
import ru.repairdesk.domain.Ticket;
import ru.repairdesk.domain.TicketStatus;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/tickets")
public class TicketController {
    private final TicketService service;
    private final TicketMapper mapper;

    public TicketController(TicketService service, TicketMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @PostMapping
    public ResponseEntity<TicketDto> create(@Valid @RequestBody CreateRequest request) {
        Ticket ticket = service.create(request.deviceName(), request.issueDescription(), request.priority());
        return ResponseEntity.created(URI.create("/tickets/" + ticket.id())).body(mapper.toDto(ticket));
    }

    @GetMapping("/{id}")
    public TicketDto get(@PathVariable long id) {
        return mapper.toDto(service.get(id));
    }

    @GetMapping
    public List<TicketDto> find(@RequestParam(required = false) TicketStatus status,
                                @RequestParam(required = false) Priority priority) {
        return service.find(status, priority).stream().map(mapper::toDto).toList();
    }

    @PatchMapping("/{id}/status")
    public TicketDto changeStatus(@PathVariable long id, @Valid @RequestBody StatusRequest request) {
        return mapper.toDto(service.changeStatus(id, request.status(),
                request.technicianId(), request.resolution()));
    }

    public record CreateRequest(@NotBlank String deviceName, @NotBlank String issueDescription,
                                Priority priority) {
    }

    public record StatusRequest(@NotNull TicketStatus status, Long technicianId, String resolution) {
    }
}
