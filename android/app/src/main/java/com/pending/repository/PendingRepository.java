package com.pending.repository;

import android.content.Context;

import com.pending.model.AppPreferences;
import com.pending.model.AuthResponse;
import com.pending.model.EmailVerificationRequest;
import com.pending.model.GoogleCalendarAuthURLResponse;
import com.pending.model.GoogleCalendarStatus;
import com.pending.model.GoogleCalendarSyncResponse;
import com.pending.model.GoogleCalendarToggleRequest;
import com.pending.model.LoginRequest;
import com.pending.model.PendingItem;
import com.pending.model.RegisterRequest;
import com.pending.model.Reminder;
import com.pending.model.ResendVerificationRequest;
import com.pending.network.ApiService;
import com.pending.network.RetrofitClient;
import com.pending.network.SessionManager;
import java.util.List;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class PendingRepository {
    private final ApiService apiService;
    private final SessionManager sessionManager;
    private final Context appContext;

    public PendingRepository(Context context) {
        this.appContext = context.getApplicationContext();
        this.apiService = RetrofitClient.getInstance(context);
        this.sessionManager = SessionManager.getInstance(context);
    }

    public PendingRepository(ApiService apiService, SessionManager sessionManager) {
        this.appContext = null;
        this.apiService = apiService;
        this.sessionManager = sessionManager;
    }
    public void register(String email, String password, String firstName, String lastName, NetworkCallback<AuthResponse> callback) {
        RegisterRequest request = new RegisterRequest(email, password, firstName, lastName);
        apiService.register(request).enqueue(new Callback<AuthResponse>() {
            @Override
            public void onResponse(Call<AuthResponse> call, Response<AuthResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    callback.onSuccess(response.body());
                } else {
                    callback.onError("Registration failed (" + response.code() + ")");
                }
            }

            @Override
            public void onFailure(Call<AuthResponse> call, Throwable t) {
                callback.onError("Network failure: " + t.getMessage());
            }
        });
    }

    public void login(String email, String password, NetworkCallback<AuthResponse> callback) {
        LoginRequest request = new LoginRequest(email, password);
        apiService.login(request).enqueue(new Callback<AuthResponse>() {
            @Override
            public void onResponse(Call<AuthResponse> call, Response<AuthResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    AuthResponse auth = response.body();
                    String fullName = (auth.getFirstName() != null ? auth.getFirstName() : "") + " " +
                            (auth.getLastName() != null ? auth.getLastName() : "");
                    sessionManager.saveSession(auth.getToken(), auth.getId(), auth.getEmail(), fullName.trim());
                    callback.onSuccess(auth);
                } else if(response.code() == 403){
                    callback.onError("UNVERIFIED");
                } else {
                    callback.onError("Invalid credentials (" + response.code() + ")");
                }
            }

            @Override
            public void onFailure(Call<AuthResponse> call, Throwable t) {
                callback.onError("Network failure: " + t.getMessage());
            }
        });
    }

    public void verifyEmail(String email, String code, NetworkCallback<AuthResponse> callback) {
        EmailVerificationRequest request = new EmailVerificationRequest(email, code);
        apiService.verifyEmail(request).enqueue(new Callback<AuthResponse>() {
            @Override
            public void onResponse(Call<AuthResponse> call, Response<AuthResponse> response) {
                if(response.isSuccessful() && response.body() != null) {
                    AuthResponse auth = response.body();
                    String fullName = (auth.getFirstName() != null ? auth.getFirstName() : "") + " " +
                            (auth.getLastName() != null ? auth.getLastName() : "");
                    sessionManager.saveSession(auth.getToken(), auth.getId(), auth.getEmail(), fullName.trim());
                    callback.onSuccess(auth);
                } else {
                    callback.onError("Invalid or expired verification code.");
                }
            }

            @Override
            public void onFailure(Call<AuthResponse> call, Throwable t) {
                callback.onError("Network failure: " + t.getMessage());
            }
        });
    }

    public void resendVerification(String email, NetworkCallback<String> callback) {
        ResendVerificationRequest request = new ResendVerificationRequest(email);
        apiService.resendVerification(request).enqueue(new Callback<String>() {
            @Override
            public void onResponse(Call<String> call, Response<String> response) {
                if(response.isSuccessful()) {
                    callback.onSuccess("Verification code has been sent to your email.");
                } else {
                    callback.onError("Failed to send code to email.");
                }
            }

            @Override
            public void onFailure(Call<String> call, Throwable t) {
                callback.onError("Network failure: " + t.getMessage());
            }
        });
    }

    public void verifySession(NetworkCallback<Boolean> callback) {
        apiService.verifyToken().enqueue(new Callback<ResponseBody>(){

            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                if(response.isSuccessful()) {
                    callback.onSuccess(true);
                }else{
                    sessionManager.logout();
                    callback.onError("INVALID_TOKEN");
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable throwable) {
                sessionManager.logout();
                callback.onError("SERVER_DOWN");
            }
        });
    }

    public void deleteAccount(NetworkCallback<String> callback) {
        apiService.deleteAccount().enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                if (response.isSuccessful()) {
                    sessionManager.logout();
                    callback.onSuccess("Account deleted.");
                } else if (response.code() == 401) {
                    sessionManager.logout();
                    callback.onError("Session expired. Please sign in again.");
                } else {
                    callback.onError("Failed to delete account (" + response.code() + ")");
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                callback.onError("Network failure: " + t.getMessage());
            }
        });
    }

    public boolean isLoggedIn() {
        return sessionManager.isLoggedIn();
    }

    public Long getCurrentUserId() {
        return sessionManager.getUserId();
    }

    public void logout() {
        sessionManager.logout();
    }

    public void validateSession(NetworkCallback<Boolean> callback) {
        if (!sessionManager.isLoggedIn()) {
            callback.onError("No stored token");
            return;
        }

        apiService.getAllItems().enqueue(new Callback<List<PendingItem>>() {
            @Override
            public void onResponse(Call<List<PendingItem>> call, Response<List<PendingItem>> response) {
                if (response.isSuccessful()) {
                    callback.onSuccess(true);
                } else if (response.code() == 401 || response.code() == 403) {
                    sessionManager.clearSession();
                    callback.onError("Session expired or invalid token (" + response.code() + ")");
                } else {
                    callback.onSuccess(true);
                }
            }

            @Override
            public void onFailure(Call<List<PendingItem>> call, Throwable t) {
                if (sessionManager.isLoggedIn()) {
                    callback.onSuccess(true);
                } else {
                    callback.onError("Network failure: " + t.getMessage());
                }
            }
        });
    }

    public void createItem(String title, String waitingOn, String startDate, String expectedResponseDate,
                           Integer status, String notes, Integer priority, NetworkCallback<PendingItem> callback) {
        createItem(title, waitingOn, startDate, expectedResponseDate, status, notes, priority,
                com.pending.model.TaskCategory.Other, callback);
    }

    public void createItem(String title, String waitingOn, String startDate, String expectedResponseDate,
                           Integer status, String notes, Integer priority, com.pending.model.TaskCategory category,
                           NetworkCallback<PendingItem> callback) {

        Long ownerId = 8L;
        if (sessionManager != null && sessionManager.getUserId() != null && sessionManager.getUserId() > 0) {
            ownerId = sessionManager.getUserId();
        }

        PendingItem item = new PendingItem(ownerId, title, waitingOn, startDate, expectedResponseDate, status, notes, priority);

        item.setCategory(category);
        apiService.createItem(item).enqueue(new Callback<PendingItem>() {
            @Override
            public void onResponse(Call<PendingItem> call, Response<PendingItem> response) {
                if (response.isSuccessful() && response.body() != null) {
                    callback.onSuccess(response.body());
                } else {
                    callback.onError("Failed to create task (HTTP " + response.code() + ")");
                }
            }

            @Override
            public void onFailure(Call<PendingItem> call, Throwable t) {
                callback.onError("Network error: " + t.getMessage());
            }
        });
    }
    public void updateItem(Long id, PendingItem item, NetworkCallback<PendingItem> callback) {
        apiService.updateItem(id, item).enqueue(new Callback<PendingItem>() {
            @Override
            public void onResponse(Call<PendingItem> call, Response<PendingItem> response) {
                if (response.isSuccessful() && response.body() != null) {
                    callback.onSuccess(response.body());
                } else {
                    callback.onError("Failed to update task: " + response.code());
                }
            }

            @Override
            public void onFailure(Call<PendingItem> call, Throwable t) {
                callback.onError("Network error: " + t.getMessage());
            }
        });
    }

    public void deleteItem(Long id, NetworkCallback<String> callback) {
        apiService.deleteItem(id).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                if (response.isSuccessful()) {
                    callback.onSuccess("Task deleted successfully");
                } else {
                    callback.onError("Failed to delete task: " + response.code());
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                callback.onError("Network error: " + t.getMessage());
            }
        });
    }

    public void fetchAllItems(NetworkCallback<List<PendingItem>> callback) {
        apiService.getAllItems().enqueue(new Callback<List<PendingItem>>() {
            @Override
            public void onResponse(Call<List<PendingItem>> call, Response<List<PendingItem>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    callback.onSuccess(response.body());
                } else {
                    callback.onError("Error loading items: " + response.code());
                }
            }

            @Override
            public void onFailure(Call<List<PendingItem>> call, Throwable t) {
                callback.onError("Network error: " + t.getMessage());
            }
        });
    }

    public void createReminder(Long taskId, String reminderTime_ISO_UTC, NetworkCallback<Reminder> callback) {
        Reminder reminder = new Reminder(taskId, reminderTime_ISO_UTC);
        apiService.createReminder(reminder).enqueue(new Callback<Reminder>() {
            @Override
            public void onResponse(Call<Reminder> call, Response<Reminder> response) {
                if(response.isSuccessful() && response.body() != null) {
                    callback.onSuccess(response.body());
                }else{
                    callback.onError("Failed to schedule reminder (HTTP " + response.code() + ")");
                }
            }

            @Override
            public void onFailure(Call<Reminder> call, Throwable t) {
                callback.onError("Network error: " + t.getMessage());
            }
        });
    }

    public void getRemindersByTask(Long taskId, NetworkCallback<List<Reminder>> callback) {
        apiService.getRemindersByTask(taskId).enqueue(new Callback<List<Reminder>>() {
            @Override
            public void onResponse(Call<List<Reminder>> call, Response<List<Reminder>> response) {
                if(response.isSuccessful() && response.body() != null) {
                    callback.onSuccess(response.body());
                }else {
                    callback.onError("Failed to load reminders (HTTP " + response.code() + ")");
                }
            }

            @Override
            public void onFailure(Call<List<Reminder>> call, Throwable t) {
                callback.onError("Network error: " + t.getMessage());
            }
        });
    }

    public void deleteReminder(Long reminderId, NetworkCallback<Void> callback) {
        apiService.deleteReminder(reminderId).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                if(response.isSuccessful()) {
                    callback.onSuccess(null);
                }else{
                    callback.onError("Failed to delete reminder (HTTP " + response.code() + ")");
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                callback.onError("Network error: " + t.getMessage());
            }
        });
    }

    public void syncRemindersOnStartup() {
        if (sessionManager == null || !sessionManager.isLoggedIn()) {
            return;
        }

        apiService.getAllReminders().enqueue(new Callback<List<Reminder>>() {
            @Override
            public void onResponse(Call<List<Reminder>> call, Response<List<Reminder>> response) {
                if (!response.isSuccessful() || response.body() == null) {
                    return;
                }
                List<Reminder> reminders = response.body();

                apiService.getAllItems().enqueue(new Callback<List<PendingItem>>() {
                    @Override
                    public void onResponse(Call<List<PendingItem>> call2, Response<List<PendingItem>> itemsResponse) {
                        List<PendingItem> items = (itemsResponse.isSuccessful() && itemsResponse.body() != null)
                                ? itemsResponse.body()
                                : java.util.Collections.emptyList();
                        com.pending.notifications.ReminderScheduler.syncAll(appContext, reminders, items);
                    }

                    @Override
                    public void onFailure(Call<List<PendingItem>> call2, Throwable t) {
                        com.pending.notifications.ReminderScheduler.syncAll(
                                appContext, reminders, java.util.Collections.emptyList());
                    }
                });
            }

            @Override
            public void onFailure(Call<List<Reminder>> call, Throwable t) {

            }
        });
    }

    public void getAppPreferences(NetworkCallback<AppPreferences> callback) {
        apiService.getAppPreferences().enqueue(new Callback<AppPreferences>() {
            @Override
            public void onResponse(Call<AppPreferences> call, Response<AppPreferences> response) {
                if(response.isSuccessful() && response.body() != null) {
                    callback.onSuccess(response.body());
                } else {
                    callback.onError("Failed to load preferences (HTTP " + response.code() + ")");
                }
            }

            @Override
            public void onFailure(Call<AppPreferences> call, Throwable t) {
                callback.onError("Network error: " + t.getMessage());
            }
        });
    }

    public void updateAppPreferences(AppPreferences preferences, NetworkCallback<AppPreferences> callback) {
        apiService.updateAppPreferences(preferences).enqueue(new Callback<AppPreferences>() {
            @Override
            public void onResponse(Call<AppPreferences> call, Response<AppPreferences> response) {
                if(response.isSuccessful() && response.body() != null) {
                    callback.onSuccess(response.body());
                } else {
                    callback.onError("Failed to sync preferences (HTTP " + response.code() + ")");
                }
            }

            @Override
            public void onFailure(Call<AppPreferences> call, Throwable t) {
                callback.onError("Network error: " + t.getMessage());
            }
        });
    }

    public void getGoogleCalendarAuthUrl(NetworkCallback<String> callback) {
        apiService.getGoogleCalendarAuthURL().enqueue(new Callback<GoogleCalendarAuthURLResponse>() {
            @Override
            public void onResponse(Call<GoogleCalendarAuthURLResponse> call, Response<GoogleCalendarAuthURLResponse> response) {
                if (response.isSuccessful() && response.body() != null && response.body().getAuthURL() != null) {
                    callback.onSuccess(response.body().getAuthURL());
                } else {
                    callback.onError("Failed to start Google sign-in (HTTP " + response.code() + ")");
                }
            }

            @Override
            public void onFailure(Call<GoogleCalendarAuthURLResponse> call, Throwable t) {
                callback.onError("Network error: " + t.getMessage());
            }
        });
    }

    public void getGoogleCalendarStatus(NetworkCallback<GoogleCalendarStatus> callback) {
        apiService.getGoogleCalendarStatus().enqueue(new Callback<GoogleCalendarStatus>() {
            @Override
            public void onResponse(Call<GoogleCalendarStatus> call, Response<GoogleCalendarStatus> response) {
                if (response.isSuccessful() && response.body() != null) {
                    callback.onSuccess(response.body());
                } else {
                    callback.onError("Failed to check Google Calendar status (HTTP " + response.code() + ")");
                }
            }

            @Override
            public void onFailure(Call<GoogleCalendarStatus> call, Throwable t) {
                callback.onError("Network error: " + t.getMessage());
            }
        });
    }

    public void toggleGoogleCalendarSync(boolean enabled, NetworkCallback<GoogleCalendarStatus> callback) {
        apiService.toggleGoogleCalendarSync(new GoogleCalendarToggleRequest(enabled))
                .enqueue(new Callback<GoogleCalendarStatus>() {
                    @Override
                    public void onResponse(Call<GoogleCalendarStatus> call, Response<GoogleCalendarStatus> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            callback.onSuccess(response.body());
                        } else {
                            callback.onError("Failed to update sync setting (HTTP " + response.code() + ")");
                        }
                    }

                    @Override
                    public void onFailure(Call<GoogleCalendarStatus> call, Throwable t) {
                        callback.onError("Network error: " + t.getMessage());
                    }
                });
    }

    public void syncAllGoogleCalendarTasks(NetworkCallback<Integer> callback) {
        apiService.syncAllGoogleCalendarTasks().enqueue(new Callback<GoogleCalendarSyncResponse>() {
            @Override
            public void onResponse(Call<GoogleCalendarSyncResponse> call, Response<GoogleCalendarSyncResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    callback.onSuccess(response.body().getSyncedTasks());
                } else {
                    callback.onError("Failed to sync tasks (HTTP " + response.code() + ")");
                }
            }

            @Override
            public void onFailure(Call<GoogleCalendarSyncResponse> call, Throwable t) {
                callback.onError("Network error: " + t.getMessage());
            }
        });
    }

    public void disconnectGoogleCalendar(NetworkCallback<Void> callback) {
        apiService.disconnectGoogleCalendar().enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                if (response.isSuccessful()) {
                    callback.onSuccess(null);
                } else {
                    callback.onError("Failed to disconnect Google account (HTTP " + response.code() + ")");
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                callback.onError("Network error: " + t.getMessage());
            }
        });
    }
}