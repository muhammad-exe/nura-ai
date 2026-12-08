package com.bemyeyes.app.utils;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.accessibility.AccessibilityManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bemyeyes.app.voice.TtsManager;

/**
 * Centralized, battle-tested accessible button interaction handler for blind users.
 *
 * Implements:
 * 1. TalkBack OFF: Two-tap explore-then-activate.
 *    - 1st tap: Speaks button title and description; remains on current screen.
 *    - 2nd tap on the SAME button within a generous 4-second window: Activates option immediately.
 *    - 2nd tap interrupts any ongoing announcement so activation feedback is crisp.
 *    - Tapping a different button selects and announces that new button instead without opening.
 *    - Non-sticky 600ms debounce prevents accidental double-execution while never permanently locking in-place controls.
 * 2. TalkBack ON: Native Android accessibility.
 *    - Single tap explores/focuses with standard screen reader announcement.
 *    - Standard accessibility double-tap activates immediately without requiring a 3rd or 4th tap.
 */
public class AccessibleButtonHandler {

    public static final long DOUBLE_TAP_WINDOW_MS = 4000L;
    private static final long ACTION_DEBOUNCE_MS = 600L;

    private final AccessibilityManager accessibilityManager;
    private final TtsManager ttsManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private int lastTappedViewId = View.NO_ID;
    private long lastTapTimestamp = 0L;
    private boolean isActionDebounced = false;

    public AccessibleButtonHandler(@NonNull Context context, @Nullable TtsManager ttsManager) {
        this.accessibilityManager = (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        this.ttsManager = ttsManager;
    }

    public void attachButton(@Nullable View button,
                             @NonNull String title,
                             @NonNull String description,
                             @NonNull Runnable onActivate) {
        if (button == null) return;

        button.setContentDescription(title + ". " + description + ". Double-tap to activate.");

        button.setOnClickListener(v -> {
            boolean isTouchExploration = accessibilityManager != null
                    && accessibilityManager.isEnabled()
                    && accessibilityManager.isTouchExplorationEnabled();

            if (isTouchExploration) {
                // TalkBack is ON: Standard accessibility double-tap activates immediately
                if (isActionDebounced) {
                    Log.d("AccessibleButtonHandler", "[TALKBACK_ON] Action debounced for: " + title);
                    return;
                }
                isActionDebounced = true;
                mainHandler.postDelayed(() -> isActionDebounced = false, ACTION_DEBOUNCE_MS);
                Log.i("AccessibleButtonHandler", "[TALKBACK_ON] Activating immediately: " + title);
                onActivate.run();
                return;
            }

            // TalkBack is OFF: Two-tap explore-then-activate
            long now = System.currentTimeMillis();
            if (v.getId() == lastTappedViewId && (now - lastTapTimestamp <= DOUBLE_TAP_WINDOW_MS)) {
                // Second tap on the SAME button within the window
                if (isActionDebounced) {
                    Log.d("AccessibleButtonHandler", "[TALKBACK_OFF] Action debounced for: " + title);
                    return;
                }
                isActionDebounced = true;
                mainHandler.postDelayed(() -> isActionDebounced = false, ACTION_DEBOUNCE_MS);

                // Reset selection
                lastTappedViewId = View.NO_ID;
                lastTapTimestamp = 0L;

                Log.i("AccessibleButtonHandler", "[TALKBACK_OFF] 2nd Tap MATCH! Activating: " + title);

                // Stop previous announcement immediately so activation feedback is crisp
                if (ttsManager != null) {
                    ttsManager.stop();
                    ttsManager.speak(title + " khol raha hoon.");
                }

                // Execute activation callback
                onActivate.run();
            } else {
                // First tap or tapping a DIFFERENT button
                lastTappedViewId = v.getId();
                lastTapTimestamp = now;

                Log.i("AccessibleButtonHandler", "[TALKBACK_OFF] 1st Tap: " + title + " (Exploring/Announcing)");

                if (ttsManager != null) {
                    ttsManager.stop();
                    ttsManager.speak(title + ". " + description + ". Kholne ke liye dobara tap karein.");
                }
            }
        });
    }

    public void reset() {
        lastTappedViewId = View.NO_ID;
        lastTapTimestamp = 0L;
        isActionDebounced = false;
    }
}
