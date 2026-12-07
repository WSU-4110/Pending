package com.pending.service;

import com.pending.dto.AdminLoginRequest;
import com.pending.dto.AdminLoginResponse;
import com.pending.repository.GoogleCalendarIntegrationRepository;
import com.pending.repository.PendingItemRepository;
import com.pending.repository.PendingUserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class AdminAuthenticationTest {
    private final AdminTokenService tokens = new AdminTokenService();
    private final String fixturePassword = UUID.randomUUID().toString();

    @ParameterizedTest
    @CsvSource({"'', configured", "operator, ''", "operator, ' '"})
    void missingCredentialsDisableAdminLogin(String username, String password) {
        AdminService service = service(username, password);
        var exception = assertThrows(ResponseStatusException.class,
                () -> service.login(new AdminLoginRequest("operator", fixturePassword)));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
    }

    @Test
    void validCredentialsIssueATokenOnlyThisServerCanAuthenticate() {
        AdminLoginResponse login = service("operator", fixturePassword)
                .login(new AdminLoginRequest("operator", fixturePassword));

        assertEquals(Optional.of("operator"), tokens.authenticatedUsername(login.token()));
        assertEquals(Optional.empty(), new AdminTokenService().authenticatedUsername(login.token()));
    }

    @Test
    void invalidCredentialsAndInvalidTokensAreRejected() {
        AdminService service = service("operator", fixturePassword);
        var exception = assertThrows(ResponseStatusException.class,
                () -> service.login(new AdminLoginRequest("operator", UUID.randomUUID().toString())));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());
        assertEquals(Optional.empty(), tokens.authenticatedUsername("invalid-token"));
    }

    private AdminService service(String username, String password) {
        return new AdminService(mock(PendingUserRepository.class), mock(PendingItemRepository.class),
                mock(GoogleCalendarIntegrationRepository.class), tokens, username, password);
    }
}
