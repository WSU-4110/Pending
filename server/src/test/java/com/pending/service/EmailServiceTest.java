package com.pending.service;

import com.pending.model.PendingItem;
import com.pending.model.PendingUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.core.type.TypeReference;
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
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Timeout(5)
@ExtendWith(MockitoExtension.class)
public class EmailServiceTest {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("MMM d, yyyy");
    private static final DateTimeFormatter REMINDER_TIME_FORMAT = DateTimeFormatter.ofPattern("MMM d, yyyy 'at' h:mm a 'UTC'");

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

    // Test 6: EmailService.sendVerificationEmail()
    @Test
    @DisplayName("sendVerificationEmail: sends POST request with HTML code payload on 200 OK and throws 500 on >= 400 status")
    void testSendVerificationEmail() throws Exception {
        System.out.println("Starting valid equivalence partition");
        // Valid equivalence partition: Resend API returns 200 OK
        when(mockHttpResponse.statusCode()).thenReturn(200);
        when(mockHttpClient.send(
                any(HttpRequest.class),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        )).thenReturn(mockHttpResponse);

        assertDoesNotThrow(
                () -> emailService.sendVerificationEmail("mahdi@example.com", "Mahdi", "Ballout", "123456")
        );

        ArgumentCaptor<HttpRequest> requestCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(mockHttpClient).send(
                requestCaptor.capture(),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        );
        HttpRequest sentRequest = requestCaptor.getValue();
        Map<String, Object> payload = extractRequestPayload(sentRequest);
        String html = (String) payload.get("html");

        assertAll("Outgoing Resend verification HTTP request and payload",
                () -> assertEquals(URI.create("https://api.resend.com/emails"), sentRequest.uri()),
                () -> assertEquals("POST", sentRequest.method()),
                () -> assertEquals("Bearer test-api-key", sentRequest.headers().firstValue("Authorization").orElse("")),
                () -> assertEquals("application/json", sentRequest.headers().firstValue("Content-Type").orElse("")),
                () -> assertEquals("noreply@pending.app", payload.get("from")),
                () -> assertEquals(List.of("mahdi@example.com"), payload.get("to")),
                () -> assertEquals("Your Pending Verification Code: 123456", payload.get("subject")),
                () -> assertNotNull(html),
                () -> assertTrue(html.contains("Pending")),
                () -> assertTrue(html.contains("Hi Mahdi,")),
                () -> assertTrue(html.contains("123456")),
                () -> assertTrue(html.contains("This code will expire in 15 minutes."))
        );

        System.out.println("Completed valid equivalence partition");

        System.out.println("Starting invalid equivalence partition 1 (400 boundary)");
        // Invalid equivalence partition 1: 400 lower boundary triggers 500 ResponseStatusException
        when(mockHttpResponse.statusCode()).thenReturn(400);
        when(mockHttpResponse.body()).thenReturn("{\"message\":\"Invalid recipient\"}");

        ResponseStatusException badRequestEx = assertThrows(
                ResponseStatusException.class,
                () -> emailService.sendVerificationEmail("bad-email", "John", "Smith", "123456")
        );
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, badRequestEx.getStatusCode());
        assertNotNull(badRequestEx.getReason());
        assertTrue(badRequestEx.getReason().contains("Failed to send verification email via Resend"));
        assertTrue(badRequestEx.getReason().contains("Invalid recipient"));
        System.out.println("Completed invalid equivalence partition 1");

        System.out.println("Starting invalid equivalence partition 2 (500 server error)");
        // Invalid equivalence partition 2: 5xx upstream failure also triggers 500 ResponseStatusException
        when(mockHttpResponse.statusCode()).thenReturn(500);
        when(mockHttpResponse.body()).thenReturn("{\"message\":\"Internal Resend error\"}");

