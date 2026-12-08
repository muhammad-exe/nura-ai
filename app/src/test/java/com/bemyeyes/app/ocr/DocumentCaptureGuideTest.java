package com.bemyeyes.app.ocr;

import android.graphics.Point;
import android.graphics.Rect;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for DocumentCaptureGuide geometry guidance.
 */
public class DocumentCaptureGuideTest {

    private DocumentCaptureGuide guide;

    @Before
    public void setUp() {
        guide = new DocumentCaptureGuide();
    }

    @Test
    public void testNullFrameReturnsNoDocument() {
        DocumentCaptureGuide.GuidanceResult result = guide.evaluateFrame(null);
        assertNotNull(result);
        assertFalse(result.isAcceptable);
        assertEquals(DocumentCaptureGuide.GuidanceStatus.NO_PAGE_DETECTED, result.status);
        assertTrue(result.spokenRomanUrdu.contains("nazar nahi aa raha"));
    }

    @Test
    public void testGuidanceResultFields() {
        DocumentCaptureGuide.GuidanceResult result = new DocumentCaptureGuide.GuidanceResult(
                DocumentCaptureGuide.GuidanceStatus.TOO_FAR,
                false,
                false,
                80.0f,
                120.0f,
                0.01f,
                1.0f,
                new Rect(100, 100, 300, 300),
                new Point[]{new Point(100, 100), new Point(300, 100), new Point(300, 300), new Point(100, 300)},
                "Phone page ke thora qareeb laayein.",
                "Phone page ke thora qareeb laayein.",
                "Bring phone closer."
        );

        assertFalse(result.isAcceptable);
        assertFalse(result.isReadyToCapture);
        assertEquals(DocumentCaptureGuide.GuidanceStatus.TOO_FAR, result.status);
        assertEquals("Phone page ke thora qareeb laayein.", result.spokenUrdu);
        assertEquals("Bring phone closer.", result.spokenEnglish);
        assertEquals(80.0f, result.luminance, 0.001f);
        assertEquals(120.0f, result.blurScore, 0.001f);
    }

    @Test
    public void testAcceptableGuidance() {
        DocumentCaptureGuide.GuidanceResult result = new DocumentCaptureGuide.GuidanceResult(
                DocumentCaptureGuide.GuidanceStatus.PAGE_READY,
                true,
                true,
                90.0f,
                200.0f,
                0.02f,
                0.5f,
                new Rect(50, 50, 950, 950),
                new Point[]{new Point(50, 50), new Point(950, 50), new Point(950, 950), new Point(50, 950)},
                "صفحہ تیار ہے۔ کیپچر بٹن دبائیں۔",
                "Page ready hai. Capture button dabayein.",
                "Page ready hai. Capture button dabayein."
        );

        assertTrue(result.isAcceptable);
        assertTrue(result.isReadyToCapture);
        assertEquals(DocumentCaptureGuide.GuidanceStatus.PAGE_READY, result.status);
    }
}
