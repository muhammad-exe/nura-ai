package com.bemyeyes.app.activities;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.bemyeyes.app.R;
import com.bemyeyes.app.utils.NavigationStackManager;
import com.bemyeyes.app.voice.WakeWordService;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.switchmaterial.SwitchMaterial;

/**
 * Accessibility Settings Activity allowing blind and visually impaired users
 * to adjust voice language, background wake-word listening, and accessibility preferences.
 */
public class SettingsActivity extends AppCompatActivity {

    private MaterialButton btnLanguageToggle;
    private SwitchMaterial switchWakeWord;
    private int currentLangIndex = 0;
    private final String[] languages = {"Auto (English/Urdu)", "English (US)", "Urdu (اردو)"};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        NavigationStackManager.getInstance().recordNavigation("SettingsActivity");

        ImageButton btnBack = findViewById(R.id.btnSettingsBack);
        btnLanguageToggle = findViewById(R.id.btnLanguageToggle);
        switchWakeWord = findViewById(R.id.switchWakeWord);
        MaterialButton btnAssistant = findViewById(R.id.btnLaunchAssistantFromSettings);

        btnBack.setOnClickListener(v -> finish());

        btnLanguageToggle.setOnClickListener(v -> {
            currentLangIndex = (currentLangIndex + 1) % languages.length;
            String selected = languages[currentLangIndex];
            btnLanguageToggle.setText(selected);
            btnLanguageToggle.setContentDescription("Assistant Language set to " + selected + ". Double tap to cycle.");
            Toast.makeText(this, "Language: " + selected, Toast.LENGTH_SHORT).show();
        });

        switchWakeWord.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Intent serviceIntent = new Intent(SettingsActivity.this, WakeWordService.class);
            if (isChecked) {
                serviceIntent.setAction(WakeWordService.ACTION_START);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(serviceIntent);
                } else {
                    startService(serviceIntent);
                }
                Toast.makeText(this, "Wake-Word Service Started (\"BeMyEyes\")", Toast.LENGTH_SHORT).show();
            } else {
                serviceIntent.setAction(WakeWordService.ACTION_STOP);
                startService(serviceIntent);
                Toast.makeText(this, "Wake-Word Service Stopped", Toast.LENGTH_SHORT).show();
            }
        });

        btnAssistant.setOnClickListener(v -> {
            startActivity(new Intent(SettingsActivity.this, VoiceAssistantActivity.class));
            finish();
        });
    }
}
