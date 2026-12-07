package com.pending.config;

import com.pending.repository.PendingUserRepository;
import com.pending.service.JWTService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class JWTAuthFilter extends OncePerRequestFilter {

    private static final long CACHE_TTL_MS = 30_000L;
    private ConcurrentHashMap<Long, Long> activeUserCache = new ConcurrentHashMap<>();
    private final JWTService jwtService;
    private final PendingUserRepository userRepository;

    public JWTAuthFilter(JWTService jwtService, PendingUserRepository userRepository) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
    }

    public void evictUser(Long userId) {
        if (userId != null) {
            activeUserCache.remove(userId);
        }
    }

    private boolean isActiveUser(Long userId) {
        long now = System.currentTimeMillis();
        Long expiresAt = activeUserCache.get(userId);
        if (expiresAt != null && expiresAt > now) {
            return true;
        }

        boolean active = userRepository.existsByIdAndDeletedAtIsNull(userId);
        if (active) {
            activeUserCache.put(userId, now + CACHE_TTL_MS);
        } else {
            activeUserCache.remove(userId);
        }

        return active;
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
