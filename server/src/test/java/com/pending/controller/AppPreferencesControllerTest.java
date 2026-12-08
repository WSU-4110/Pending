package com.pending.controller;

import com.pending.model.AppPreferences;
import com.pending.repository.AppPreferencesRepository;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Optional;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

public class AppPreferencesControllerTest {

    @Test
    void getAppPreferencesRecoversCleanlyUnderConcurrentFirstTimeRequests() throws Exception {
        AppPreferencesRepository repository = mock(AppPreferencesRepository.class);
        AppPreferencesController controller = new AppPreferencesController(repository);

        Long userId = 15L;
        ConcurrentHashMap<Long, AppPreferences> table = new ConcurrentHashMap<>();
        CountDownLatch bothSawEmpty = new CountDownLatch(2);
        AtomicInteger integrityErrorsTriggered = new AtomicInteger(0);

        when(repository.findById(userId)).thenAnswer(invocation -> {
            AppPreferences existing = table.get(userId);
            if (existing == null) {
                // Force both threads to miss the initial lookup before either inserts
                bothSawEmpty.countDown();
                assertTrue(bothSawEmpty.await(5, TimeUnit.SECONDS));
            }
            return Optional.ofNullable(table.get(userId));
        });

        when(repository.save(any(AppPreferences.class))).thenAnswer(invocation -> {
            AppPreferences candidate = invocation.getArgument(0);
            AppPreferences prior = table.putIfAbsent(candidate.getUserId(), candidate);
            if (prior != null) {
                integrityErrorsTriggered.incrementAndGet();
                throw new DataIntegrityViolationException("Duplicate primary key for user_id=" + candidate.getUserId());
            }
            return candidate;
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<ResponseEntity<AppPreferences>> req1 = pool.submit(() -> controller.getAppPreferences(userId));
            Future<ResponseEntity<AppPreferences>> req2 = pool.submit(() -> controller.getAppPreferences(userId));

            ResponseEntity<AppPreferences> res1 = req1.get(5, TimeUnit.SECONDS);
            ResponseEntity<AppPreferences> res2 = req2.get(5, TimeUnit.SECONDS);

            assertEquals(HttpStatus.OK, res1.getStatusCode());
            assertEquals(HttpStatus.OK, res2.getStatusCode());
            assertNotNull(res1.getBody());
            assertNotNull(res2.getBody());
            assertEquals(userId, res1.getBody().getUserId());
            assertEquals(userId, res2.getBody().getUserId());
            assertEquals(1, integrityErrorsTriggered.get(), "Exactly one thread should hit and recover from the constraint conflict");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void getAppPreferencesReturnsUnauthorizedWhenUserIdIsNull() {
        AppPreferencesRepository repository = mock(AppPreferencesRepository.class);
        AppPreferencesController controller = new AppPreferencesController(repository);

        ResponseEntity<AppPreferences> response = controller.getAppPreferences(null);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verifyNoInteractions(repository);
    }

}
