package com.bemyeyes.app.detection;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Color;
import android.graphics.Rect;

import androidx.annotation.NonNull;

import com.bemyeyes.app.voice.CommandAction;
import com.bemyeyes.app.voice.CommandProcessor;
import com.bemyeyes.app.voice.CommandResult;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Automated Unit Tests for Intelligent Conversational Scene Understanding (Phase 2.6).
 *
 * Verifies:
 * 1. Initial scene description happens only once after stabilization.
 * 2. Repeated frames do not trigger repeated narration (Quiet Monitoring).
 * 3. Multiple objects are grouped spatially into one complete Urdu description.
 * 4. "Mere samne kya hai?" returns relevant center items.
 * 5. "Mere right side par kya hai?" returns relevant right items.
 * 6. "Mere left side par kya hai?" returns relevant left items.
 * 7. "Ye kya cheez hai?" handles uncertain vs confident focal identification.
 * 8. "Iska rang kya hai?" accurately identifies dominant color on-device.
 * 9. "Scan and tell" generates a fresh scene description and returns to quiet monitoring.
 * 10. "Stop" immediately issues silence answer.
 * 11. CommandProcessor routes natural Urdu and English visual queries correctly.
 */
public class SceneUnderstandingTest {

    private CommandProcessor commandProcessor;

    @Before
    public void setUp() {
        commandProcessor = new CommandProcessor();
    }

    @Test
    public void testInitialSceneDescription_happensOnlyOnce() {
        AtomicInteger descriptionCount = new AtomicInteger(0);
        AtomicBoolean quietEntered = new AtomicBoolean(false);

        SceneUnderstandingEngine engine = new SceneUnderstandingEngine(new SceneUnderstandingEngine.SceneUnderstandingListener() {
            @Override
            public void onSceneDescriptionReady(@NonNull SceneSnapshot snapshot,
                                                 @NonNull String urduText,
                                                 @NonNull String romanUrduText,
                                                 @NonNull String englishText,
                                                 boolean isInitial) {
                if (isInitial) {
                    descriptionCount.incrementAndGet();
                }
            }

            @Override
            public void onQueryAnswered(@NonNull SceneUnderstandingEngine.SceneAnswer answer) {}

            @Override
            public void onStateChanged(@NonNull SceneUnderstandingEngine.State oldState,
                                       @NonNull SceneUnderstandingEngine.State newState) {
                if (newState == SceneUnderstandingEngine.State.QUIET_MONITORING) {
                    quietEntered.set(true);
                }
            }
        });

        List<DetectedItem> mockItems = Arrays.asList(
                new DetectedItem(new Rect(400, 300, 600, 700), "laptop", 0.75f, ObjectAnnouncementFilter.SpatialDirection.CENTER),
                new DetectedItem(new Rect(700, 300, 900, 700), "bottle", 0.65f, ObjectAnnouncementFilter.SpatialDirection.RIGHT)
        );

        // 1. Send 2 stabilizing frames
        engine.onFrameAnalyzed(mockItems, Collections.emptyList(), 1000, 1000);
        engine.onFrameAnalyzed(mockItems, Collections.emptyList(), 1000, 1000);
        assertEquals(0, descriptionCount.get());

        // 2. Send 3 accumulation frames
        engine.onFrameAnalyzed(mockItems, Collections.emptyList(), 1000, 1000);
        engine.onFrameAnalyzed(mockItems, Collections.emptyList(), 1000, 1000);
        engine.onFrameAnalyzed(mockItems, Collections.emptyList(), 1000, 1000);

        // Description must have fired exactly once
        assertEquals(1, descriptionCount.get());
        assertTrue(quietEntered.get());
        assertEquals(SceneUnderstandingEngine.State.QUIET_MONITORING, engine.getCurrentState());

        // 3. Feed 10 subsequent frames in Quiet Monitoring -> Narration count must NOT increase
        for (int i = 0; i < 10; i++) {
            engine.onFrameAnalyzed(mockItems, Collections.emptyList(), 1000, 1000);
        }
        assertEquals(1, descriptionCount.get());
        assertEquals(1, engine.getSpeechAnnouncementsCount());
    }

