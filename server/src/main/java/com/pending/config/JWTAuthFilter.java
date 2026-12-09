package com.pending.config;

import com.pending.repository.PendingUserRepository;
import com.pending.service.JWTService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.util.Collections;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class JWTAuthFilter extends OncePerRequestFilter {

    private static final long CACHE_TTL_MS = 30_000L;

    private record CacheEntry(boolean active, long expiresAt) {}

    private final JWTService jwtService;
    private final PendingUserRepository userRepository;
    private final Clock clock;
    private final long cacheTtlMs;

    private ConcurrentHashMap<Long, CacheEntry> userStatusCache = new ConcurrentHashMap<>();
    private final AtomicLong evictionEpoch = new AtomicLong(0);

    @Autowired
    public JWTAuthFilter(JWTService jwtService, PendingUserRepository userRepository) {
        this(jwtService, userRepository, Clock.systemUTC(), CACHE_TTL_MS);
    }

    // Package-private constructor for deterministic testing
    JWTAuthFilter(JWTService jwtService, PendingUserRepository userRepository, Clock clock, long cacheTtlMs) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.clock = clock;
        this.cacheTtlMs = cacheTtlMs;
    }

    public void evictUser(Long userId) {
        if (userId == null) {
            return;
        }
        userStatusCache.compute(userId, (id, existing) -> {
            evictionEpoch.incrementAndGet();
            return new CacheEntry(false, clock.millis() + cacheTtlMs);
        });
    }

    @Scheduled(fixedRate = CACHE_TTL_MS)
    public void evictExpiredEntries() {
        long now = clock.millis();
        userStatusCache.entrySet().removeIf(entry -> entry.getValue().expiresAt() <= now);
    }

    public int getCacheSize() {
        return userStatusCache.size();
    }

    private boolean isActiveUser(Long userId) {
        long now = clock.millis();
        CacheEntry cached = userStatusCache.get(userId);
        if (cached != null && cached.expiresAt() > now) {
            return cached.active();
        }

        long epochBeforeQuery = evictionEpoch.get();
        boolean active = userRepository.existsByIdAndDeletedAtIsNull(userId);

        if (!active) {
            userStatusCache.remove(userId);
            return false;
        }

        final boolean[] allowed = {false};
        userStatusCache.compute(userId, (id, existing) -> {
            long currentNow = clock.millis();
            if(existing != null && !existing.active() && existing.expiresAt() > currentNow) {
                return existing;
            }

            if(evictionEpoch.get() != epochBeforeQuery) {
                allowed[0] = userRepository.existsByIdAndDeletedAtIsNull(userId);
                return existing;
            }

            allowed[0] = true;
            return new CacheEntry(true, currentNow + cacheTtlMs);
        });

        return allowed[0];
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");

        if(authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = authHeader.substring(7);

        if(jwtService.isValidToken(token)) {
            Long userId = jwtService.extractUserId(token);

            if(userId != null
                    && SecurityContextHolder.getContext().getAuthentication() == null
                    && isActiveUser(userId)) {

                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(
                                userId,
                                token,
                                Collections.emptyList()
                        );

                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }

        filterChain.doFilter(request, response);
    }

}
