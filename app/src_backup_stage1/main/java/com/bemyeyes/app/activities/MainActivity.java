package com.bemyeyes.app.activities;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;

import androidx.appcompat.app.AppCompatActivity;

import com.bemyeyes.app.R;
import com.bemyeyes.app.utils.NavigationStackManager;
import com.google.android.material.card.MaterialCardView;

/**
 * Main dashboard activity providing accessible cards to all primary BeMyEyes modules.
 */
public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        NavigationStackManager.getInstance().recordNavigation("MainActivity");

        setupNavigationCards();
    }

    private void setupNavigationCards() {
        MaterialCardView cardVoiceBanner = findViewById(R.id.cardVoiceBanner);
        MaterialCardView cardVoiceAssistant = findViewById(R.id.cardVoiceAssistant);
        MaterialCardView cardSmartReader = findViewById(R.id.cardSmartReader);
        MaterialCardView cardObjectDetection = findViewById(R.id.cardObjectDetection);
        MaterialCardView cardEmergencySos = findViewById(R.id.cardEmergencySos);
        MaterialCardView cardReminders = findViewById(R.id.cardReminders);
        MaterialCardView cardSettings = findViewById(R.id.cardSettings);

        LinearLayout btnNavHistory = findViewById(R.id.btnNavHistory);
        LinearLayout btnNavSettings = findViewById(R.id.btnNavSettings);

        cardVoiceBanner.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, VoiceAssistantActivity.class)));

        cardVoiceAssistant.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, VoiceAssistantActivity.class)));

        cardSmartReader.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, ReaderActivity.class)));

        cardObjectDetection.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, ObjectDetectionActivity.class)));

        cardEmergencySos.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, EmergencyActivity.class)));

        cardReminders.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, RemindersActivity.class)));

        cardSettings.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, SettingsActivity.class)));

        btnNavHistory.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, HistoryActivity.class)));

        btnNavSettings.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, SettingsActivity.class)));
    }
}
