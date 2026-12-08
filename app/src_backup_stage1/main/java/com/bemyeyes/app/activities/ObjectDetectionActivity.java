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
 * Accessible placeholder activity for Camera Object Detection (Feature 3).
 */
public class ObjectDetectionActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_placeholder);

        NavigationStackManager.getInstance().recordNavigation("ObjectDetectionActivity");

        ImageButton btnBack = findViewById(R.id.btnPlaceholderBack);
        TextView tvToolbarTitle = findViewById(R.id.tvPlaceholderToolbarTitle);
        ImageView ivIcon = findViewById(R.id.ivPlaceholderIcon);
        TextView tvModuleTitle = findViewById(R.id.tvPlaceholderModuleTitle);
        TextView tvDescription = findViewById(R.id.tvPlaceholderDescription);
        MaterialButton btnAssistant = findViewById(R.id.btnLaunchAssistant);

        tvToolbarTitle.setText("Object Detection");
        ivIcon.setImageResource(R.drawable.ic_camera);
        tvModuleTitle.setText("Camera Object Detection");
        tvDescription.setText("Real-time on-device object awareness with spatial region announcements.\n\n"
                + "Scheduled for Feature 3 implementation in accordance with the SRS.");

        btnBack.setOnClickListener(v -> finish());
        btnAssistant.setOnClickListener(v -> {
            startActivity(new Intent(ObjectDetectionActivity.this, VoiceAssistantActivity.class));
            finish();
        });
    }
}
