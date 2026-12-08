package com.bemyeyes.app.detection;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.graphics.RectF;

import com.bemyeyes.app.activities.ObjectDetectionActivity;
import com.bemyeyes.app.voice.CommandAction;
import com.bemyeyes.app.voice.CommandProcessor;
import com.bemyeyes.app.voice.CommandResult;
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Unit tests for Object Detection spatial reasoning, natural Roman Urdu announcements,
 * guidance cooldowns, aspect ratio mapping, and voice command routing.
 */
public class ObjectDetectionTest {

    private CommandProcessor commandProcessor;

    @Before
    public void setUp() {
        commandProcessor = new CommandProcessor();
    }

    @Test
    public void testDetermineSpatialDirection_leftCenterRight() {
        int frameWidth = 1000;

        // Left region: centerX = 150 (ratio 0.15 < 0.35)
        ObjectAnnouncementFilter.SpatialDirection leftDir =
                ObjectAnnouncementFilter.determineSpatialDirection(100, 200, frameWidth);
        assertEquals(ObjectAnnouncementFilter.SpatialDirection.LEFT, leftDir);

        // Center region: centerX = 500 (ratio 0.50)
        ObjectAnnouncementFilter.SpatialDirection centerDir =
                ObjectAnnouncementFilter.determineSpatialDirection(400, 600, frameWidth);
        assertEquals(ObjectAnnouncementFilter.SpatialDirection.CENTER, centerDir);

        // Right region: centerX = 800 (ratio 0.80 > 0.65)
        ObjectAnnouncementFilter.SpatialDirection rightDir =
                ObjectAnnouncementFilter.determineSpatialDirection(700, 900, frameWidth);
        assertEquals(ObjectAnnouncementFilter.SpatialDirection.RIGHT, rightDir);
    }

    @Test
    public void testDetermineSpatialDirection_invalidFrameWidthDefaultsToCenter() {
        ObjectAnnouncementFilter.SpatialDirection dir =
                ObjectAnnouncementFilter.determineSpatialDirection(10, 20, 0);
        assertEquals(ObjectAnnouncementFilter.SpatialDirection.CENTER, dir);
    }

    @Test
    public void testFormatNaturalAnnouncement_bookBottleMobile() {
        // "Aapke samne ek book hai."
        String bookCenter = ObjectAnnouncementFilter.formatNaturalAnnouncement(
                "book",
                ObjectAnnouncementFilter.SpatialDirection.CENTER
        );
        assertEquals("Aapke samne ek book hai.", bookCenter);

        // "Aapke right side par ek bottle hai."
        String bottleRight = ObjectAnnouncementFilter.formatNaturalAnnouncement(
                "bottle",
                ObjectAnnouncementFilter.SpatialDirection.RIGHT
        );
        assertEquals("Aapke right side par ek bottle hai.", bottleRight);

        // "Aapke left side par ek mobile hai."
        String mobileLeft = ObjectAnnouncementFilter.formatNaturalAnnouncement(
                "mobile phone",
                ObjectAnnouncementFilter.SpatialDirection.LEFT
        );
        assertEquals("Aapke left side par ek mobile hai.", mobileLeft);

        // Fallback for unknown object
        String unknownCenter = ObjectAnnouncementFilter.formatNaturalAnnouncement(
                "unknown",
                ObjectAnnouncementFilter.SpatialDirection.CENTER
        );
        assertEquals("Aapke samne ek cheez hai.", unknownCenter);
    }

    @Test
    public void testFormatAnnouncement_generatesBilingualOutput() {
        String formatted = ObjectAnnouncementFilter.formatAnnouncement(
                "Chair",
                ObjectAnnouncementFilter.SpatialDirection.CENTER
        );
        assertTrue(formatted.contains("Chair in front of you"));
        assertTrue(formatted.contains("Aapke samnay"));

        // Blank or unknown label defaults to "Object"
        String fallback = ObjectAnnouncementFilter.formatAnnouncement(
                "unknown",
                ObjectAnnouncementFilter.SpatialDirection.LEFT
        );
        assertTrue(fallback.contains("Object on your left"));
        assertTrue(fallback.contains("Aapke baayen taraf"));
    }

