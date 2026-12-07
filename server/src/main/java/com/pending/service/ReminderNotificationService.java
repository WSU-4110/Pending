package com.pending.service;

import com.pending.model.AppPreferences;
import com.pending.model.PendingItem;
import com.pending.model.PendingUser;
import com.pending.model.Reminder;
import com.pending.repository.AppPreferencesRepository;
import com.pending.repository.PendingItemRepository;
import com.pending.repository.PendingUserRepository;
import com.pending.repository.ReminderRepository;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ReminderNotificationService {

    private final ReminderRepository reminderRepository;
    private final PendingItemRepository pendingItemRepository;
    private final PendingUserRepository pendingUserRepository;
    private final AppPreferencesRepository appPreferencesRepository;
    private final EmailService emailService;

    public ReminderNotificationService(ReminderRepository reminderRepository,
                                       PendingItemRepository pendingItemRepository,
                                       PendingUserRepository pendingUserRepository,
                                       AppPreferencesRepository appPreferencesRepository,
                                       EmailService emailService) {
        this.reminderRepository = reminderRepository;
        this.pendingItemRepository = pendingItemRepository;
        this.pendingUserRepository = pendingUserRepository;
        this.appPreferencesRepository = appPreferencesRepository;
        this.emailService = emailService;
    }

    private boolean isEmailReminderEnabled(AppPreferences prefs) {
        if (prefs == null) {
            return true;
        }
        return prefs.isNotificationEnabled() && prefs.isEmailNotifications();
    }

    @Scheduled(fixedDelay = 60000)
    public void processDueReminders() {
        List<Reminder> dueReminders = reminderRepository.findByReminderTimeLessThanEqual(OffsetDateTime.now());
        if (dueReminders.isEmpty()) {
            return;
        }

        Set<Long> taskIds = dueReminders.stream()
                .map(Reminder::getTaskId)
                .collect(Collectors.toSet());
        Map<Long, PendingItem> tasksById = pendingItemRepository.findAllById(taskIds).stream()
                .collect(Collectors.toMap(PendingItem::getId, Function.identity()));

        Set<Long> ownerIds = tasksById.values().stream()
                .map(PendingItem::getOwnerId)
                .collect(Collectors.toSet());
        Map<Long, PendingUser> usersById = pendingUserRepository.findAllById(ownerIds).stream()
                .collect(Collectors.toMap(PendingUser::getId, Function.identity()));
        Map<Long, AppPreferences> prefsByUserId = appPreferencesRepository.findAllById(ownerIds).stream()
                .collect(Collectors.toMap(AppPreferences::getUserId, Function.identity()));

        List<Long> idsToDelete = new ArrayList<>();

        for (Reminder reminder : dueReminders) {
            PendingItem task = tasksById.get(reminder.getTaskId());
            if (task == null
                    || task.getDeletedAt() != null
                    || task.getResolvedAt() != null
                    || (task.getStatus() != null && task.getStatus() >= 3)) {
                idsToDelete.add(reminder.getId());
                continue;
            }

            PendingUser user = usersById.get(task.getOwnerId());
            if (user == null || user.isDeleted() || !user.isVerified()) {
                idsToDelete.add(reminder.getId());
                continue;
            }

            if (!isEmailReminderEnabled(prefsByUserId.get(task.getOwnerId()))) {
                idsToDelete.add(reminder.getId());
                continue;
            }

            try {
                emailService.sendTaskReminderEmail(user, task, reminder.getReminderTime());
                idsToDelete.add(reminder.getId());
            } catch (Exception e) {
                System.err.println("Failed to send reminder email for reminder ID " + reminder.getId() + ": " + e.getMessage());
            }
        }

        if (!idsToDelete.isEmpty()) {
            reminderRepository.deleteAllByIdInBatch(idsToDelete);
        }
    }

    public void sendTestReminderEmail(Long taskId, Long ownerId) {
        PendingItem task = pendingItemRepository
                .findByIdAndOwnerIdAndDeletedAtIsNull(taskId, ownerId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Task not found or does not belong to the authenticated user."
                ));

        PendingUser user = pendingUserRepository.findByIdAndDeletedAtIsNull(ownerId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User not found."
                ));

        AppPreferences prefs = appPreferencesRepository.findById(ownerId).orElse(null);
        if (!isEmailReminderEnabled(prefs)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Email notifications are disabled in user preferences."
            );
        }

        emailService.sendTaskReminderEmail(user, task, OffsetDateTime.now());
    }
}
