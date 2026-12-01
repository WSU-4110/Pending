package com.pending.model;

public class AppPreferences {

    private Long userId;
    private String theme;
    private boolean notificationEnabled;
    private boolean sound;
    private boolean vibration;
    private boolean emailNotifications;

    public AppPreferences() {}

    public AppPreferences(String theme,
                          boolean notificationEnabled,
                          boolean sound,
                          boolean vibration,
                          boolean emailNotifications) {
        this.theme = theme;
        this.notificationEnabled = notificationEnabled;
        this.sound = sound;
        this.vibration = vibration;
        this.emailNotifications = emailNotifications;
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
