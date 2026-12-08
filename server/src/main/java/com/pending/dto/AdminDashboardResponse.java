package com.pending.dto;

import com.pending.model.TaskCategory;

import java.time.Instant;
import java.util.List;

public record AdminDashboardResponse(
        long totalUsers,
        long verifiedUsers,
        long softDeletedUsers,
        long totalTasks,
        long pendingTasks,
        long completedTasks,
        Double pendingToCompletedRatio,
        double pendingPercentage,
        double completedPercentage,
        long uptimeMillis,
        String uptimeFormatted,
        Instant serverStartedAt,
        List<CategoryStat> categoryBreakdown
) {

    public record CategoryStat(
            String category,
            long count,
            double percentage
    ) {}
}
