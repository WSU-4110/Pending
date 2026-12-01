package com.pending.settings;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;

import com.pending.R;

public class PrivacyDataSettingsActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState){
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_privacydata_settings);
        findViewById(R.id.privacyDataSettingsBack).setOnClickListener(view -> finish());
        ViewCompat.setAccessibilityHeading(findViewById(R.id.privacyDataSettingsTitle), true);

        //findViewById(R.id.settingsPrivacyDataDeleteAccount).setOnClickListener();
    }
}
