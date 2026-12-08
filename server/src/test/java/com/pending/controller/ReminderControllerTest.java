package com.pending.controller;

import com.pending.model.PendingItem;
import com.pending.model.Reminder;
import com.pending.repository.PendingItemRepository;
import com.pending.repository.ReminderRepository;
import com.pending.service.ReminderNotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

public class ReminderControllerTest {

    private final ReminderRepository reminderRepository = mock(ReminderRepository.class);
    private final PendingItemRepository pendingItemRepository = mock(PendingItemRepository.class);
    private final ReminderNotificationService notificationService = mock(ReminderNotificationService.class);
    private final ReminderController controller =
            new ReminderController(reminderRepository, pendingItemRepository, notificationService);

    @Test
    void createReminderRejectsSoftDeletedTaskAndDoesNotSave() {
        Reminder request = new Reminder();
        request.setTaskId(10L);
        request.setReminderTime(OffsetDateTime.now().plusHours(2));

        when(pendingItemRepository.existsByIdAndOwnerIdAndDeletedAtIsNull(10L, 12L)).thenReturn(false);

        ResponseEntity<?> response = controller.createReminder(request, 12L);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        verify(pendingItemRepository).existsByIdAndOwnerIdAndDeletedAtIsNull(10L, 12L);
        verify(reminderRepository, never()).save(any());
    }

    @Test
    void createReminderRejectsAnotherUsersTaskAndDoesNotSave() {
        Reminder request = new Reminder();
        request.setTaskId(10L);
        request.setReminderTime(OffsetDateTime.now().plusHours(2));

        // Task 10 belongs to user 12, not user 99
        when(pendingItemRepository.existsByIdAndOwnerIdAndDeletedAtIsNull(10L, 99L)).thenReturn(false);

        ResponseEntity<?> response = controller.createReminder(request, 99L);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        verify(pendingItemRepository).existsByIdAndOwnerIdAndDeletedAtIsNull(10L, 99L);
        verify(reminderRepository, never()).save(any());
    }

    @Test
    void deleteReminderByAnotherUserDeletesZeroRecordsAndPreservesOriginalReminder() {
        PendingItem ownersTask = new PendingItem();
        ownersTask.setId(10L);
        ownersTask.setOwnerId(12L);

        Reminder ownersReminder = new Reminder();
        ownersReminder.setId(55L);
        ownersReminder.setTaskId(10L);
        ownersReminder.setReminderTime(OffsetDateTime.now().plusDays(1));

        Map<Long, PendingItem> tasks = new HashMap<>(Map.of(10L, ownersTask));
        Map<Long, Reminder> reminders = new HashMap<>(Map.of(55L, ownersReminder));

        // Mirrors ReminderRepository.deleteByIdAndOwnerId JPQL predicate
        when(reminderRepository.deleteByIdAndOwnerId(anyLong(), anyLong())).thenAnswer(invocation -> {
            Long reminderId = invocation.getArgument(0);
            Long ownerId = invocation.getArgument(1);
            Reminder target = reminders.get(reminderId);
            if (target == null) {
                return 0;
            }
            PendingItem task = tasks.get(target.getTaskId());
            if (task != null && ownerId.equals(task.getOwnerId())) {
                reminders.remove(reminderId);
                return 1;
            }
            return 0;
        });

        ResponseEntity<String> attackerResponse = controller.deleteReminder(55L, 99L);

        assertEquals(HttpStatus.NOT_FOUND, attackerResponse.getStatusCode());
        assertTrue(reminders.containsKey(55L), "Original reminder must still be present");
        assertSame(ownersReminder, reminders.get(55L));
        verify(reminderRepository).deleteByIdAndOwnerId(55L, 99L);
    }

}
