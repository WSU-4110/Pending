package com.pending.repository;

import com.pending.model.PendingItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface PendingItemRepository extends JpaRepository<PendingItem, Long> {

    List<PendingItem> findByOwnerId(Long ownerID);

    List<PendingItem> findByOwnerIdAndDeletedAtIsNull(Long ownerId);

    Optional<PendingItem> findByIdAndOwnerIdAndDeletedAtIsNull(Long id, Long ownerId);

    boolean existsByIdAndOwnerIdAndDeletedAtIsNull(Long id, Long ownerId);

    boolean existsByIdAndOwnerId(Long id, Long ownerID);

    Optional<PendingItem> findByIdAndOwnerIdAndStatus(Long id, Long ownerId, Integer status);

    Optional<PendingItem> findByIdAndOwnerIdAndResolvedAtIsNotNull(Long id, Long ownerId);

    Optional<PendingItem> findByIdAndOwnerIdAndDeletedAtIsNotNull(Long id, Long ownerId);

    List<PendingItem> findByOwnerIdAndDeletedAtIsNull(Long userId);

    @Modifying
    @Transactional
    @Query("UPDATE PendingItem t SET t.googleCalendarEventId = :eventId WHERE t.id = :taskId")
    void updateGoogleCalendarEventId(@Param("taskId") Long taskId, @Param("eventId") String eventId);

    @Query(value = "SELECT COUNT(*) FROM tasks WHERE deleted_at IS NULL", nativeQuery = true)
    long countTotalActiveTasks();

    @Query(value = """
        SELECT COUNT(*) FROM tasks
        WHERE deleted_at IS NULL AND (status = 3 OR resolved_at IS NOT NULL)
        """, nativeQuery = true)
    long countCompletedActiveTasks();

    @Query(value = """
        SELECT COUNT(*) FROM tasks
        WHERE deleted_at IS NULL AND status <> 3 AND resolved_at IS NULL
        """, nativeQuery = true)
    long countPendingActiveTasks();

    @Query(value = """
        SELECT COALESCE(NULLIF(TRIM(category), ''), 'Other') as cat, COUNT(*)
        FROM tasks
        WHERE deleted_at is NULL
        GROUP BY cat
        ORDER BY COUNT(*) DESC
        """, nativeQuery = true)
    List<Object[]> countActiveTasksByCategory();

    @Query(value = "SELECT COUNT(*) FROM tasks WHERE owner_id = :ownerId AND deleted_at IS NULL", nativeQuery = true)
    long countActiveTasksByOwnerId(@Param("ownerId") Long ownerId);

    @Query(value = """
        SELECT COUNT(*) FROM tasks
        WHERE owner_id = :ownerId AND deleted_at IS NULL AND (status = 3 OR resolved_at IS NOT NULL)
        """, nativeQuery = true)
    long countCompletedTasksByOwnerId(@Param("ownerId") Long ownerId);

    @Query(value = """
        SELECT COUNT(*) FROM tasks
        WHERE owner_id = :ownerId AND deleted_at IS NULL AND status <> 3 AND resolved_at IS NULL
        """, nativeQuery = true)
    long countPendingTasksByOwnerId(@Param("ownerId") Long ownerId);

    @Query("SELECT MAX(t.updatedAt) FROM PendingItem t WHERE t.ownerId = :ownerId")
    OffsetDateTime findLastTaskUpdatedAtByOwnerId(@Param("ownerId") Long ownerId);
}