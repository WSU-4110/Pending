package com.pending.config;

import com.pending.repository.PendingUserRepository;
import com.pending.service.JWTService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

public class JWTAuthFilterTest {

    private static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant initial) {
            this.current = initial;
        }

        void advanceMillis(long millis) {
            this.current = this.current.plusMillis(millis);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }

    @AfterEach
    public void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    public void evictExpiredEntriesRemovesUnusedExpiredUsersFromMemory() throws ServletException, IOException {
        JWTService jwtService = mock(JWTService.class);
        PendingUserRepository userRepository = mock(PendingUserRepository.class);
        MutableClock clock = new MutableClock(Instant.parse("2026-12-08T12:00:00Z"));
        JWTAuthFilter filter = new JWTAuthFilter(jwtService, userRepository, clock, 30_000L);

        when(jwtService.isValidToken("token-1")).thenReturn(true);
        when(jwtService.extractUserId("token-1")).thenReturn(1L);
        when(jwtService.isValidToken("token-2")).thenReturn(true);
        when(jwtService.extractUserId("token-2")).thenReturn(2L);
        when(userRepository.existsByIdAndDeletedAtIsNull(1L)).thenReturn(true);
        when(userRepository.existsByIdAndDeletedAtIsNull(2L)).thenReturn(true);

        // User 1 authenticates at t=0
        MockHttpServletRequest req1 = new MockHttpServletRequest();
        req1.addHeader("Authorization", "Bearer token-1");
        filter.doFilter(req1, new MockHttpServletResponse(), (req, res) -> {});
        SecurityContextHolder.clearContext();

        // User 2 authenticates at t=20s
        clock.advanceMillis(20_000L);
        MockHttpServletRequest req2 = new MockHttpServletRequest();
        req2.addHeader("Authorization", "Bearer token-2");
        filter.doFilter(req2, new MockHttpServletResponse(), (req, res) -> {});
        SecurityContextHolder.clearContext();

        assertEquals(2, filter.getCacheSize());

        // Advance to t=35s: User 1 is expired, User 2 is still valid
        clock.advanceMillis(15_000L);
        filter.evictExpiredEntries();
        assertEquals(1, filter.getCacheSize());

        // Advance to t=55s: User 2 is also expired
        clock.advanceMillis(20_000L);
        filter.evictExpiredEntries();
        assertEquals(0, filter.getCacheSize());
    }

    @Test
    public void concurrentAuthenticationAndAccountDeletionCannotRestoreAccess() throws Exception {
        JWTService jwtService = mock(JWTService.class);
        PendingUserRepository userRepository = mock(PendingUserRepository.class);
        MutableClock clock = new MutableClock(Instant.parse("2026-12-08T12:00:00Z"));
        JWTAuthFilter filter = new JWTAuthFilter(jwtService, userRepository, clock, 30_000L);

        when(jwtService.isValidToken("user-token")).thenReturn(true);
        when(jwtService.extractUserId("user-token")).thenReturn(42L);

        CountDownLatch dbQueryStarted = new CountDownLatch(1);
        CountDownLatch deletionCompleted = new CountDownLatch(1);

        // First DB check simulates a stale read that began just before account deletion committed
        when(userRepository.existsByIdAndDeletedAtIsNull(42L))
                .thenAnswer(invocation -> {
                    dbQueryStarted.countDown();
                    assertTrue(deletionCompleted.await(5, TimeUnit.SECONDS));
                    return true;
                })
                .thenReturn(false);

        AtomicReference<Authentication> concurrentAuth = new AtomicReference<>();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> authFuture = executor.submit(() -> {
                try {
                    MockHttpServletRequest request = new MockHttpServletRequest();
                    request.addHeader("Authorization", "Bearer user-token");
                    FilterChain chain = (req, res) ->
                            concurrentAuth.set(SecurityContextHolder.getContext().getAuthentication());
                    filter.doFilter(request, new MockHttpServletResponse(), chain);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    SecurityContextHolder.clearContext();
                }
            });

            // Wait until the auth thread is inside the DB check, then evict as during deleteAccount()
            assertTrue(dbQueryStarted.await(5, TimeUnit.SECONDS));
            filter.evictUser(42L);
            deletionCompleted.countDown();

            authFuture.get(5, TimeUnit.SECONDS);
            assertNull(concurrentAuth.get(), "In-flight auth request must not authenticate a deleted user");

            // A subsequent request must also remain unauthenticated (cache was not repopulated with active=true)
            AtomicReference<Authentication> followUpAuth = new AtomicReference<>();
            MockHttpServletRequest followUpRequest = new MockHttpServletRequest();
            followUpRequest.addHeader("Authorization", "Bearer user-token");
            filter.doFilter(
                    followUpRequest,
                    new MockHttpServletResponse(),
                    (req, res) -> followUpAuth.set(SecurityContextHolder.getContext().getAuthentication())
            );

            assertNull(followUpAuth.get(), "Subsequent request after deletion must not be authenticated from cache");
        } finally {
            executor.shutdownNow();
        }
    }
}
