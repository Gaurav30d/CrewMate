package com.crewmate.content.controller;

import com.crewmate.content.dto.PagedResponse;
import com.crewmate.content.dto.ProductionTaskRequest;
import com.crewmate.content.dto.ProductionTaskResponse;
import com.crewmate.content.dto.UpdateTaskStatusRequest;
import com.crewmate.content.entity.TaskPriority;
import com.crewmate.content.entity.TaskStatus;
import com.crewmate.content.entity.TaskType;
import com.crewmate.content.security.JwtSubjectExtractor;
import com.crewmate.content.service.ProductionTaskService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST endpoints for managing the authenticated creator's production tasks and reminders.
 */
@RestController
@RequestMapping("/api/tasks")
public class ProductionTaskController {

    private final ProductionTaskService productionTaskService;

    public ProductionTaskController(ProductionTaskService productionTaskService) {
        this.productionTaskService = productionTaskService;
    }

    @PostMapping
    public ResponseEntity<ProductionTaskResponse> createTask(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody ProductionTaskRequest request
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.status(HttpStatus.CREATED).body(productionTaskService.createTask(userId, request));
    }

    @GetMapping
    public ResponseEntity<PagedResponse<ProductionTaskResponse>> listTasks(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) TaskStatus status,
            @RequestParam(required = false) TaskPriority priority,
            @RequestParam(required = false) TaskType taskType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(productionTaskService.listTasks(userId, status, priority, taskType, page, size));
    }

    @GetMapping("/upcoming")
    public ResponseEntity<PagedResponse<ProductionTaskResponse>> listUpcomingTasks(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(productionTaskService.listUpcomingTasks(userId, page, size));
    }

    @GetMapping("/overdue")
    public ResponseEntity<PagedResponse<ProductionTaskResponse>> listOverdueTasks(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(productionTaskService.listOverdueTasks(userId, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ProductionTaskResponse> getTask(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(productionTaskService.getTask(userId, id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ProductionTaskResponse> updateTask(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody ProductionTaskRequest request
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(productionTaskService.updateTask(userId, id, request));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<ProductionTaskResponse> updateStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTaskStatusRequest request
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        return ResponseEntity.ok(productionTaskService.updateStatus(userId, id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteTask(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        UUID userId = JwtSubjectExtractor.extractUserId(jwt);
        productionTaskService.deleteTask(userId, id);
        return ResponseEntity.noContent().build();
    }
}
