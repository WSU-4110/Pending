package com.pending.model;

public class GoogleCalendarToggleRequest {

    private final boolean enabled;

    public GoogleCalendarToggleRequest(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }
}
