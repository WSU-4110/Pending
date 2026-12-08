package com.pending.repository;

import com.pending.model.PendingUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PendingUserRepository extends JpaRepository<PendingUser, Long> {
    Optional<PendingUser> findByEmail(String email);
    boolean existsByEmail(String email);

    Optional<PendingUser> findByIdAndDeletedAtIsNull(Long id);
    Optional<PendingUser> findByEmailAndDeletedAtIsNull(String email);

    boolean existsByIdAndDeletedAtIsNull(Long id);

    Optional<PendingUser> findByEmailIgnoreCase(String email);

    @Query(value = "SELECT COUNT(*) FROM pending_users", nativeQuery = true)
    long countTotalUsers();

    @Query(value = "SELECT COUNT(*) FROM pending_users WHERE verified = true", nativeQuery = true)
    long countVerifiedUsers();

    @Query(value = "SELECT COUNT(*) FROM pending_users WHERE deleted_at IS NOT NULL", nativeQuery = true)
    long countSoftDeletedUsers();
}