    @Test
    public void testAnnouncementFilter_cooldownAndRepeatSuppression() {
        AtomicLong testClock = new AtomicLong(1000L);
        ObjectAnnouncementFilter filter = new ObjectAnnouncementFilter(3000L, testClock::get);

        // First occurrence should be announced
        assertTrue(filter.shouldAnnounce("Person", ObjectAnnouncementFilter.SpatialDirection.CENTER));

        // Immediate repeat at t = 2000 (+1000ms < 3000ms cooldown) should be suppressed
        testClock.set(2000L);
        assertFalse(filter.shouldAnnounce("Person", ObjectAnnouncementFilter.SpatialDirection.CENTER));

        // Different object at t = 2000 should be allowed
        assertTrue(filter.shouldAnnounce("Cup", ObjectAnnouncementFilter.SpatialDirection.CENTER));

        // Different direction at t = 2000 should be allowed
        assertTrue(filter.shouldAnnounce("Person", ObjectAnnouncementFilter.SpatialDirection.RIGHT));

        // After cooldown expires at t = 4500 (3500ms > 3000ms cooldown), original object is allowed again
        testClock.set(4500L);
        assertTrue(filter.shouldAnnounce("Person", ObjectAnnouncementFilter.SpatialDirection.CENTER));
    }

    @Test
    public void testEmptyGuidanceAnnouncement_andCooldown() {
        AtomicLong testClock = new AtomicLong(1000L);
        ObjectAnnouncementFilter filter = new ObjectAnnouncementFilter(3000L, 8000L, 0.50f, testClock::get);

        // First request for guidance should be accepted
        assertTrue(filter.shouldProvideGuidance());
        String guidance = ObjectAnnouncementFilter.getEmptyGuidanceAnnouncement();
        assertTrue(guidance.contains("Camera ko thora peechay karein"));

        // Immediate repeat within 8000ms should be suppressed
        testClock.set(4000L);
        assertFalse(filter.shouldProvideGuidance());

        // After 8000ms cooldown expires, guidance allowed again
        testClock.set(10000L);
        assertTrue(filter.shouldProvideGuidance());
    }

    @Test
    public void testConfidenceThreshold_isConfigurable() {
        ObjectAnnouncementFilter filter = new ObjectAnnouncementFilter();
        assertEquals(0.50f, filter.getMinConfidence(), 0.001f);

        assertTrue(filter.isConfidenceSufficient(0.65f));
        assertFalse(filter.isConfidenceSufficient(0.40f));

        filter.setMinConfidence(0.70f);
        assertFalse(filter.isConfidenceSufficient(0.65f));
        assertTrue(filter.isConfidenceSufficient(0.75f));
    }

    @Test
    public void testAnnouncementFilter_resetClearsCooldowns() {
        AtomicLong testClock = new AtomicLong(1000L);
        ObjectAnnouncementFilter filter = new ObjectAnnouncementFilter(5000L, testClock::get);

        assertTrue(filter.shouldAnnounce("Door", ObjectAnnouncementFilter.SpatialDirection.CENTER));
        assertFalse(filter.shouldAnnounce("Door", ObjectAnnouncementFilter.SpatialDirection.CENTER));

        filter.reset();
        assertTrue("After reset, object should be eligible for announcement immediately",
                filter.shouldAnnounce("Door", ObjectAnnouncementFilter.SpatialDirection.CENTER));
    }

    @Test
    public void testCommandProcessor_routesToObjectDetectionActivity() {
        String[] objectPhrases = {
                "open object detection",
                "object detection",
                "object detection kholo",
                "object detector kholo",
                "detect objects",
                "detect object",
                "objects detect karo",
                "cheezain dekho",
                "cheezain pehchano"
        };

        for (String phrase : objectPhrases) {
            CommandResult result = commandProcessor.processCommand(phrase);
            assertNotNull("Result should not be null for phrase: " + phrase, result);
            assertEquals("Should map to OPEN_OBJECT_DETECTION for: " + phrase,
                    CommandAction.OPEN_OBJECT_DETECTION, result.getAction());
            assertEquals("Target activity should be ObjectDetectionActivity",
                    ObjectDetectionActivity.class, result.getTargetActivity());
        }
    }
}
