package com.pending.service;

import com.pending.model.PendingItem;
import com.pending.model.PendingUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmailServiceTest {

    @Mock
    private HttpClient mockHttpClient;

    @Mock
    private HttpResponse<String> mockHttpResponse;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private EmailService emailService;

    @BeforeEach
    void setUp() {
        emailService = new EmailService();
        ReflectionTestUtils.setField(emailService, "resendAPIKey", "test-api-key");
        ReflectionTestUtils.setField(emailService, "fromEmail", "noreply@pending.app");
        ReflectionTestUtils.setField(emailService, "httpClient", mockHttpClient);
    }

    @Test
    void sendVerificationEmailSucceedsOn2xxAndEscapesHtml() throws Exception {
        when(mockHttpResponse.statusCode()).thenReturn(200);
        when(mockHttpClient.send(
                any(HttpRequest.class),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        )).thenReturn(mockHttpResponse);

        assertDoesNotThrow(() ->
                emailService.sendVerificationEmail("user@example.com", "<b>Alex</b>", "Doe", "123456")
        );

        ArgumentCaptor<HttpRequest> requestCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(mockHttpClient, times(1)).send(
                requestCaptor.capture(),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        );

        HttpRequest sentRequest = requestCaptor.getValue();
        JsonNode payload = extractPayload(sentRequest);
        String html = payload.get("html").asString();

        assertEquals(URI.create("https://api.resend.com/emails"), sentRequest.uri());
        assertEquals("POST", sentRequest.method());
        assertEquals(Duration.ofSeconds(10), sentRequest.timeout().orElse(null));
        assertEquals("Bearer test-api-key", sentRequest.headers().firstValue("Authorization").orElse(""));
        assertEquals("application/json", sentRequest.headers().firstValue("Content-Type").orElse(""));
        assertEquals("noreply@pending.app", payload.get("from").asString());
        assertEquals("user@example.com", payload.get("to").get(0).asString());
        assertEquals("Your Pending Verification Code: 123456", payload.get("subject").asString());
        assertTrue(html.contains("Hi &lt;b&gt;Alex&lt;/b&gt;,"));
        assertTrue(html.contains("123456"));
    }

    @Test
    void sendVerificationEmailRejectsUnexpected302RedirectWithoutRetrying() throws Exception {
        when(mockHttpResponse.statusCode()).thenReturn(302);
        when(mockHttpResponse.body()).thenReturn("Found");
        when(mockHttpClient.send(
                any(HttpRequest.class),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        )).thenReturn(mockHttpResponse);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> emailService.sendVerificationEmail("user@example.com", "Alex", "Doe", "123456")
        );

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
        assertNotNull(exception.getReason());
        assertTrue(exception.getReason().contains("302"));
        verify(mockHttpClient, times(1)).send(
                any(HttpRequest.class),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        );
    }

    @Test
    void sendVerificationEmailRejectsUnexpected301RedirectWithoutRetrying() throws Exception {
        when(mockHttpResponse.statusCode()).thenReturn(301);
        when(mockHttpResponse.body()).thenReturn("Moved Permanently");
        when(mockHttpClient.send(
                any(HttpRequest.class),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        )).thenReturn(mockHttpResponse);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> emailService.sendVerificationEmail("user@example.com", "Alex", "Doe", "123456")
        );

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
        assertNotNull(exception.getReason());
        assertTrue(exception.getReason().contains("301"));
        verify(mockHttpClient, times(1)).send(
                any(HttpRequest.class),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        );
    }

    @Test
    void sendVerificationEmailDoesNotRetryClient400Errors() throws Exception {
        when(mockHttpResponse.statusCode()).thenReturn(400);
        when(mockHttpResponse.body()).thenReturn("{\"message\":\"Invalid recipient\"}");
        when(mockHttpClient.send(
                any(HttpRequest.class),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        )).thenReturn(mockHttpResponse);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> emailService.sendVerificationEmail("bad-email", "Alex", "Doe", "123456")
        );

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
        assertNotNull(exception.getReason());
        assertTrue(exception.getReason().contains("400"));
        verify(mockHttpClient, times(1)).send(
                any(HttpRequest.class),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        );
    }

    @Test
    void sendVerificationEmailRetriesTransient5xxAndSucceeds() throws Exception {
        when(mockHttpResponse.statusCode()).thenReturn(503, 200);
        when(mockHttpClient.send(
                any(HttpRequest.class),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        )).thenReturn(mockHttpResponse);

        assertDoesNotThrow(() ->
                emailService.sendVerificationEmail("user@example.com", "Alex", "Doe", "123456")
        );

        verify(mockHttpClient, times(2)).send(
                any(HttpRequest.class),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        );
    }

    @Test
    void sendTaskReminderEmailEscapesNotesAndPreservesLineBreaks() throws Exception {
        when(mockHttpResponse.statusCode()).thenReturn(200);
        when(mockHttpClient.send(
                any(HttpRequest.class),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        )).thenReturn(mockHttpResponse);

        PendingUser user = new PendingUser(
                "user@example.com", "hashed", "Alex", "Doe", OffsetDateTime.now(), OffsetDateTime.now()
        );
        PendingItem task = new PendingItem();
        task.setTitle("Review <Contract> & Terms");
        task.setWaitingOn("Legal & Finance");
        task.setStartDate(LocalDate.now().minusDays(3));
        task.setExpectedResponseDate(LocalDate.now().minusDays(1));
        task.setStatus(1);
        task.setPriority(2);
        task.setNotes("Line 1 <script>\nLine 2 & details");

        OffsetDateTime reminderTime = OffsetDateTime.of(2026, 12, 8, 15, 30, 0, 0, ZoneOffset.UTC);

        assertDoesNotThrow(() -> emailService.sendTaskReminderEmail(user, task, reminderTime));

        ArgumentCaptor<HttpRequest> requestCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(mockHttpClient, times(1)).send(
                requestCaptor.capture(),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        );

        JsonNode payload = extractPayload(requestCaptor.getValue());
        String html = payload.get("html").asString();

        assertEquals("[Overdue] Reminder: Review <Contract> & Terms", payload.get("subject").asString());
        assertTrue(html.contains("OVERDUE"));
        assertTrue(html.contains("Review &lt;Contract&gt; &amp; Terms"));
        assertTrue(html.contains("Legal &amp; Finance"));
        assertTrue(html.contains("Line 1 &lt;script&gt;<br>Line 2 &amp; details"));
    }

    private JsonNode extractPayload(HttpRequest request) throws Exception {
        HttpRequest.BodyPublisher bodyPublisher = request.bodyPublisher().orElseThrow();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        CompletableFuture<Void> done = new CompletableFuture<>();
        bodyPublisher.subscribe(new Flow.Subscriber<>() {
            @Override
            public void onSubscribe(Flow.Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(ByteBuffer item) {
                byte[] bytes = new byte[item.remaining()];
                item.get(bytes);
                baos.writeBytes(bytes);
            }

            @Override
            public void onError(Throwable throwable) {
                done.completeExceptionally(throwable);
            }

            @Override
            public void onComplete() {
                done.complete(null);
            }
        });
        done.join();
        return objectMapper.readTree(baos.toString(StandardCharsets.UTF_8));
    }
}