    @Test
    public void testMultipleObjects_groupedIntoOneUrduDescription() {
        List<DetectedItem> centerItems = Arrays.asList(
                new DetectedItem(new Rect(300, 200, 500, 600), "table", 0.80f, ObjectAnnouncementFilter.SpatialDirection.CENTER),
                new DetectedItem(new Rect(510, 250, 700, 650), "laptop", 0.75f, ObjectAnnouncementFilter.SpatialDirection.CENTER)
        );
        List<DetectedItem> rightItems = Collections.singletonList(
                new DetectedItem(new Rect(750, 200, 950, 800), "chair", 0.70f, ObjectAnnouncementFilter.SpatialDirection.RIGHT)
        );
        List<DetectedItem> leftItems = Collections.singletonList(
                new DetectedItem(new Rect(50, 300, 250, 700), "bottle", 0.65f, ObjectAnnouncementFilter.SpatialDirection.LEFT)
        );

        List<String> roomLabels = Collections.singletonList("Room");

        SceneSnapshot snapshot = new SceneSnapshot(centerItems, rightItems, leftItems, roomLabels, 1000L);

        String urdu = snapshot.generateCompleteUrduDescription();
        assertNotNull(urdu);

        // Verify natural Urdu grouping and connectors
        assertTrue("Must detect room context", urdu.contains("آپ اس وقت ایک کمرے میں موجود ہیں۔"));
        assertTrue("Must include center items", urdu.contains("آپ کے سامنے ایک میز اور ایک لیپ ٹاپ موجود ہے۔"));
        assertTrue("Must include right items", urdu.contains("آپ کے دائیں جانب ایک کرسی ہے"));
        assertTrue("Must include left items with jabke", urdu.contains("جبکہ بائیں جانب ایک پانی کی بوتل موجود ہے۔"));
    }

    @Test
    public void testConversationalQnA_mereSamneKyaHai() {
        SceneUnderstandingEngine engine = new SceneUnderstandingEngine(null);

        // Setup snapshot with center objects
        List<DetectedItem> items = Arrays.asList(
                new DetectedItem(new Rect(400, 300, 600, 700), "laptop", 0.78f, ObjectAnnouncementFilter.SpatialDirection.CENTER),
                new DetectedItem(new Rect(350, 500, 450, 750), "mobile phone", 0.72f, ObjectAnnouncementFilter.SpatialDirection.CENTER)
        );

        // Stabilize and accumulate
        for (int i = 0; i < 5; i++) {
            engine.onFrameAnalyzed(items, Collections.emptyList(), 1000, 1000);
        }

        SceneUnderstandingEngine.SceneAnswer answer = engine.answerNaturalQuery("Mere samne kya hai?");
        assertEquals(SceneUnderstandingEngine.VisualQueryType.FRONT, answer.getQueryType());
        assertTrue(answer.getUrduResponse().contains("لیپ ٹاپ"));
        assertTrue(answer.getUrduResponse().contains("موبائل فون"));
        assertTrue(answer.getRomanUrduResponse().contains("laptop"));
    }

    @Test
    public void testConversationalQnA_mereRightSideParKyaHai() {
        SceneUnderstandingEngine engine = new SceneUnderstandingEngine(null);

        List<DetectedItem> items = Collections.singletonList(
                new DetectedItem(new Rect(750, 200, 950, 800), "chair", 0.70f, ObjectAnnouncementFilter.SpatialDirection.RIGHT)
        );

        for (int i = 0; i < 5; i++) {
            engine.onFrameAnalyzed(items, Collections.emptyList(), 1000, 1000);
        }

        SceneUnderstandingEngine.SceneAnswer answer = engine.answerNaturalQuery("Mere right side par kya hai?");
        assertEquals(SceneUnderstandingEngine.VisualQueryType.RIGHT, answer.getQueryType());
        assertTrue(answer.getUrduResponse().contains("دائیں جانب"));
        assertTrue(answer.getUrduResponse().contains("کرسی"));
    }

    @Test
    public void testConversationalQnA_mereLeftSideParKyaHai() {
        SceneUnderstandingEngine engine = new SceneUnderstandingEngine(null);

        List<DetectedItem> items = Collections.singletonList(
                new DetectedItem(new Rect(50, 200, 250, 800), "bottle", 0.70f, ObjectAnnouncementFilter.SpatialDirection.LEFT)
        );

        for (int i = 0; i < 5; i++) {
            engine.onFrameAnalyzed(items, Collections.emptyList(), 1000, 1000);
        }

        SceneUnderstandingEngine.SceneAnswer answer = engine.answerNaturalQuery("Mere left side par kya hai?");
        assertEquals(SceneUnderstandingEngine.VisualQueryType.LEFT, answer.getQueryType());
        assertTrue(answer.getUrduResponse().contains("بائیں جانب"));
        assertTrue(answer.getUrduResponse().contains("پانی کی بوتل"));
    }

