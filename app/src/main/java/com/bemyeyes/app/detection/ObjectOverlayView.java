package com.bemyeyes.app.detection;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Accessible custom overlay view that renders high-contrast bounding boxes
 * and descriptive labels over detected objects in the CameraX preview.
 */
public class ObjectOverlayView extends View {

    public static class BoxItem {
        public final RectF bounds;
        public final String label;
        public final String spatialLocation;

        public BoxItem(@NonNull RectF bounds, @NonNull String label, @NonNull String spatialLocation) {
            this.bounds = bounds;
            this.label = label;
            this.spatialLocation = spatialLocation;
        }
    }

    private final Paint boxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final List<BoxItem> items = new ArrayList<>();

    private int imageWidth = 0;
    private int imageHeight = 0;
    private boolean isImageFlipped = false;

    public ObjectOverlayView(Context context) {
        super(context);
        init();
    }

    public ObjectOverlayView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ObjectOverlayView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        // High contrast bounding box stroke
        boxPaint.setStyle(Paint.Style.STROKE);
        boxPaint.setStrokeWidth(6.0f);
        boxPaint.setColor(Color.parseColor("#00E5FF")); // High contrast cyan

        // Background pill for label
        textBgPaint.setStyle(Paint.Style.FILL);
        textBgPaint.setColor(Color.parseColor("#CC000000")); // Semi-transparent black

        // Label text paint
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(36.0f);
        textPaint.setFakeBoldText(true);
    }

    /**
     * Sets dimensions of the camera frames being analyzed.
     */
    public synchronized void setFrameDimensions(int width, int height, boolean isFlipped) {
        this.imageWidth = width;
        this.imageHeight = height;
        this.isImageFlipped = isFlipped;
    }

    /**
     * Updates the detected objects and triggers redraw.
     */
    public synchronized void setObjects(@Nullable List<BoxItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        postInvalidate();
    }

    /**
     * Clears all bounding boxes.
     */
    public synchronized void clear() {
        items.clear();
        postInvalidate();
    }

    /**
     * Translates a bounding box from rotated image coordinates to View coordinates
     * using aspect-ratio preserving center crop (matching PreviewView's ScaleType.FILL_CENTER).
     */
    public RectF translateRect(@NonNull Rect rect) {
        if (imageWidth == 0 || imageHeight == 0 || getWidth() == 0 || getHeight() == 0) {
            return new RectF(rect);
        }

        float viewWidth = (float) getWidth();
        float viewHeight = (float) getHeight();

        // Calculate scale factor preserving aspect ratio (FILL_CENTER)
        float scale = Math.max(viewWidth / (float) imageWidth, viewHeight / (float) imageHeight);
        float scaledWidth = (float) imageWidth * scale;
        float scaledHeight = (float) imageHeight * scale;

        // Calculate crop offsets
        float offsetX = (viewWidth - scaledWidth) / 2.0f;
        float offsetY = (viewHeight - scaledHeight) / 2.0f;

        float left = ((float) rect.left * scale) + offsetX;
        float top = ((float) rect.top * scale) + offsetY;
        float right = ((float) rect.right * scale) + offsetX;
        float bottom = ((float) rect.bottom * scale) + offsetY;

        if (isImageFlipped) {
            float flippedLeft = viewWidth - right;
            float flippedRight = viewWidth - left;
            left = flippedLeft;
            right = flippedRight;
        }

        return new RectF(left, top, right, bottom);
    }

    @Override
    protected synchronized void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        if (items.isEmpty()) {
            return;
        }

        for (BoxItem item : items) {
            // Draw bounding box
            canvas.drawRoundRect(item.bounds, 12f, 12f, boxPaint);

            // Construct label pill
            String displayText = item.label;
            if (item.spatialLocation != null && !item.spatialLocation.isEmpty()) {
                displayText += " (" + item.spatialLocation + ")";
            }

            float textWidth = textPaint.measureText(displayText);
            float pillHeight = 50.0f;
            float pillPadding = 12.0f;

            float pillLeft = Math.max(0, item.bounds.left);
            float pillTop = Math.max(0, item.bounds.top - pillHeight - 8.0f);
            float pillRight = pillLeft + textWidth + (pillPadding * 2);
            float pillBottom = pillTop + pillHeight;

            RectF pillRect = new RectF(pillLeft, pillTop, pillRight, pillBottom);
            canvas.drawRoundRect(pillRect, 8f, 8f, textBgPaint);

            // Draw text
            canvas.drawText(displayText, pillLeft + pillPadding, pillBottom - 14.0f, textPaint);
        }
    }
}
