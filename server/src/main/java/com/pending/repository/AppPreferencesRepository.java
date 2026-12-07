package com.pending.repository;

import com.pending.model.AppPreferences;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AppPreferencesRepository extends JpaRepository<AppPreferences, Long> {
}