    @Test
    public void testConversationalQnA_yeKyaCheezHai_confidentVsUncertain() {
        SceneUnderstandingEngine engine = new SceneUnderstandingEngine(null);

        // 1. Confident center object (book in center of frame)
        List<DetectedItem> confidentItem = Collections.singletonList(
                new DetectedItem(new Rect(450, 450, 550, 550), "book", 0.75f, ObjectAnnouncementFilter.SpatialDirection.CENTER)
        );
        for (int i = 0; i < 5; i++) {
            engine.onFrameAnalyzed(confidentItem, Collections.emptyList(), 1000, 1000);
        }

        SceneUnderstandingEngine.SceneAnswer confidentAnswer = engine.answerNaturalQuery("Ye kya cheez hai?");
        assertEquals(SceneUnderstandingEngine.VisualQueryType.WHAT_IS_THIS, confidentAnswer.getQueryType());
        assertTrue("Must identify book", confidentAnswer.getUrduResponse().contains("کتاب معلوم ہوتا ہے"));

        // 2. Uncertain / Empty scene
        engine.reset();
        for (int i = 0; i < 5; i++) {
            engine.onFrameAnalyzed(Collections.emptyList(), Collections.emptyList(), 1000, 1000);
        }

        SceneUnderstandingEngine.SceneAnswer uncertainAnswer = engine.answerNaturalQuery("Ye kya hai?");
        assertTrue("Must state uncertain identification honestly",
                uncertainAnswer.getUrduResponse().contains("واضح شناخت نہیں ہو سکی"));
    }

    @Test
    public void testConversationalQnA_iskaRangKyaHai() {
        SceneUnderstandingEngine engine = new SceneUnderstandingEngine(null);

        // Center item with black dominant color
        DetectedItem blackLaptop = new DetectedItem(
                new Rect(400, 400, 600, 600),
                "laptop",
                0.80f,
                ObjectAnnouncementFilter.SpatialDirection.CENTER,
                ColorClassifier.BLACK,
                3
        );

        for (int i = 0; i < 5; i++) {
            engine.onFrameAnalyzed(Collections.singletonList(blackLaptop), Collections.emptyList(), 1000, 1000);
        }

        SceneUnderstandingEngine.SceneAnswer answer = engine.answerNaturalQuery("Iska rang kya hai?");
        assertEquals(SceneUnderstandingEngine.VisualQueryType.COLOR, answer.getQueryType());
        assertTrue("Must state black/kaala in Urdu", answer.getUrduResponse().contains("سیاہ"));
        assertTrue("Must state black/kaala in Roman", answer.getRomanUrduResponse().contains("kaala"));
    }

    @Test
    public void testScanAndTell_triggersFreshDescription() {
        AtomicInteger descriptionCount = new AtomicInteger(0);

        SceneUnderstandingEngine engine = new SceneUnderstandingEngine(new SceneUnderstandingEngine.SceneUnderstandingListener() {
            @Override
            public void onSceneDescriptionReady(@NonNull SceneSnapshot snapshot,
                                                 @NonNull String urduText,
                                                 @NonNull String romanUrduText,
                                                 @NonNull String englishText,
                                                 boolean isInitial) {
                descriptionCount.incrementAndGet();
            }

            @Override
            public void onQueryAnswered(@NonNull SceneUnderstandingEngine.SceneAnswer answer) {}

            @Override
            public void onStateChanged(@NonNull SceneUnderstandingEngine.State oldState,
                                       @NonNull SceneUnderstandingEngine.State newState) {}
        });

        List<DetectedItem> itemsScene1 = Collections.singletonList(
                new DetectedItem(new Rect(400, 400, 600, 600), "bottle", 0.70f, ObjectAnnouncementFilter.SpatialDirection.CENTER)
        );

        // Initial 5 frames -> 1 description
        for (int i = 0; i < 5; i++) {
            engine.onFrameAnalyzed(itemsScene1, Collections.emptyList(), 1000, 1000);
        }
        assertEquals(1, descriptionCount.get());

        // Invoke "Scan and tell"
        SceneUnderstandingEngine.SceneAnswer scanAnswer = engine.answerNaturalQuery("Scan and tell");
        assertEquals(SceneUnderstandingEngine.VisualQueryType.SCAN_AND_TELL, scanAnswer.getQueryType());
        assertEquals(SceneUnderstandingEngine.State.RESCANNING, engine.getCurrentState());

        // Feed new scene frames
        List<DetectedItem> itemsScene2 = Collections.singletonList(
                new DetectedItem(new Rect(400, 400, 600, 600), "book", 0.82f, ObjectAnnouncementFilter.SpatialDirection.CENTER)
        );
        for (int i = 0; i < 3; i++) {
            engine.onFrameAnalyzed(itemsScene2, Collections.emptyList(), 1000, 1000);
        }

        // Must have received second full scene description
        assertEquals(2, descriptionCount.get());
        assertEquals(SceneUnderstandingEngine.State.QUIET_MONITORING, engine.getCurrentState());
        assertTrue(engine.getCurrentSnapshot().generateCompleteUrduDescription().contains("کتاب"));
    }

