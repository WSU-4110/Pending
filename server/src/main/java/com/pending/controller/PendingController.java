package com.pending.controller;

import com.pending.model.PendingItem;
import com.pending.repository.PendingItemRepository;

import com.pending.repository.ReminderRepository;
import com.pending.service.GoogleCalendarService;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.List;

@RestController
@RequestMapping("/api")
public class PendingController {

    private final PendingItemRepository pendingItemRepository;
    private final ReminderRepository reminderRepository;
    private final GoogleCalendarService googleCalendarService;

    public PendingController(PendingItemRepository pendingItemRepository,
                             ReminderRepository reminderRepository,
                             GoogleCalendarService googleCalendarService) {
        this.pendingItemRepository = pendingItemRepository;
        this.reminderRepository = reminderRepository;
        this.googleCalendarService = googleCalendarService;
    }

    // Retrieves all pending tasks that belong to the authenticated user
    @Transactional(readOnly = true)
    @GetMapping("/items")
    public List<PendingItem> getAllItems(@AuthenticationPrincipal Long userId) {
        return pendingItemRepository.findByOwnerIdAndDeletedAtIsNull(userId);
    }

    // Retrieve a single task that belongs to the authenticated user
    @Transactional(readOnly = true)
    @GetMapping("/items/{id}")
    public ResponseEntity<PendingItem> getItemById(@PathVariable Long id,
                                                   @AuthenticationPrincipal Long userId) {
        return pendingItemRepository.findByIdAndOwnerIdAndDeletedAtIsNull(id, userId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @Transactional
    @PostMapping("/items")
    public ResponseEntity<PendingItem> createItem(@Valid @RequestBody PendingItem item,
                                  @AuthenticationPrincipal Long userId) {
        item.setId(null);
        item.setOwnerId(userId);
        item.setCreatedAt(OffsetDateTime.now());
        item.setUpdatedAt(OffsetDateTime.now());
        if(item.getStatus() == null) item.setStatus(0);
        if(item.getPriority() == null) item.setPriority(0);

        item.setCategory(item.getCategory());
        item.setResolvedAt(item.getStatus() >= 3 ? item.getUpdatedAt() : null);
        PendingItem savedItem = pendingItemRepository.save(item);
        googleCalendarService.syncTaskAsync(savedItem.getId(), userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(savedItem);
    }

    @Transactional
    @PutMapping("/items/{id}")
    public ResponseEntity<PendingItem> updateItem(@PathVariable Long id,
                                                  @Valid @RequestBody PendingItem updatedItem,
                                                  @AuthenticationPrincipal Long userId) {

        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        return pendingItemRepository.findByIdAndOwnerIdAndDeletedAtIsNull(id, userId)
                .map(item -> {
                    item.setTitle(updatedItem.getTitle());
                    item.setWaitingOn(updatedItem.getWaitingOn());
                    item.setStartDate(updatedItem.getStartDate());
                    item.setExpectedResponseDate(updatedItem.getExpectedResponseDate());

                    boolean wasCompleted = item.getStatus() != null && item.getStatus() >= 3;
                    if (updatedItem.hasCategory()) item.setCategory(updatedItem.getCategory());
                    item.setStatus(updatedItem.getStatus());
                    item.setNotes(updatedItem.getNotes());
                    item.setPriority(updatedItem.getPriority());
                    item.setUpdatedAt(OffsetDateTime.now());

                    // If status is updated, mark as resolved
                    if(updatedItem.getStatus() != null && updatedItem.getStatus() >= 3) {
                        if (!wasCompleted) item.setResolvedAt(item.getUpdatedAt());
                        reminderRepository.deleteByTaskId(id);
                    }else{
                        item.setResolvedAt(null);
                    }

                    PendingItem savedItem = pendingItemRepository.save(item);
                    googleCalendarService.syncTaskAsync(savedItem.getId(), userId);
                    return ResponseEntity.ok(savedItem);
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    // Soft deletes tasks by updating deleted at
    @Transactional
    @DeleteMapping("/items/{id}")
    public ResponseEntity<String> deleteItem(@PathVariable Long id,
                                             @AuthenticationPrincipal Long userId) {

        return pendingItemRepository.findByIdAndOwnerIdAndDeletedAtIsNull(id, userId)
                .map(item -> {
                    item.setDeletedAt(OffsetDateTime.now());
                    pendingItemRepository.save(item);
                    reminderRepository.deleteByTaskId(id);
                    googleCalendarService.deleteTaskEventAsync(item.getId(), userId);
                    return ResponseEntity.ok("Pending item marked for deletion");
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}