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
 * Accessible placeholder activity for History & Saved Documents (Feature 7).
 */
public class HistoryActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_placeholder);

        NavigationStackManager.getInstance().recordNavigation("HistoryActivity");

        ImageButton btnBack = findViewById(R.id.btnPlaceholderBack);
        TextView tvToolbarTitle = findViewById(R.id.tvPlaceholderToolbarTitle);
        ImageView ivIcon = findViewById(R.id.ivPlaceholderIcon);
        TextView tvModuleTitle = findViewById(R.id.tvPlaceholderModuleTitle);
        TextView tvDescription = findViewById(R.id.tvPlaceholderDescription);
        MaterialButton btnAssistant = findViewById(R.id.btnLaunchAssistant);

        tvToolbarTitle.setText("History & Saved");
        ivIcon.setImageResource(R.drawable.ic_history);
        tvModuleTitle.setText("History & Saved Documents");
        tvDescription.setText("Local persistence for past OCR readings, saved documents, and activity timeline.\n\n"
                + "Scheduled for Feature 7 implementation with Room and custom sorting/searching.");

        btnBack.setOnClickListener(v -> finish());
        btnAssistant.setOnClickListener(v -> {
            startActivity(new Intent(HistoryActivity.this, VoiceAssistantActivity.class));
            finish();
        });
    }
}
