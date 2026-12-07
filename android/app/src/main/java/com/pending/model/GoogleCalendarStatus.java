package com.pending.model;

public class GoogleCalendarStatus {

    private boolean connected;
    private boolean syncEnabled;
    private String googleEmail;

    public GoogleCalendarStatus() {}

    public GoogleCalendarStatus(boolean connected, boolean syncEnabled, String googleEmail) {
        this.connected = connected;
        this.syncEnabled = syncEnabled;
        this.googleEmail = googleEmail;
    }

    public boolean isConnected() {
        return connected;
    }

    public void setConnected(boolean connected) {
        this.connected = connected;
    }

    public boolean isSyncEnabled() {
        return syncEnabled;
    }

    public void setSyncEnabled(boolean syncEnabled) {
        this.syncEnabled = syncEnabled;
    }

    public String getGoogleEmail() {
        return googleEmail;
    }

    public void setGoogleEmail(String googleEmail) {
        this.googleEmail = googleEmail;
    }
}
