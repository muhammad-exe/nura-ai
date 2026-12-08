package com.bemyeyes.app.activities;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bemyeyes.app.R;
import com.bemyeyes.app.utils.AccessibleButtonHandler;
import com.bemyeyes.app.utils.HistoryItem;
import com.bemyeyes.app.utils.HistoryManager;
import com.bemyeyes.app.utils.NavigationStackManager;
import com.bemyeyes.app.voice.TtsManager;
import com.google.android.material.button.MaterialButton;

import java.util.List;

/**
 * Accessible History & Saved Documents activity displaying persisted Smart Reader OCR scans
 * and Object Detection scene descriptions with search, type filtering, voice playback, and delete.
 */
public class HistoryActivity extends AppCompatActivity implements HistoryAdapter.HistoryItemListener {

    private TtsManager ttsManager;
    private AccessibleButtonHandler buttonHandler;
    private HistoryAdapter adapter;

    private EditText etSearch;
    private MaterialButton btnFilterAll;
    private MaterialButton btnFilterOcr;
    private MaterialButton btnFilterScene;
    private TextView tvCount;
    private RecyclerView rvHistory;
    private LinearLayout layoutEmpty;

    private String currentTypeFilter = "ALL";
    private String currentQuery = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);

        NavigationStackManager.getInstance().recordNavigation("HistoryActivity");

        ttsManager = new TtsManager(this);
        buttonHandler = new AccessibleButtonHandler(this, ttsManager);

        ImageButton btnBack = findViewById(R.id.btnHistoryBack);
        MaterialButton btnClearAll = findViewById(R.id.btnHistoryClearAll);
        etSearch = findViewById(R.id.etHistorySearch);
        btnFilterAll = findViewById(R.id.btnFilterAll);
        btnFilterOcr = findViewById(R.id.btnFilterOcr);
        btnFilterScene = findViewById(R.id.btnFilterScene);
        tvCount = findViewById(R.id.tvHistoryCount);
        rvHistory = findViewById(R.id.rvHistory);
        layoutEmpty = findViewById(R.id.layoutHistoryEmpty);

        adapter = new HistoryAdapter(buttonHandler, this);
        rvHistory.setLayoutManager(new LinearLayoutManager(this));
        rvHistory.setAdapter(adapter);

        buttonHandler.attachButton(btnBack, "Back", "Wapas main menu par jayein", this::finish);

        buttonHandler.attachButton(
                btnClearAll,
                "Clear All History",
                "Saari saved history delete karein",
                this::confirmClearAll
        );

        buttonHandler.attachButton(btnFilterAll, "All", "Saari saved items dikhayein", () -> {
            currentTypeFilter = "ALL";
            updateFilterStyles();
            refreshList();
            ttsManager.speak("Saari history dikhai ja rahi hai.");
        });

        buttonHandler.attachButton(btnFilterOcr, "Documents", "Sirf Smart Reader documents dikhayein", () -> {
            currentTypeFilter = HistoryItem.TYPE_OCR;
            updateFilterStyles();
            refreshList();
            ttsManager.speak("Sirf scanned documents dikhaye ja rahe hain.");
        });

        buttonHandler.attachButton(btnFilterScene, "Scenes", "Sirf Object Detection scenes dikhayein", () -> {
            currentTypeFilter = HistoryItem.TYPE_SCENE;
            updateFilterStyles();
            refreshList();
            ttsManager.speak("Sirf object detection scenes dikhaye ja rahe hain.");
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                currentQuery = s == null ? "" : s.toString();
                refreshList();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        updateFilterStyles();
        refreshList();
    }

    private void updateFilterStyles() {
        applyChipStyle(btnFilterAll, "ALL".equals(currentTypeFilter));
        applyChipStyle(btnFilterOcr, HistoryItem.TYPE_OCR.equals(currentTypeFilter));
        applyChipStyle(btnFilterScene, HistoryItem.TYPE_SCENE.equals(currentTypeFilter));
    }

    private void applyChipStyle(@NonNull MaterialButton button, boolean selected) {
        int primaryBlue = ContextCompat.getColor(this, R.color.primary_blue);
        int white = ContextCompat.getColor(this, R.color.white);
        int textPrimary = ContextCompat.getColor(this, R.color.text_primary);

        if (selected) {
            button.setBackgroundTintList(ColorStateList.valueOf(primaryBlue));
            button.setTextColor(white);
            button.setStrokeWidth(0);
        } else {
            button.setBackgroundTintList(ColorStateList.valueOf(white));
            button.setTextColor(textPrimary);
            button.setStrokeColor(ColorStateList.valueOf(0x33000000));
            button.setStrokeWidth(2);
        }
    }

    private void refreshList() {
        List<HistoryItem> items = HistoryManager.searchItems(this, currentQuery, currentTypeFilter);
        adapter.submitList(items);

        int count = items.size();
        tvCount.setText(count + (count == 1 ? " saved item" : " saved items"));

        if (count == 0) {
            rvHistory.setVisibility(View.GONE);
            layoutEmpty.setVisibility(View.VISIBLE);
        } else {
            rvHistory.setVisibility(View.VISIBLE);
            layoutEmpty.setVisibility(View.GONE);
        }
    }

    private void confirmClearAll() {
        List<HistoryItem> all = HistoryManager.getAllItems(this);
        if (all.isEmpty()) {
            ttsManager.speak("History pehle hi khali hai.");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Clear All History?")
                .setMessage("This will permanently remove all " + all.size() + " saved documents and scene scans.")
                .setPositiveButton("Clear All", (dialog, which) -> {
                    HistoryManager.clearAll(this);
                    refreshList();
                    ttsManager.speak("Saari history delete kar di gayi hai.");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    public void onReadItem(@NonNull HistoryItem item) {
        ttsManager.stop();
        ttsManager.speak(item.content);
    }

    @Override
    public void onOpenItem(@NonNull HistoryItem item) {
        ttsManager.stop();
        ttsManager.speak(item.content);

        new AlertDialog.Builder(this)
                .setTitle(item.title)
                .setMessage(item.content)
                .setPositiveButton("Read Aloud", (dialog, which) -> {
                    ttsManager.stop();
                    ttsManager.speak(item.content);
                })
                .setNeutralButton("Stop Reading", (dialog, which) -> ttsManager.stop())
                .setNegativeButton("Close", null)
                .show();
    }

    @Override
    public void onDeleteItem(@NonNull HistoryItem item) {
        HistoryManager.deleteItem(this, item.id);
        refreshList();
        ttsManager.speak(item.title + " delete kar diya gaya hai.");
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (buttonHandler != null) {
            buttonHandler.reset();
        }
        refreshList();
        if (ttsManager != null) {
            int count = HistoryManager.getAllItems(this).size();
            if (count == 0) {
                ttsManager.speak("History screen. Abhi koi saved document ya scene maujood nahi hai.");
            } else {
                ttsManager.speak("History screen. Aap ke paas " + count + " saved items maujood hain.");
            }
        }
    }

    @Override
    protected void onPause() {
        if (buttonHandler != null) {
            buttonHandler.reset();
        }
        if (ttsManager != null) {
            ttsManager.stop();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (ttsManager != null) {
            ttsManager.shutdown();
        }
        super.onDestroy();
    }
}