        ResponseStatusException serverErrorEx = assertThrows(
                ResponseStatusException.class,
                () -> emailService.sendVerificationEmail("mahdi@example.com", "Mahdi", "Ballout", "123456")
        );
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, serverErrorEx.getStatusCode());
        assertNotNull(serverErrorEx.getReason());
        assertTrue(serverErrorEx.getReason().contains("Failed to send verification email via Resend"));
        assertTrue(serverErrorEx.getReason().contains("Internal Resend error"));
        System.out.println("Completed invalid equivalence partition 2");
    }

    // Test 7: EmailService.sendTaskReminderEmail()
    @Test
    @DisplayName("sendTaskReminderEmail: sends formatted upcoming/overdue task reminders and throws 500 on >= 400 status")
    void testSendTaskReminderEmail() throws Exception {
        System.out.println("Starting valid equivalence partition 1 (upcoming task)");
        when(mockHttpResponse.statusCode()).thenReturn(200);
        when(mockHttpClient.send(
                any(HttpRequest.class),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        )).thenReturn(mockHttpResponse);

        PendingUser user = new PendingUser(
                "mahdi@example.com", "hashed", "Mahdi", "Ballout", OffsetDateTime.now(), OffsetDateTime.now()
        );
        LocalDate startDate = LocalDate.now().minusDays(2);
        LocalDate expectedDate = LocalDate.now().plusDays(3);

        PendingItem upcomingTask = new PendingItem();
        upcomingTask.setTitle("Follow up on internship");
        upcomingTask.setWaitingOn("Recruiter");
        upcomingTask.setStartDate(startDate);
        upcomingTask.setExpectedResponseDate(expectedDate);
        upcomingTask.setStatus(1);
        upcomingTask.setPriority(2);
        upcomingTask.setNotes("Sent thank-you email.");

        OffsetDateTime reminderTime = OffsetDateTime.of(2026, 12, 1, 15, 30, 0, 0, ZoneOffset.UTC);

        assertDoesNotThrow(() -> emailService.sendTaskReminderEmail(user, upcomingTask, reminderTime));

        ArgumentCaptor<HttpRequest> requestCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(mockHttpClient, times(1)).send(
                requestCaptor.capture(),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        );
        Map<String, Object> upcomingPayload = extractRequestPayload(requestCaptor.getValue());
        String upcomingHtml = (String) upcomingPayload.get("html");

        assertAll("Upcoming task reminder payload",
                () -> assertEquals("noreply@pending.app", upcomingPayload.get("from")),
                () -> assertEquals(List.of("mahdi@example.com"), upcomingPayload.get("to")),
                () -> assertEquals("Reminder: Follow up on internship", upcomingPayload.get("subject")),
                () -> assertNotNull(upcomingHtml),
                () -> assertTrue(upcomingHtml.contains("Hi Mahdi,")),
                () -> assertTrue(upcomingHtml.contains("Follow up on internship")),
                () -> assertTrue(upcomingHtml.contains("Recruiter")),
                () -> assertTrue(upcomingHtml.contains(startDate.format(DATE_FORMAT))),
                () -> assertTrue(upcomingHtml.contains(expectedDate.format(DATE_FORMAT))),
                () -> assertTrue(upcomingHtml.contains(reminderTime.format(REMINDER_TIME_FORMAT))),
                () -> assertTrue(upcomingHtml.contains("In Progress")),
                () -> assertTrue(upcomingHtml.contains("High")),
                () -> assertTrue(upcomingHtml.contains("Sent thank-you email.")),
                () -> assertFalse(upcomingHtml.contains("OVERDUE"))
        );
        System.out.println("Completed valid equivalence partition 1");

        System.out.println("Starting valid equivalence partition 2 (overdue task with HTML escaping)");
        LocalDate overdueExpectedDate = LocalDate.now().minusDays(2);

        PendingItem overdueTask = new PendingItem();
        overdueTask.setTitle("Review <Contract> & Terms");
        overdueTask.setWaitingOn("Legal & Finance");
        overdueTask.setExpectedResponseDate(overdueExpectedDate);
        overdueTask.setStatus(0);
        overdueTask.setPriority(1);
        overdueTask.setNotes(null);

        assertDoesNotThrow(() -> emailService.sendTaskReminderEmail(user, overdueTask, null));

        verify(mockHttpClient, times(2)).send(
                requestCaptor.capture(),
                ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()
        );
        Map<String, Object> overduePayload = extractRequestPayload(requestCaptor.getValue());
        String overdueHtml = (String) overduePayload.get("html");

        assertAll("Overdue task reminder payload",
                () -> assertEquals("[Overdue] Reminder: Review <Contract> & Terms", overduePayload.get("subject")),
                () -> assertNotNull(overdueHtml),
                () -> assertTrue(overdueHtml.contains("OVERDUE")),
                () -> assertTrue(overdueHtml.contains("Review &lt;Contract&gt; &amp; Terms")),
                () -> assertTrue(overdueHtml.contains("Legal &amp; Finance")),
                () -> assertTrue(overdueHtml.contains("Not set")),
                () -> assertTrue(overdueHtml.contains(overdueExpectedDate.format(DATE_FORMAT))),
                () -> assertTrue(overdueHtml.contains("Immediate Reminder")),
                () -> assertTrue(overdueHtml.contains("No additional notes."))
        );
        System.out.println("Completed valid equivalence partition 2");

        System.out.println("Starting invalid equivalence partition 1 (400 boundary)");
        when(mockHttpResponse.statusCode()).thenReturn(400);
        when(mockHttpResponse.body()).thenReturn("{\"message\":\"Invalid recipient\"}");

        ResponseStatusException badRequestEx = assertThrows(
                ResponseStatusException.class,
                () -> emailService.sendTaskReminderEmail(user, upcomingTask, reminderTime)
        );
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, badRequestEx.getStatusCode());
        assertNotNull(badRequestEx.getReason());
        assertTrue(badRequestEx.getReason().contains("Failed to send verification email via Resend"));
        assertTrue(badRequestEx.getReason().contains("Invalid recipient"));
        System.out.println("Completed invalid equivalence partition 1");

        System.out.println("Starting invalid equivalence partition 2 (500 server error)");
        when(mockHttpResponse.statusCode()).thenReturn(500);
        when(mockHttpResponse.body()).thenReturn("{\"message\":\"Upstream failure\"}");

        ResponseStatusException serverErrorEx = assertThrows(
                ResponseStatusException.class,
                () -> emailService.sendTaskReminderEmail(user, upcomingTask, reminderTime)
        );
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, serverErrorEx.getStatusCode());
        assertNotNull(serverErrorEx.getReason());
        assertTrue(serverErrorEx.getReason().contains("Failed to send verification email via Resend"));
        assertTrue(serverErrorEx.getReason().contains("Upstream failure"));
        System.out.println("Completed invalid equivalence partition 2");
    }

    private Map<String, Object> extractRequestPayload(HttpRequest request) throws Exception {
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
        return objectMapper.readValue(baos.toString(StandardCharsets.UTF_8), new TypeReference<>() {});
    }
}