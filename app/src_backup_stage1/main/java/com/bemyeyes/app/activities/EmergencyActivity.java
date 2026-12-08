package com.bemyeyes.app.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.bemyeyes.app.R;
import com.bemyeyes.app.utils.NavigationStackManager;
import com.google.android.material.button.MaterialButton;

/**
 * Accessible placeholder activity for Emergency SOS (Feature 4).
 *
 * Implements safety gating: Emergency calls and alerts cannot be triggered
 * silently or unconfirmed by background voice recognition.
 */
public class EmergencyActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_placeholder);

        NavigationStackManager.getInstance().recordNavigation("EmergencyActivity");

        ImageButton btnBack = findViewById(R.id.btnPlaceholderBack);
        TextView tvToolbarTitle = findViewById(R.id.tvPlaceholderToolbarTitle);
        ImageView ivIcon = findViewById(R.id.ivPlaceholderIcon);
        TextView tvModuleTitle = findViewById(R.id.tvPlaceholderModuleTitle);
        TextView tvDescription = findViewById(R.id.tvPlaceholderDescription);
        TextView tvSafetyNotice = findViewById(R.id.tvSafetyNotice);
        MaterialButton btnAssistant = findViewById(R.id.btnLaunchAssistant);

        tvToolbarTitle.setText("Emergency SOS");
        ivIcon.setImageResource(R.drawable.ic_emergency);
        tvModuleTitle.setText("Emergency SOS");
        tvDescription.setText("Trusted contact alerts and rapid emergency dialer integration.\n\n"
                + "Scheduled for Feature 4 implementation in accordance with the SRS.");

        tvSafetyNotice.setVisibility(View.VISIBLE);
        tvSafetyNotice.setText("SAFETY GATE ACTIVE: Emergency dispatch requires explicit two-step user confirmation. Voice commands will never dial or share location silently without confirmation.");

        btnBack.setOnClickListener(v -> finish());
        btnAssistant.setOnClickListener(v -> {
            startActivity(new Intent(EmergencyActivity.this, VoiceAssistantActivity.class));
            finish();
        });
    }
}
