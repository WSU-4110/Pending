package com.pending.dto;

import java.time.OffsetDateTime;

public record AdminUserResponse(
        Long id,
        String email,
        String firstName,
        String lastName,
        boolean verified,
        OffsetDateTime createdAt,
        boolean deleted,
        OffsetDateTime deletedAt,
        long totalTaskCount,
        long completedTaskCount,
        long pendingTaskCount,
        Double completedToPendingRatio,
        double completedPercentage,
        double pendingPercentage,
        OffsetDateTime lastTaskUpdatedAt,
        boolean googleCalendarConnected,
        String googleCalendarEmail,
        boolean googleCalendarSyncEnabled
) { }