    @Test
    public void testStopCommand_immediatelySilences() {
        SceneUnderstandingEngine engine = new SceneUnderstandingEngine(null);
        SceneUnderstandingEngine.SceneAnswer answer = engine.answerNaturalQuery("Stop");
        assertEquals(SceneUnderstandingEngine.VisualQueryType.STOP, answer.getQueryType());
        assertEquals("خاموش۔", answer.getUrduResponse());
    }

    @Test
    public void testColorClassifier_pureOnDevice() {
        // Black
        ColorClassifier.ColorResult black = ColorClassifier.classify(15, 15, 15);
        assertEquals(ColorClassifier.BLACK, black);

        // White
        ColorClassifier.ColorResult white = ColorClassifier.classify(240, 240, 240);
        assertEquals(ColorClassifier.WHITE, white);

        // Red
        ColorClassifier.ColorResult red = ColorClassifier.classify(220, 20, 20);
        assertEquals(ColorClassifier.RED, red);

        // Blue
        ColorClassifier.ColorResult blue = ColorClassifier.classify(20, 50, 230);
        assertEquals(ColorClassifier.BLUE, blue);

        // Green
        ColorClassifier.ColorResult green = ColorClassifier.classify(30, 210, 40);
        assertEquals(ColorClassifier.GREEN, green);

        // Yellow
        ColorClassifier.ColorResult yellow = ColorClassifier.classify(240, 230, 30);
        assertEquals(ColorClassifier.YELLOW, yellow);
    }

    @Test
    public void testCommandProcessor_routesVisualSceneQueries() {
        // Front query
        CommandResult front = commandProcessor.processCommand("Mere samne kya hai?");
        assertEquals(CommandAction.SCENE_QUERY_FRONT, front.getAction());

        // Right query
        CommandResult right = commandProcessor.processCommand("Mere right side par kya hai?");
        assertEquals(CommandAction.SCENE_QUERY_RIGHT, right.getAction());

        // Left query
        CommandResult left = commandProcessor.processCommand("Mere left side par kya hai?");
        assertEquals(CommandAction.SCENE_QUERY_LEFT, left.getAction());

        // What is this
        CommandResult what = commandProcessor.processCommand("Ye kya cheez hai?");
        assertEquals(CommandAction.SCENE_QUERY_WHAT_IS_THIS, what.getAction());

        // Color query
        CommandResult color = commandProcessor.processCommand("Iska rang kya hai?");
        assertEquals(CommandAction.SCENE_QUERY_COLOR, color.getAction());

        // Surroundings query
        CommandResult surroundings = commandProcessor.processCommand("Mere aas paas kya hai?");
        assertEquals(CommandAction.SCENE_QUERY_SURROUNDINGS, surroundings.getAction());

        // Scan and tell
        CommandResult scan = commandProcessor.processCommand("Scan and tell");
        assertEquals(CommandAction.SCENE_SCAN_AND_TELL, scan.getAction());

        // Stop
        CommandResult stop = commandProcessor.processCommand("Stop");
        assertEquals(CommandAction.STOP_SPEECH, stop.getAction());
    }
}
