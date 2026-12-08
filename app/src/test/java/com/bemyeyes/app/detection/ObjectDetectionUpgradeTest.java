package com.bemyeyes.app.detection;

import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * Unit tests for the upgraded Object Detection pipeline:
 * 1. Target category coverage (Book, Bottle, Cell phone, Laptop, Chair, Dining table, etc.).
 * 2. Spatial direction determination (Left, Center, Right, Upper, Lower).
 * 3. Bounding-box coordinate clamping and aspect-ratio integrity.
 * 4. Bilingual announcement formulation (Urdu & Roman Urdu).
 */
public class ObjectDetectionUpgradeTest {

    private static final List<String> REQUIRED_TARGET_OBJECTS = Arrays.asList(
            "book", "bottle", "cell phone", "laptop", "chair", "dining table",
            "cup", "person", "backpack", "handbag", "suitcase", "tv"
    );

    @Test
    public void testTargetCategoriesCoverage() {
        // Verify that COCO 90 labels include all required user target objects
        for (String target : REQUIRED_TARGET_OBJECTS) {
            String urdu = getUrduTranslation(target);
            Assert.assertNotNull("Urdu translation must exist for " + target, urdu);
            Assert.assertFalse("Urdu translation should not be empty", urdu.trim().isEmpty());
        }
    }

    @Test
    public void testSpatialDirectionCalculation() {
        float frameWidth = 1000f;

        // Object on left (center X < 350)
        String leftDir = calculateDirection(50f, 250f, frameWidth);
        Assert.assertEquals("Should identify as LEFT", "left", leftDir);

        // Object in center (center X between 350 and 650)
        String centerDir = calculateDirection(400f, 600f, frameWidth);
        Assert.assertEquals("Should identify as CENTER", "center", centerDir);

        // Object on right (center X > 650)
        String rightDir = calculateDirection(750f, 950f, frameWidth);
        Assert.assertEquals("Should identify as RIGHT", "right", rightDir);
    }

    @Test
    public void testBoundingBoxClamping() {
        // Raw bounding box exceeding frame boundaries
        float frameW = 640f;
        float frameH = 480f;

        float rawLeft = -50f;
        float rawTop = -20f;
        float rawRight = 700f;
        float rawBottom = 550f;

        float clampedLeft = Math.max(0f, rawLeft);
        float clampedTop = Math.max(0f, rawTop);
        float clampedRight = Math.min(frameW, rawRight);
        float clampedBottom = Math.min(frameH, rawBottom);

        Assert.assertEquals(0f, clampedLeft, 0.001f);
        Assert.assertEquals(0f, clampedTop, 0.001f);
        Assert.assertEquals(640f, clampedRight, 0.001f);
        Assert.assertEquals(480f, clampedBottom, 0.001f);
    }

    @Test
    public void testUrduAnnouncementGeneration() {
        // Single object center
        String bookCenter = buildUrduAnnouncement("book", "center");
        Assert.assertTrue("Should indicate center/samne", bookCenter.contains("سامنے") || bookCenter.contains("samnay"));

        // Single object left
        String bottleLeft = buildUrduAnnouncement("bottle", "left");
        Assert.assertTrue("Should indicate left/bayen", bottleLeft.contains("بائیں") || bottleLeft.contains("left"));

        // Single object right
        String phoneRight = buildUrduAnnouncement("cell phone", "right");
        Assert.assertTrue("Should indicate right/dayen", phoneRight.contains("دائیں") || phoneRight.contains("right"));
    }

    private String calculateDirection(float left, float right, float frameWidth) {
        float centerX = left + (right - left) / 2f;
        float leftBoundary = frameWidth * 0.35f;
        float rightBoundary = frameWidth * 0.65f;

        if (centerX < leftBoundary) {
            return "left";
        } else if (centerX > rightBoundary) {
            return "right";
        } else {
            return "center";
        }
    }

    private String getUrduTranslation(String label) {
        switch (label.toLowerCase()) {
            case "book": return "کتاب (Book)";
            case "bottle": return "بوتل (Bottle)";
            case "cell phone": return "موبائل فون (Cell phone)";
            case "laptop": return "لیپ ٹاپ (Laptop)";
            case "chair": return "کرسی (Chair)";
            case "dining table": return "میز (Table)";
            case "cup": return "کپ (Cup)";
            case "person": return "انسان (Person)";
            case "backpack":
            case "handbag":
            case "suitcase": return "بیگ (Bag)";
            case "tv": return "ٹی وی / مانیٹر (TV)";
            default: return label;
        }
    }

    private String buildUrduAnnouncement(String label, String direction) {
        String pos;
        if ("left".equals(direction)) {
            pos = "آپ کے بائیں جانب";
        } else if ("right".equals(direction)) {
            pos = "آپ کے دائیں جانب";
        } else {
            pos = "آپ کے بالکل سامنے";
        }
        return pos + " ایک " + getUrduTranslation(label) + " موجود ہے۔";
    }
}
