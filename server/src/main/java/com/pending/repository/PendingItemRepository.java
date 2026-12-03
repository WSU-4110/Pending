package com.pending.repository;

import com.pending.model.PendingItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface PendingItemRepository extends JpaRepository<PendingItem, Long> {

    List<PendingItem> findByOwnerId(Long ownerID);

    Optional<PendingItem> findByIdAndOwnerIdAndDeletedAtIsNull(Long id, Long ownerID);

    boolean existsByIdAndOwnerId(Long id, Long ownerID);

    Optional<PendingItem> findByIdAndOwnerIdAndStatus(Long id, Long ownerId, Integer status);

    Optional<PendingItem> findByIdAndOwnerIdAndResolvedAtIsNotNull(Long id, Long ownerId);

    Optional<PendingItem> findByIdAndOwnerIdAndDeletedAtIsNotNull(Long id, Long ownerId);

    List<PendingItem> findByOwnerIdAndDeletedAtIsNull(Long userId);

    @Modifying
    @Transactional
    @Query("UPDATE PendingItem t SET t.googleCalendarEventId = :eventId WHERE t.id = :taskId")
    void updateGoogleCalendarEventId(@Param("taskId") Long taskId, @Param("eventId") String eventId);
}