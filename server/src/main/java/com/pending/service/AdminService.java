package com.pending.service;

import com.pending.dto.AdminDashboardResponse;
import com.pending.dto.AdminLoginRequest;
import com.pending.dto.AdminLoginResponse;
import com.pending.dto.AdminUserResponse;
import com.pending.model.GoogleCalendarIntegration;
import com.pending.model.PendingUser;
import com.pending.repository.GoogleCalendarIntegrationRepository;
import com.pending.repository.PendingItemRepository;
import com.pending.repository.PendingUserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.lang.management.ManagementFactory;
import java.lang.management.RuntimeMXBean;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class AdminService {

    private final PendingUserRepository userRepository;
    private final PendingItemRepository itemRepository;
    private final GoogleCalendarIntegrationRepository calendarRepository;
    private final AdminTokenService adminTokenService;
    private final String adminUsername;
    private final String adminPassword;

    public AdminService(PendingUserRepository userRepository,
                        PendingItemRepository itemRepository,
                        GoogleCalendarIntegrationRepository calendarRepository,
                        AdminTokenService adminTokenService,
                        @Value("${admin.username:}") String adminUsername,
                        @Value("${admin.password:}") String adminPassword) {
        this.userRepository = userRepository;
        this.itemRepository = itemRepository;
        this.calendarRepository = calendarRepository;
        this.adminTokenService = adminTokenService;
        this.adminUsername = adminUsername.strip();
        this.adminPassword = adminPassword;
    }

    public AdminLoginResponse login(AdminLoginRequest request) {
        if (adminUsername.isEmpty() || adminPassword.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Admin sign-in is disabled.");
        }
        boolean userMatch = constantTimeEquals(adminUsername, request.username().trim());
        boolean passMatch = constantTimeEquals(adminPassword, request.password());

        if (!userMatch || !passMatch) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid admin credentials.");
        }

        String token = adminTokenService.generateAdminToken(adminUsername);
        return new AdminLoginResponse(token, adminUsername);
    }

    public AdminDashboardResponse getDashboardStats() {
        long totalUsers = userRepository.countTotalUsers();
        long verifiedUsers = userRepository.countVerifiedUsers();
        long softDeletedUsers = userRepository.countSoftDeletedUsers();

        long totalTasks = itemRepository.countTotalActiveTasks();
        long pendingTasks = itemRepository.countPendingActiveTasks();
        long completedTasks = itemRepository.countCompletedActiveTasks();

        Double pendingToCompletedRatio = completedTasks > 0
                ? round2((double) pendingTasks / completedTasks)
                : null;
        double pendingPct = totalTasks > 0 ? round2((pendingTasks * 100.0) / totalTasks) : 0.0;
        double completedPct = totalTasks > 0 ? round2((completedTasks * 100.0) / totalTasks) : 0.0;

        RuntimeMXBean runtime = ManagementFactory.getRuntimeMXBean();
        long uptimeMillis = runtime.getUptime();
        Instant startedAt = Instant.ofEpochMilli(runtime.getStartTime());

        List<Object[]> rawCategories = itemRepository.countActiveTasksByCategory();
        List<AdminDashboardResponse.CategoryStat> categories = new ArrayList<>();
        for (Object[] row : rawCategories) {
            String categoryName = String.valueOf(row[0]);
            long count = ((Number) row[1]).longValue();
            double pct = totalTasks > 0 ? round2((count * 100.0) / totalTasks) : 0.0;
            categories.add(new AdminDashboardResponse.CategoryStat(categoryName, count, pct));
        }

        return new AdminDashboardResponse(
                totalUsers,
                verifiedUsers,
                softDeletedUsers,
                totalTasks,
                pendingTasks,
                completedTasks,
                pendingToCompletedRatio,
                pendingPct,
                completedPct,
                uptimeMillis,
                formatUptime(uptimeMillis),
                startedAt,
                categories
        );
    }

    public AdminUserResponse findUserByEmail(String email) {
        if (email == null || email.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email query parameter is required.");
        }

        PendingUser user = userRepository.findByEmailIgnoreCase(email.trim())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "No user found with email: " + email.trim()
                ));

        return buildUserResponse(user);
    }

    @Transactional
    public AdminUserResponse softDeleteUser(Long userId) {
        PendingUser user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found."));

        if (user.getDeletedAt() == null) {
            user.setDeletedAt(OffsetDateTime.now());
            user = userRepository.save(user);
        }

        return buildUserResponse(user);
    }

    @Transactional
    public AdminUserResponse reactivateUser(Long userId) {
        PendingUser user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found."));

        if (user.getDeletedAt() != null) {
            user.setDeletedAt(null);
            user = userRepository.save(user);
        }

        return buildUserResponse(user);
    }

    private AdminUserResponse buildUserResponse(PendingUser user) {
        Long userId = user.getId();
        long totalTasks = itemRepository.countActiveTasksByOwnerId(userId);
        long completedTasks = itemRepository.countCompletedTasksByOwnerId(userId);
        long pendingTasks = itemRepository.countPendingTasksByOwnerId(userId);

        Double completedToPendingRatio = pendingTasks > 0
                ? round2((double) completedTasks / pendingTasks)
                : null;
        double completedPct = totalTasks > 0 ? round2((completedTasks * 100.0) / totalTasks) : 0.0;
        double pendingPct = totalTasks > 0 ? round2((pendingTasks * 100.0) / totalTasks) : 0.0;

        OffsetDateTime lastUpdated = itemRepository.findLastTaskUpdatedAtByOwnerId(userId);
        Optional<GoogleCalendarIntegration> calendarOpt = calendarRepository.findById(userId);

        boolean googleConnected = calendarOpt.isPresent();
        String googleEmail = calendarOpt.map(GoogleCalendarIntegration::getGoogleEmail).orElse(null);
        boolean googleSyncEnabled = calendarOpt.map(GoogleCalendarIntegration::isSyncEnabled).orElse(false);

        return new AdminUserResponse(
                user.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                user.isVerified(),
                user.getCreatedAt(),
                user.getDeletedAt() != null,
                user.getDeletedAt(),
                totalTasks,
                completedTasks,
                pendingTasks,
                completedToPendingRatio,
                completedPct,
                pendingPct,
                lastUpdated,
                googleConnected,
                googleEmail,
                googleSyncEnabled
        );
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8)
        );
    }

    private static String formatUptime(long millis) {
        long totalSeconds = millis / 1000;
        long days = totalSeconds / 86400;
        long hours = (totalSeconds % 86400) / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        return String.format("%dd %dh %dm %ds", days, hours, minutes, seconds);
    }
}
