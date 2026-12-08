package com.bemyeyes.app.activities;

import android.content.Intent;
import android.os.Bundle;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.bemyeyes.app.R;
import com.bemyeyes.app.utils.NavigationStackManager;
import com.google.android.material.button.MaterialButton;

/**
 * Accessible placeholder activity for Voice Reminders (Feature 5).
 */
public class RemindersActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_placeholder);

        NavigationStackManager.getInstance().recordNavigation("RemindersActivity");

        ImageButton btnBack = findViewById(R.id.btnPlaceholderBack);
        TextView tvToolbarTitle = findViewById(R.id.tvPlaceholderToolbarTitle);
        ImageView ivIcon = findViewById(R.id.ivPlaceholderIcon);
        TextView tvModuleTitle = findViewById(R.id.tvPlaceholderModuleTitle);
        TextView tvDescription = findViewById(R.id.tvPlaceholderDescription);
        MaterialButton btnAssistant = findViewById(R.id.btnLaunchAssistant);

        tvToolbarTitle.setText("Voice Reminders");
        ivIcon.setImageResource(R.drawable.ic_alarm);
        tvModuleTitle.setText("Voice Reminders");
        tvDescription.setText("Create, manage, and receive spoken audio reminders and notifications.\n\n"
                + "Scheduled for Feature 5 implementation with CustomMinHeap scheduling.");

        btnBack.setOnClickListener(v -> finish());
        btnAssistant.setOnClickListener(v -> {
            startActivity(new Intent(RemindersActivity.this, VoiceAssistantActivity.class));
            finish();
        });
    }
}
