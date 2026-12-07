package com.pending.service;

import com.pending.model.GoogleCalendarIntegration;
import com.pending.model.PendingItem;
import com.pending.repository.GoogleCalendarIntegrationRepository;
import com.pending.repository.PendingItemRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class GoogleCalendarServiceTest {
    private static final long USER_ID = 12L;
    private static final long TASK_ID = 7L;

    private final GoogleCalendarIntegrationRepository integrations = mock(GoogleCalendarIntegrationRepository.class);
    private final PendingItemRepository items = mock(PendingItemRepository.class);
    private final TokenEncryptionService encryption = mock(TokenEncryptionService.class);
    private final HttpClient httpClient = mock(HttpClient.class);
    private final GoogleCalendarService service = new GoogleCalendarService(
            integrations, items, encryption, new ObjectMapper(), "client", "secret", "redirect");

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "httpClient", httpClient);
        GoogleCalendarIntegration integration = new GoogleCalendarIntegration();
        integration.setCalendarId("primary");
        integration.setAccessTokenEncrypted("encrypted-token");
        integration.setTokenExpiresAt(OffsetDateTime.now().plusHours(1));
        when(integrations.findById(USER_ID)).thenReturn(Optional.of(integration));
        when(encryption.decrypt("encrypted-token")).thenReturn("access-token");
    }

    @Test
    void disconnectDeletesSyncedEventsBeforeClearingIdsAndUnlinking() throws Exception {
        when(items.findByOwnerIdAndDeletedAtIsNull(USER_ID)).thenReturn(List.of(
                task(TASK_ID, "old-event"), task(8L, " "), task(9L, null)));
        HttpResponse<String> deleted = response(204);
        when(httpClient.<String>send(any(), any())).thenReturn(deleted);

        service.disconnectGoogleAccount(USER_ID);

        ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
        InOrder order = inOrder(httpClient, items, integrations);
        order.verify(httpClient).send(request.capture(), any());
        order.verify(items).updateGoogleCalendarEventId(TASK_ID, null);
        order.verify(items).updateGoogleCalendarEventId(8L, null);
        order.verify(integrations).deleteById(USER_ID);
        verify(items, never()).updateGoogleCalendarEventId(9L, null);
        verifyNoMoreInteractions(httpClient);
        assertEquals("DELETE", request.getValue().method());
        assertEquals(URI.create("https://www.googleapis.com/calendar/v3/calendars/primary/events/old-event"),
                request.getValue().uri());
        assertEquals(Optional.of("Bearer access-token"), request.getValue().headers().firstValue("Authorization"));
    }

    @ParameterizedTest
    @ValueSource(ints = {404, 410})
    void disconnectAcceptsEventsAlreadyRemovedFromGoogle(int status) throws Exception {
        when(items.findByOwnerIdAndDeletedAtIsNull(USER_ID)).thenReturn(List.of(task(TASK_ID, "old-event")));
        HttpResponse<String> alreadyDeleted = response(status);
        when(httpClient.<String>send(any(), any())).thenReturn(alreadyDeleted);

        service.disconnectGoogleAccount(USER_ID);

        InOrder order = inOrder(httpClient, items, integrations);
        order.verify(httpClient).send(any(HttpRequest.class), any());
        order.verify(items).updateGoogleCalendarEventId(TASK_ID, null);
        order.verify(integrations).deleteById(USER_ID);
    }

    @Test
    void disconnectKeepsFailedEventAndIntegrationForRetry() throws Exception {
        PendingItem first = task(TASK_ID, "first-event");
        PendingItem second = task(8L, "second-event");
        when(items.findByOwnerIdAndDeletedAtIsNull(USER_ID))
                .thenReturn(List.of(first, second))
                .thenReturn(List.of(task(TASK_ID, null), second));
        HttpResponse<String> deleted = response(204);
        HttpResponse<String> unavailable = response(503);
        when(httpClient.<String>send(any(), any()))
                .thenReturn(deleted)
                .thenReturn(unavailable)
                .thenReturn(deleted);

        assertThrows(IllegalStateException.class, () -> service.disconnectGoogleAccount(USER_ID));

        verify(items).updateGoogleCalendarEventId(TASK_ID, null);
        verify(items, never()).updateGoogleCalendarEventId(8L, null);
        verify(integrations, never()).deleteById(USER_ID);

        service.disconnectGoogleAccount(USER_ID);

        InOrder order = inOrder(httpClient, items, integrations);
        order.verify(httpClient).send(any(HttpRequest.class), any());
        order.verify(items).updateGoogleCalendarEventId(TASK_ID, null);
        order.verify(httpClient).send(any(HttpRequest.class), any());
        order.verify(integrations).findById(USER_ID);
        order.verify(httpClient).send(any(HttpRequest.class), any());
        order.verify(items).updateGoogleCalendarEventId(8L, null);
        order.verify(integrations).deleteById(USER_ID);
    }

    private static PendingItem task(long taskId, String eventId) {
        PendingItem item = new PendingItem();
        item.setId(taskId);
        item.setGoogleCalendarEventId(eventId);
        return item;
    }

    @SuppressWarnings("unchecked")
    private static HttpResponse<String> response(int status) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        return response;
    }
}
