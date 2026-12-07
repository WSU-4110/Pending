package com.pending.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "app_preferences")
public class AppPreferences {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(nullable = false, length = 10)
    private String theme = "LIGHT";

    @Column(name = "notification_enabled", nullable = false)
    private boolean notificationEnabled = true;

    @Column(nullable = false)
    private boolean sound = true;

    @Column(nullable = false)
    private boolean vibration = true;

    @Column(name = "email_notifications", nullable = false)
    private boolean emailNotifications = true;

    public AppPreferences() {}

    public AppPreferences(Long userId) {
        this.userId = userId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getTheme() {
        return theme;
    }

    public void setTheme(String theme) {
        this.theme = theme;
    }

    public boolean isNotificationEnabled() {
        return notificationEnabled;
    }

    public void setNotificationEnabled(boolean notificationEnabled) {
        this.notificationEnabled = notificationEnabled;
    }

    public boolean isSound() {
        return sound;
    }

    public void setSound(boolean sound) {
        this.sound = sound;
    }

    public boolean isVibration() {
        return vibration;
    }

    public void setVibration(boolean vibration) {
        this.vibration = vibration;
    }

    public boolean isEmailNotifications() {
        return emailNotifications;
    }

    public void setEmailNotifications(boolean emailNotifications) {
        this.emailNotifications = emailNotifications;
    }
}
