package com.pending.controller;

import com.pending.model.PendingItem;
import com.pending.model.TaskCategory;
import com.pending.repository.PendingItemRepository;
import com.pending.repository.ReminderRepository;
import com.pending.service.GoogleCalendarService;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PendingControllerTest {
    private final PendingItemRepository items = mock(PendingItemRepository.class);
    private final ReminderRepository reminders = mock(ReminderRepository.class);
    private final GoogleCalendarService calendarService =
            mock(GoogleCalendarService.class);
    private final PendingController controller =
            new PendingController(items, reminders, calendarService);

    @Test void legacyAndExplicitCategoriesSurviveUpdates() {
        PendingItem task = new PendingItem();
        assertEquals(TaskCategory.Other, task.getCategory());
        task.setTitle("Category review");
        task.setCategory(TaskCategory.Work);
        when(items.save(any())).thenAnswer(call -> call.getArgument(0));
        assertEquals(TaskCategory.Work, controller.createItem(task, 12L).getBody().getCategory());
        when(items.findByIdAndOwnerIdAndDeletedAtIsNull(9L, 12L)).thenReturn(Optional.of(task));
        PendingItem edit = new PendingItem();
        edit.setCategory(TaskCategory.Personal);
        assertEquals(TaskCategory.Personal, controller.updateItem(9L, edit, 12L).getBody().getCategory());
        assertEquals(TaskCategory.Personal, controller.updateItem(9L, new PendingItem(), 12L).getBody().getCategory());
    }

    @Test void completionTimeRecordsTheTransitionOnly() {
        PendingItem task = new PendingItem();
        when(items.findByIdAndOwnerIdAndDeletedAtIsNull(7L, 12L)).thenReturn(Optional.of(task));
        when(items.save(any())).thenAnswer(call -> call.getArgument(0));
        PendingItem edit = new PendingItem();
        edit.setStatus(3);
        OffsetDateTime resolved = controller.updateItem(7L, edit, 12L).getBody().getResolvedAt();
        assertNotNull(resolved);
        assertEquals(resolved, controller.updateItem(7L, edit, 12L).getBody().getResolvedAt());
        // A historical completion with no recorded time must stay undated.
        task.setResolvedAt(null);
        assertNull(controller.updateItem(7L, edit, 12L).getBody().getResolvedAt());
    }

    @Test
    void getAllItemsReturnsOnlyActiveTasksForAuthenticatedUser() {
        PendingItem activeOwned = new PendingItem();
        activeOwned.setId(1L);
        activeOwned.setOwnerId(12L);
        activeOwned.setTitle("Active task");
        activeOwned.setDeletedAt(null);

        PendingItem deletedOwned = new PendingItem();
        deletedOwned.setId(2L);
        deletedOwned.setOwnerId(12L);
        deletedOwned.setTitle("Soft-deleted task");
        deletedOwned.setDeletedAt(OffsetDateTime.now().minusHours(1));

        PendingItem otherUsersActive = new PendingItem();
        otherUsersActive.setId(3L);
        otherUsersActive.setOwnerId(99L);
        otherUsersActive.setTitle("Other user's task");
        otherUsersActive.setDeletedAt(null);

        List<PendingItem> allTasks = List.of(activeOwned, deletedOwned, otherUsersActive);

        when(items.findByOwnerIdAndDeletedAtIsNull(anyLong())).thenAnswer(invocation -> {
            Long requestedOwner = invocation.getArgument(0);
            return allTasks.stream()
                    .filter(t -> requestedOwner.equals(t.getOwnerId()) && t.getDeletedAt() == null)
                    .toList();
        });

        List<PendingItem> result = controller.getAllItems(12L);

        assertEquals(1, result.size());
        assertSame(activeOwned, result.get(0));
        verify(items).findByOwnerIdAndDeletedAtIsNull(12L);
        verify(items, never()).findByOwnerId(anyLong());
    }

    @Test
    void updateItemReturnsUnauthorizedWhenUserIdIsNull() {
        PendingItem edit = new PendingItem();
        edit.setTitle("Attempted unauthenticated update");

        ResponseEntity<PendingItem> response = controller.updateItem(7L, edit, null);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verifyNoInteractions(items, reminders);
    }

    @Test
    void updateItemCannotModifyAnotherUsersTask() {
        PendingItem ownersTask = new PendingItem();
        ownersTask.setId(7L);
        ownersTask.setOwnerId(12L);
        ownersTask.setTitle("Original title");

        PendingItem attackerEdit = new PendingItem();
        attackerEdit.setTitle("Hijacked title");
        attackerEdit.setStatus(3);

        when(items.findByIdAndOwnerIdAndDeletedAtIsNull(7L, 99L)).thenReturn(Optional.empty());

        ResponseEntity<PendingItem> response = controller.updateItem(7L, attackerEdit, 99L);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertEquals("Original title", ownersTask.getTitle());
        verify(items, never()).save(any());
        verify(reminders, never()).deleteByTaskId(anyLong());
    }
}
