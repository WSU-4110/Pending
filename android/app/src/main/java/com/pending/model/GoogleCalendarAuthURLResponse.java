package com.pending.model;

import com.google.gson.annotations.SerializedName;

public class GoogleCalendarAuthURLResponse {

    @SerializedName(value = "authUrl", alternate = {"authURL", "url"})
    private String authURL;

    public String getAuthURL() {
        return authURL;
    }
}
