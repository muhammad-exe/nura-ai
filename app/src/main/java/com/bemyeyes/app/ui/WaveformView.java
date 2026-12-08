package com.bemyeyes.app.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.Nullable;

import com.bemyeyes.app.voice.VoiceState;

/**
 * Custom animated waveform view displaying responsive equalizer-style bars.
 *
 * Adjusts animation amplitude based on voice state (IDLE, LISTENING, PROCESSING,
 * SPEAKING, ERROR) and real-time RMS audio dB input from the speech recognizer.
 */
public class WaveformView extends View {

    private static final int BAR_COUNT = 28;
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF barRect = new RectF();

    private final float[] barHeights = new float[BAR_COUNT];
    private final float[] targetHeights = new float[BAR_COUNT];

    private VoiceState currentState = VoiceState.IDLE;
    private float currentRms = 0f;
    private ValueAnimator idleAnimator;
    private float animationPhase = 0f;

    public WaveformView(Context context) {
        super(context);
        init();
    }

    public WaveformView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public WaveformView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        // Soft glowing cyan/light blue tint matching UI mockup
        barPaint.setColor(Color.parseColor("#80D6FF"));
        barPaint.setStyle(Paint.Style.FILL);

        idleAnimator = ValueAnimator.ofFloat(0f, (float) (2 * Math.PI));
        idleAnimator.setDuration(1600);
        idleAnimator.setRepeatCount(ValueAnimator.INFINITE);
        idleAnimator.setInterpolator(new LinearInterpolator());
        idleAnimator.addUpdateListener(animation -> {
            animationPhase = (float) animation.getAnimatedValue();
            updateBarHeights();
            invalidate();
        });
        idleAnimator.start();
    }

    public void setVoiceState(VoiceState state) {
        this.currentState = state;
        if (state == VoiceState.IDLE) {
            currentRms = 0f;
            barPaint.setColor(Color.parseColor("#80D6FF"));
        } else if (state == VoiceState.WAKE_WORD_LISTENING) {
            barPaint.setColor(Color.parseColor("#4DD0E1"));
        } else if (state == VoiceState.LISTENING || state == VoiceState.COMMAND_LISTENING) {
            barPaint.setColor(Color.parseColor("#FFFFFF"));
        } else if (state == VoiceState.PROCESSING) {
            barPaint.setColor(Color.parseColor("#FFD54F"));
        } else if (state == VoiceState.THINKING) {
            barPaint.setColor(Color.parseColor("#CE93D8"));
        } else if (state == VoiceState.SPEAKING) {
            barPaint.setColor(Color.parseColor("#80E5FF"));
        } else if (state == VoiceState.WAITING_FOR_SELECTION) {
            barPaint.setColor(Color.parseColor("#FFA726"));
        } else if (state == VoiceState.WAITING_FOR_CONFIRMATION) {
            barPaint.setColor(Color.parseColor("#AB47BC"));
        } else if (state == VoiceState.EXECUTING) {
            barPaint.setColor(Color.parseColor("#66BB6A"));
        } else if (state == VoiceState.CANCELLED) {
            barPaint.setColor(Color.parseColor("#B0BEC5"));
        } else if (state == VoiceState.ERROR) {
            barPaint.setColor(Color.parseColor("#FF8A80"));
        }
        invalidate();
    }

    public void setRmsLevel(float rmsdB) {
        // Map rmsdB (typically -2 to 10) to 0.0 - 1.0 range
        float normalized = Math.max(0f, Math.min(1f, (rmsdB + 2f) / 12f));
        this.currentRms = normalized;
        invalidate();
    }

    private void updateBarHeights() {
        int half = BAR_COUNT / 2;
        for (int i = 0; i < BAR_COUNT; i++) {
            // Gaussian bell curve falloff from center outwards
            float distFromCenter = Math.abs(i - half) / (float) half;
            float bell = (float) Math.exp(-distFromCenter * distFromCenter * 2.5f);

            float baseWave = (float) Math.sin(animationPhase + (i * 0.4f));

            if (currentState == VoiceState.LISTENING || currentState == VoiceState.COMMAND_LISTENING) {
                float dynamicBoost = currentRms * 0.85f + 0.15f;
                targetHeights[i] = (bell * dynamicBoost * 0.9f) + (baseWave * 0.1f * bell);
            } else if (currentState == VoiceState.SPEAKING) {
                float wave = (float) Math.abs(Math.sin(animationPhase * 1.5f + (i * 0.5f)));
                targetHeights[i] = (bell * 0.75f * wave) + 0.15f;
            } else if (currentState == VoiceState.PROCESSING || currentState == VoiceState.EXECUTING) {
                float ripple = (float) Math.sin(animationPhase * 2f + (i * 0.35f));
                targetHeights[i] = 0.2f + 0.25f * (ripple + 1f) * 0.5f * bell;
            } else if (currentState == VoiceState.WAITING_FOR_SELECTION || currentState == VoiceState.WAITING_FOR_CONFIRMATION) {
                float pulse = (float) Math.abs(Math.sin(animationPhase * 1.8f));
                targetHeights[i] = (0.25f + pulse * 0.35f) * bell;
            } else if (currentState == VoiceState.ERROR || currentState == VoiceState.CANCELLED) {
                targetHeights[i] = 0.08f;
            } else {
                // IDLE gentle breathing wave
                float gentle = (float) Math.sin(animationPhase + (i * 0.25f));
                targetHeights[i] = (0.12f + (gentle * 0.08f)) * bell;
            }

            // Smooth interpolation
            barHeights[i] += (targetHeights[i] - barHeights[i]) * 0.25f;
            barHeights[i] = Math.max(0.05f, Math.min(1.0f, barHeights[i]));
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        int width = getWidth();
        int height = getHeight();
        if (width == 0 || height == 0) {
            return;
        }

        float availableWidth = width - getPaddingLeft() - getPaddingRight();
        float availableHeight = height - getPaddingTop() - getPaddingBottom();

        float barWidth = availableWidth / (BAR_COUNT * 2f);
        float spacing = barWidth;
        float totalWaveWidth = (BAR_COUNT * barWidth) + ((BAR_COUNT - 1) * spacing);
        float startX = getPaddingLeft() + ((availableWidth - totalWaveWidth) / 2f);
        float centerY = getPaddingTop() + (availableHeight / 2f);
        float maxHalfHeight = (availableHeight / 2f) * 0.9f;

        for (int i = 0; i < BAR_COUNT; i++) {
            float x = startX + i * (barWidth + spacing);
            float h = barHeights[i] * maxHalfHeight;
            float top = centerY - h;
            float bottom = centerY + h;

            barRect.set(x, top, x + barWidth, bottom);
            canvas.drawRoundRect(barRect, barWidth / 2f, barWidth / 2f, barPaint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (idleAnimator != null) {
            idleAnimator.cancel();
        }
    }
}
