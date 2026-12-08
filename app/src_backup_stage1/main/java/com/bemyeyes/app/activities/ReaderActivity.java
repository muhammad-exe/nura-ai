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
 * Accessible placeholder activity for Smart Book & Document Reader (Feature 2).
 */
public class ReaderActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_placeholder);

        NavigationStackManager.getInstance().recordNavigation("ReaderActivity");

        ImageButton btnBack = findViewById(R.id.btnPlaceholderBack);
        TextView tvToolbarTitle = findViewById(R.id.tvPlaceholderToolbarTitle);
        ImageView ivIcon = findViewById(R.id.ivPlaceholderIcon);
        TextView tvModuleTitle = findViewById(R.id.tvPlaceholderModuleTitle);
        TextView tvDescription = findViewById(R.id.tvPlaceholderDescription);
        MaterialButton btnAssistant = findViewById(R.id.btnLaunchAssistant);

        tvToolbarTitle.setText("Smart Reader");
        ivIcon.setImageResource(R.drawable.ic_book);
        tvModuleTitle.setText("Smart Reader (OCR)");
        tvDescription.setText("Camera-based text extraction and spoken reading for books, documents, and signs.\n\n"
                + "Scheduled for Feature 2 implementation in accordance with the SRS.");

        btnBack.setOnClickListener(v -> finish());
        btnAssistant.setOnClickListener(v -> {
            startActivity(new Intent(ReaderActivity.this, VoiceAssistantActivity.class));
            finish();
        });
    }
}
