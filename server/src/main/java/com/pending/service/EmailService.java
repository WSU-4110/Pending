package com.pending.service;

import com.pending.model.PendingItem;
import com.pending.model.PendingUser;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class EmailService {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("MMM d, yyyy");
    private static final DateTimeFormatter REMINDER_TIME_FORMAT = DateTimeFormatter.ofPattern("MMM d, yyyy 'at' h:mm a 'UTC'");

    @Value("${resend.api.key}")
    private String resendAPIKey;

    @Value("${resend.from.email}")
    private String fromEmail;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private final ObjectMapper objectMapper = new ObjectMapper();

    public void sendVerificationEmail(String toEmail, String firstName, String lastName, String code) {
        String htmlContent = """
                <body
                    style="
                        margin: 0;
                        padding: 0;
                        background-color: #f7faf8;
                        font-family: -apple-system, BlinkMacSystemFont, &quot;Segoe UI&quot;, Roboto, Helvetica, Arial, sans-serif;
                        -webkit-font-smoothing: antialiased;
                        "
                >
                
                    <table
                        border="0"
                        cellpadding="0"
                        cellspacing="0"
                        width="100%%"
                        style="background-color: #f7faf8; padding: 40px 20px"
                    >
                        <tr>
                            <td align="center">
                                <table
                                    border="0"
                                    cellpadding="0"
                                    cellspacoing="0"
                                    width="100%%"
                                    style="
                                        max-width: 600px;
                                        background-color: #ffffff;
                                        border-radius: 16px;
                                        box-shadow: 0 4px 12px rgba(32, 61, 53, 0.05);
                                    "
                                >
                                    <tr>
                                        <td
                                            style="
                                                background-color: #2b806b;
                                                padding: 32px 40px;
                                                text-align: center;
                                                border-radius: 16px 16px 0 0;
                                            "
                                        >
                                            <h1
                                                style="
                                                    margin: 0;
                                                    color: #ffffff;
                                                    font-size: 24px;
                                                    font-weight: 800;
                                                    letter-spacing: 1px;
                                                "
                                            >
                                                Pending
                                            </h1>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="padding: 40px 40px 20px 40px; text-align: center;">
                                            <h2 style="margin: 0; color: #203d35; font-size: 22px; font-weight: 700">
                                                Verify your email
                                            </h2>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td
                                            style="
                                                padding: 0 40px 20px 40px;
                                                color: #64736e;
                                                font-size: 16px;
                                                line-height: 24px;
                                                text-align: left;
                                            "
                                        >
                                            <p style="margin: 0 0 16px 0">Hi %s,</p>
                                            <p style="margin: 0">
                                                Thanks for setting up your <strong>Pending</strong> account.
                                                To complete your registration, please enter the 6-digit verification code below into the app.
                                            </p>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="padding: 20px 40px" align="center">
                                            <div
                                                style="
                                                    background-color: #e2f3ec;
                                                    border-radius: 12px;
                                                    padding: 24px;
                                                    display: inline-block;
                                                "
                                            >
                                                <span
                                                    style="
                                                        font-family: &quot;Courier New&quot;, Courier, monospace;
                                                        font-size: 36px;
                                                        font-weight: 700;
                                                        letter-spacing: 8px;
                                                        color: #2b806b;
                                                    "
                                                >
                                                    %s
                                                </span>
                                            </div>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td
                                            style="
                                                padding: 10px 40px 40px 40px;
                                                color: #64736e;
                                                font-size: 14px;
                                                line-height: 20px;
                                                text-align: center;
                                            "
                                        >
                                            <p style="margin: 0">This code will expire in 15 minutes.</p>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td
                                            style="
                                                padding: 20px 40px;
                                                background-color: #f7faf8;
                                                border-top: 1px solid #e2f3ec;
                                                border-radius: 0 0 16px 16px;
                                                color: #64736e;
                                                font-size: 12px;
                                                line-height: 18px;
                                                text-align: center;
                                            "
                                        >
                                            <p style="margin: 0">If you didn't request this code, you can safely ignore this email.</p>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </body>
                """.formatted(escapeHtml(firstName), escapeHtml(code));

        String subject = "Your Pending Verification Code: " + code;
        sendEmail(toEmail, subject, htmlContent);
    }

    public void sendTaskReminderEmail(PendingUser user, PendingItem task, OffsetDateTime reminderTime) {
        String title = escapeHtml(task.getTitle());
        String waitingOn = (task.getWaitingOn() != null && !task.getWaitingOn().isBlank())
                ? escapeHtml(task.getWaitingOn()) : "Not Specified";
        String startDate = task.getStartDate() != null
                ? escapeHtml(task.getStartDate().format(DATE_FORMAT)) : "Not set";
        String expectedDate = task.getExpectedResponseDate() != null
                ? escapeHtml(task.getExpectedResponseDate().format(DATE_FORMAT)) : "Not set";
        String notes = (task.getNotes() != null && !task.getNotes().isBlank())
                ? escapeHtml(task.getNotes()).replace("\n", "<br>") : "No additional notes.";
        String scheduledFor = reminderTime != null
                ? reminderTime.withOffsetSameInstant(ZoneOffset.UTC).format(REMINDER_TIME_FORMAT)
                : "Immediate Reminder";

        String statusLabel = formatStatus(task.getStatus());
        String priorityLabel = formatPriority(task.getPriority());

        boolean isOverdue = task.getExpectedResponseDate() != null
                && task.getExpectedResponseDate().isBefore(LocalDate.now())
                && (task.getStatus() == null || task.getStatus() < 3);

        String dueDateColor = isOverdue ? "#F44336" : "#203D35";
        String overDueBadge = isOverdue
                ? "<span style=\"display:inline-block; background-color:#FDECEA; color:#F44336; font-size:12px; font-weight:bold; padding:4px 10px; border-radius:12px; margin-let:8px;\">OVERDUE</span>"
                : "";

        String htmlContent = """
                <body
                    style="
                        margin: 0;
                        padding: 0;
                        background-color: #f7faf8;
                        font-family: -apple-system, BlinkMacSystemFont, &quot;Segoe UI&quot;, Roboto, Helvetica, Arial, sans-serif;
                        -webkit-font-smoothing: antialiased;
                        "
                >
                    <table
                        role="presentation"
                        width="100%%"
                        cellspacing="0"
                        cellpadding="0"
                        style="background-color: #f7faf8; padding: 24px 12px;"
                    >
                        <tr>
                            <td align="center">
                                <table
                                    role="presentation"
                                    width="100%%"
                                    cellspacing="0"
                                    cellpadding="0"
                                    style="
                                        max-width: 560px;
                                        background-color: #ffffff;
                                        border-radius: 16px;
                                        border: 1px solid #e2f3ec;
                                        overflow: hidden;
                                    "
                                >
                                    <tr>
                                        <td style="background-color: #2b806b; padding: 20px 24px; color: #ffffff;">
                                            <div style="font-size: 12px; letter-spacing: 1px; text-transform: uppercase; opacity: 0.9;">
                                                Pending Task Reminder
                                            </div>
                                            <h1 style="margin: 6px 0 0 0; font-size: 22px; line-height: 1.3;">%s</h1>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="padding: 24px;">
                                            <p style="margin: 0 0 16px 0; font-size: 15px; color: #203d35;">
                                                Hi %s, here is your scheduled reminder for this pending task:
                                            </p>
                                            <table
                                                role="presentation"
                                                width="100%%"
                                                cellspacing="0"
                                                cellpadding="0"
                                                style="
                                                    background-color: #f7faf8;
                                                    border-radius: 2px;
                                                    padding: 16px;
                                                    margin-bottom: 16px;
                                                "
                                            >
                                                <tr>
                                                    <td style="padding: 6px 0; font-size: 13px; color: #64736e; width: 42%%;">
                                                        Waiting On
                                                    </td>
                                                    <td style="padding: 6px 0; font-size: 14px; font-weight: bold; color: #203d35;">
                                                        %s
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td style="padding: 6px 0; font-size: 13px; color: #64736e">Start Date</td>
                                                    <td style="padding: 6px 0; font-size: 14px; color: #203d35">%s</td>
                                                </tr>
                                                <tr>
                                                    <td style="padding: 6px 0; font-size: 13px; color: #64736e">Expected Response</td>
                                                    <td style="padding: 6px 0; font-size: 14px; font-weight: bold; color: %s">%s%s</td>
                                                </tr>
                                                <tr>
                                                    <td style="padding: 6px 0; font-size: 13px; color: #64736e">Status</td>
                                                    <td style="padding: 6px 0; font-size: 14px; color: #203d35">%s</td>
                                                </tr>
                                                <tr>
                                                    <td style="padding: 6px 0; font-size: 13px; color: #64736e">Priority</td>
                                                    <td style="padding: 6px 0; font-size: 14px; color: #203d35">%s</td>
                                                </tr>
                                                <tr>
                                                    <td style="padding: 6px 0; font-size: 13px; color: #64736e">Reminder Time</td>
                                                    <td style="padding: 6px 0; font-size: 14px; color: #203d35">%s</td>
                                                </tr>
                                            </table>
                                            <div style="background-color: #e2f3ec; border-radius: 12px; padding: 14px 16px;">
                                                <div
                                                    style="
                                                        font-size: 12px;
                                                        font-weight: bold;
                                                        text-transform: uppercase;
                                                        color: #2b806b;
                                                        margin-bottom: 6px;
                                                    "
                                                >
                                                    Notes
                                                </div>
                                                <div style="font-size: 14px; line-height: 1.5; color: #203d35">%s</div>
                                            </div>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td
                                            style="
                                                padding: 16px 24px;
                                                border-top: 1px solid #e2f3ec;
                                                font-size: 12px;
                                                color: #64736e;
                                                text-align: center;
                                            "
                                        >
                                            Sent by Pending &bull; Open the app to update or resolve this task.
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </body>
                """.formatted(
                        title,
                        escapeHtml(user.getFirstName()),
                        waitingOn,
                        startDate,
                        dueDateColor,
                        expectedDate,
                        overDueBadge,
                        statusLabel,
                        priorityLabel,
                        scheduledFor,
                        notes
                );

        String subject = (isOverdue ? "[Overdue] " : "") + "Reminder: " + task.getTitle();
        sendEmail(user.getEmail(), subject, htmlContent);
    }

    private void sendEmail(String toEmail, String subject, String htmlContent) {
        Map<String, Object> payload = Map.of(
                "from", fromEmail,
                "to", List.of(toEmail),
                "subject", subject,
                "html", htmlContent
        );

        String requestBody;
        try {
            requestBody = objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to serialize email payload", e);
        }

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://api.resend.com/emails"))
                .timeout(java.time.Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + resendAPIKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build();

        int maxAttempts = 3;
        long[] backoffMs = {500L, 1500L};

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();

                if (status >= 200 && status < 300) {
                    return;
                }

                boolean retryable = status == 429 || status >= 500;
                if (!retryable || attempt == maxAttempts) {
                    System.err.println("RESEND API ERROR (" + status + "): " + response.body());
                    throw new ResponseStatusException(
                            HttpStatus.BAD_GATEWAY,
                            "Failed to send email via Resend (HTTP " + status + ")"
                    );
                }
            } catch (ResponseStatusException e) {
                throw e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Email request interrupted", e);
            } catch (Exception e) {
                if (attempt == maxAttempts) {
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Error sending email via Resend", e);
                }
            }

            try {
                Thread.sleep(backoffMs[attempt - 1]);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Email retry interrupted", ie);
            }
        }
    }

    private String formatStatus(Integer status) {
        if(status == null) {
            return "Pending";
        }
        return switch(status) {
            case 0 -> "Waiting / Pending";
            case 1 -> "In Progress";
            case 2 -> "Follow-Up Needed";
            case 3 -> "Resolved";
            default -> "Status " + status;
        };
    }

    private String formatPriority(Integer priority) {
        if (priority == null) {
            return "Low";
        }
        return switch(priority) {
            case 0 -> "Low";
            case 1 -> "Medium";
            case 2 -> "High";
            default -> "Priority " + priority;
        };
    }

    private String escapeHtml(String text) {
        if (text == null) {
            return "";
        }

        return text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
