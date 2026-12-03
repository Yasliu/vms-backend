package com.vms.controller;

import com.vms.dto.AssignmentRequest;
import com.vms.dto.AssignmentResponse;
import com.vms.dto.PageResponse;
import com.vms.service.AssignmentService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/assignments")
public class AssignmentController {

    private final AssignmentService service;

    public AssignmentController(AssignmentService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<AssignmentResponse> assign(@Valid @RequestBody AssignmentRequest request) {
        AssignmentResponse created = service.assign(request);
        var location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    /** Gives a vehicle that has a driver a different one: ends the current assignment and starts a new one. */
    @PostMapping("/change")
    public ResponseEntity<AssignmentResponse> change(@Valid @RequestBody AssignmentRequest request) {
        AssignmentResponse created = service.change(request);
        var location = ServletUriComponentsBuilder.fromCurrentContextPath().path("/api/v1/assignments/{id}")
                .buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    /** Ends an assignment. POST rather than DELETE because the record is kept as history. */
    @PostMapping("/{id}/end")
    public AssignmentResponse end(@PathVariable Long id) {
        return service.end(id);
    }

    @GetMapping
    public PageResponse<AssignmentResponse> search(
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) Long vehicleId,
            @RequestParam(required = false) Long driverId,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20, sort = {"assignedAt", "id"}, direction = Sort.Direction.DESC) Pageable pageable) {
        return service.search(active, vehicleId, driverId, q, pageable);
    }

    @GetMapping("/{id}")
    public AssignmentResponse get(@PathVariable Long id) {
        return service.get(id);
    }
}
