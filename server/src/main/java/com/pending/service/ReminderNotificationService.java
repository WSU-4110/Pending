package com.pending.service;

import com.pending.model.PendingItem;
import com.pending.model.PendingUser;
import com.pending.model.Reminder;
import com.pending.repository.PendingItemRepository;
import com.pending.repository.PendingUserRepository;
import com.pending.repository.ReminderRepository;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class ReminderNotificationService {

    private final ReminderRepository reminderRepository;
    private final PendingItemRepository pendingItemRepository;
    private final PendingUserRepository pendingUserRepository;
    private final EmailService emailService;

    public ReminderNotificationService(ReminderRepository reminderRepository,
                                       PendingItemRepository pendingItemRepository,
                                       PendingUserRepository pendingUserRepository,
                                       EmailService emailService) {
        this.reminderRepository = reminderRepository;
        this.pendingItemRepository = pendingItemRepository;
        this.pendingUserRepository = pendingUserRepository;
        this.emailService = emailService;
    }

    @Scheduled(fixedRate = 60000)
    public void processDueReminders() {
        List<Reminder> dueReminders = reminderRepository.findByReminderTimeLessThanEqual(OffsetDateTime.now());

        for(Reminder reminder : dueReminders) {
            Optional<PendingItem> taskOpt = pendingItemRepository.findById(reminder.getTaskId());

            if(taskOpt.isEmpty()
                || taskOpt.get().getDeletedAt() != null
                || taskOpt.get().getResolvedAt() != null
                || (taskOpt.get().getStatus() != null && taskOpt.get().getStatus() == 3) ) {
                reminderRepository.deleteById(reminder.getId());
                continue;
            }

            PendingItem task = taskOpt.get();
            Optional<PendingUser> userOpt = pendingUserRepository.findById(task.getOwnerId());
            if(userOpt.isEmpty()) {
                reminderRepository.deleteById(reminder.getId());
                continue;
            }

            try {
                emailService.sendTaskReminderEmail(userOpt.get(), task, reminder.getReminderTime());
                reminderRepository.deleteById(reminder.getId());
            } catch(Exception e) {
                System.err.println("Failed to send reminder email for reminder ID " + reminder.getId() + ": " + e.getMessage());
            }
        }
    }

    public void sendTestReminderEmail(Long taskId, Long ownerId) {
        PendingItem task = pendingItemRepository
                .findByIdAndOwnerIdAndDeletedAtIsNull(taskId, ownerId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Task not found or does not belong to the authenticated user."
                ));

        PendingUser user = pendingUserRepository.findById(ownerId)
                .orElseThrow(() -> new ResponseStatusException(
                       HttpStatus.NOT_FOUND,
                       "User not found."
                ));

        emailService.sendTaskReminderEmail(user, task, OffsetDateTime.now());
    }
}
