package com.pending.network;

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

import java.util.List;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;

public interface ApiService {

    @POST("api/auth/register")
    Call<AuthResponse> register(@Body RegisterRequest request);

    @POST("api/auth/login")
    Call<AuthResponse> login(@Body LoginRequest request);

    @POST("api/auth/verify-email")
    Call<AuthResponse> verifyEmail(@Body EmailVerificationRequest request);

    @POST("api/auth/resend-verification")
    Call<String> resendVerification(@Body ResendVerificationRequest request);

    @GET("api/auth/verify")
    Call<ResponseBody> verifyToken();

    @DELETE("api/auth/account")
    Call<ResponseBody> deleteAccount();

    @GET("api/items")
    Call<List<PendingItem>> getAllItems();

    @GET("api/items/{id}")
    Call<PendingItem> getItemById(@Path("id") Long id);

    @POST("api/items")
    Call<PendingItem> createItem(@Body PendingItem item);

    @PUT("api/items/{id}")
    Call<PendingItem> updateItem(@Path("id") Long id, @Body PendingItem item);

    @DELETE("api/items/{id}")
    Call<ResponseBody> deleteItem(@Path("id") Long id);

    @GET("api/reminders/task/{taskId}")
    Call<List<Reminder>> getRemindersByTask(@Path("taskId") Long taskId);

    @POST("api/reminders")
    Call<Reminder> createReminder(@Body Reminder reminder);

    @DELETE("api/reminders/{id}")
    Call<ResponseBody> deleteReminder(@Path("id") Long id);

    @GET("api/reminders")
    Call<List<Reminder>> getAllReminders();

    @GET("api/preferences/app")
    Call<AppPreferences> getAppPreferences();

    @PUT("api/preferences/app")
    Call<AppPreferences> updateAppPreferences(@Body AppPreferences preferences);

    @GET("api/calendar/auth-url")
    Call<GoogleCalendarAuthURLResponse> getGoogleCalendarAuthURL();

    @GET("api/calendar/status")
    Call<GoogleCalendarStatus> getGoogleCalendarStatus();

    @PUT("api/calendar/toggle")
    Call<GoogleCalendarStatus> toggleGoogleCalendarSync(@Body GoogleCalendarToggleRequest request);

    @POST("api/calendar/sync-all")
    Call<GoogleCalendarSyncResponse> syncAllGoogleCalendarTasks();

    @DELETE("api/calendar/disconnect")
    Call<ResponseBody> disconnectGoogleCalendar();
}