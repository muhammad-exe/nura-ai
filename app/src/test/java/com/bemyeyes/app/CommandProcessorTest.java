package com.bemyeyes.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.bemyeyes.app.activities.EmergencyActivity;
import com.bemyeyes.app.activities.HistoryActivity;
import com.bemyeyes.app.activities.MainActivity;
import com.bemyeyes.app.activities.ObjectDetectionActivity;
import com.bemyeyes.app.activities.ReaderActivity;
import com.bemyeyes.app.activities.RemindersActivity;
import com.bemyeyes.app.activities.SettingsActivity;
import com.bemyeyes.app.voice.AppLauncherManager;
import com.bemyeyes.app.voice.CommandAction;
import com.bemyeyes.app.voice.CommandProcessor;
import com.bemyeyes.app.voice.CommandResult;

import org.junit.Before;
import org.junit.Test;

/**
 * Unit tests verifying multilingual command processing, bilingual routing,
 * entity extraction, context-aware follow-ups, and confirmation safety.
 */
public class CommandProcessorTest {

    private CommandProcessor processor;

    @Before
    public void setUp() {
        processor = new CommandProcessor();
    }

    // --- 1. Core Feature 1 In-App Regression Tests ---

    @Test
    public void testCommandOpenReader() {
        CommandResult result = processor.processCommand("Open reader");
        assertEquals(CommandAction.OPEN_READER, result.getAction());
        assertTrue(result.isSuccess());
        assertEquals(ReaderActivity.class, result.getTargetActivity());
    }

    @Test
    public void testCommandOpenSmartReader() {
        CommandResult result = processor.processCommand("Open smart reader");
        assertEquals(CommandAction.OPEN_SMART_READER, result.getAction());
        assertTrue(result.isSuccess());
        assertEquals(ReaderActivity.class, result.getTargetActivity());
    }

    @Test
    public void testCommandOpenObjectDetection() {
        CommandResult result = processor.processCommand("Open object detection");
        assertEquals(CommandAction.OPEN_OBJECT_DETECTION, result.getAction());
        assertTrue(result.isSuccess());
        assertEquals(ObjectDetectionActivity.class, result.getTargetActivity());
    }

    @Test
    public void testCommandCreateReminder() {
        CommandResult result = processor.processCommand("Create reminder");
        assertEquals(CommandAction.CREATE_REMINDER, result.getAction());
        assertTrue(result.isSuccess());
        assertEquals(RemindersActivity.class, result.getTargetActivity());
    }

    @Test
    public void testCommandEmergencyHelpSafety() {
        CommandResult result = processor.processCommand("Emergency help");
        assertEquals(CommandAction.EMERGENCY_HELP, result.getAction());
        assertTrue(result.isSuccess());
        assertEquals(EmergencyActivity.class, result.getTargetActivity());
        assertTrue("Emergency workflow must require confirmation before dispatch", result.requiresConfirmation());
    }

    @Test
    public void testCommandGoToSettings() {
        CommandResult result = processor.processCommand("Go to settings");
        assertEquals(CommandAction.GO_TO_SETTINGS, result.getAction());
        assertTrue(result.isSuccess());
        assertEquals(SettingsActivity.class, result.getTargetActivity());
    }

    @Test
    public void testCommandOpenHistory() {
        CommandResult result = processor.processCommand("Open history");
        assertEquals(CommandAction.OPEN_HISTORY, result.getAction());
        assertTrue(result.isSuccess());
        assertEquals(HistoryActivity.class, result.getTargetActivity());
    }

    @Test
    public void testCommandWhatCanYouDo() {
        CommandResult result = processor.processCommand("What can you do?");
        assertEquals(CommandAction.WHAT_CAN_YOU_DO, result.getAction());
        assertTrue(result.isSuccess());
        assertFalse(result.isNavigation());
    }

    @Test
    public void testCommandHelp() {
        CommandResult result = processor.processCommand("Help");
        assertEquals(CommandAction.HELP, result.getAction());
        assertTrue(result.isSuccess());
    }

    @Test
    public void testCommandGoHome() {
        CommandResult result = processor.processCommand("Go home");
        assertEquals(CommandAction.GO_HOME, result.getAction());
        assertTrue(result.isSuccess());
        assertEquals(MainActivity.class, result.getTargetActivity());
    }

    // --- 2. Advanced Bilingual & Urdu Script Commands ---

    @Test
    public void testBilingualInAppCommands() {
        // "Reader kholo"
        CommandResult r1 = processor.processCommand("Reader kholo");
        assertEquals(CommandAction.OPEN_READER, r1.getAction());

        // "Meri saved documents kholo"
        CommandResult r2 = processor.processCommand("Meri saved documents kholo");
        assertEquals(CommandAction.OPEN_HISTORY, r2.getAction());

        // "Aaj ka reminder batao"
        CommandResult r3 = processor.processCommand("Aaj ka reminder batao");
        assertEquals(CommandAction.CREATE_REMINDER, r3.getAction());
    }

    @Test
    public void testExternalAppLaunching() {
        // WhatsApp variations: English, Roman Urdu, Urdu script
        CommandResult w1 = processor.processCommand("WhatsApp kholo");
        assertEquals(CommandAction.LAUNCH_EXTERNAL_APP, w1.getAction());
        assertEquals("whatsapp", w1.getEntityName());

        CommandResult w2 = processor.processCommand("WhatsApp open karo");
        assertEquals(CommandAction.LAUNCH_EXTERNAL_APP, w2.getAction());

        CommandResult w3 = processor.processCommand("واٹس ایپ کھولو");
        assertEquals(CommandAction.LAUNCH_EXTERNAL_APP, w3.getAction());
        assertEquals("whatsapp", w3.getEntityName());

        // Instagram
        CommandResult i1 = processor.processCommand("Instagram chala do");
        assertEquals(CommandAction.LAUNCH_EXTERNAL_APP, i1.getAction());
        assertEquals("instagram", i1.getEntityName());

        CommandResult i2 = processor.processCommand("انسٹاگرام کھول دو");
        assertEquals(CommandAction.LAUNCH_EXTERNAL_APP, i2.getAction());
        assertEquals("instagram", i2.getEntityName());

        // YouTube
        CommandResult y1 = processor.processCommand("YouTube kholo");
        assertEquals(CommandAction.LAUNCH_EXTERNAL_APP, y1.getAction());
        assertEquals("youtube", y1.getEntityName());

        // Google Maps
        CommandResult m1 = processor.processCommand("Google Maps chalao");
        assertEquals(CommandAction.NAVIGATE_MAPS, m1.getAction());
    }

    @Test
    public void testTorchControl() {
        CommandResult t1 = processor.processCommand("Torch on karo");
        assertEquals(CommandAction.DEVICE_TORCH, t1.getAction());
        assertEquals("on", t1.getEntityType());

        CommandResult t2 = processor.processCommand("Torch off karo");
        assertEquals(CommandAction.DEVICE_TORCH, t2.getAction());
        assertEquals("off", t2.getEntityType());

        CommandResult t3 = processor.processCommand("ٹارچ آن کرو");
        assertEquals(CommandAction.DEVICE_TORCH, t3.getAction());
        assertEquals("on", t3.getEntityType());
    }

    @Test
    public void testMapsDestinationDirections() {
        CommandResult result = processor.processCommand("Mujhe ghar ka rasta dikhao");
        assertEquals(CommandAction.NAVIGATE_MAPS, result.getAction());
        assertEquals("ghar", result.getEntityName());
    }

    @Test
    public void testWhatsAppMessagingConfirmationGate() {
        CommandResult result = processor.processCommand("Ali ko WhatsApp par message karo");
        assertEquals(CommandAction.WHATSAPP_MESSAGE, result.getAction());
        assertEquals("ali", result.getEntityName());
        assertTrue("Messaging must require confirmation", result.requiresConfirmation());
    }

    @Test
    public void testConversationalFollowUpContext() {
        // Step 1: User opens YouTube
        CommandResult step1 = processor.processCommand("YouTube kholo");
        assertEquals(CommandAction.LAUNCH_EXTERNAL_APP, step1.getAction());
        assertEquals("youtube", step1.getEntityName());

        // Step 2: Context-aware follow-up command
        CommandResult step2 = processor.processCommand("Ab cricket search karo");
        assertEquals(CommandAction.SEARCH_YOUTUBE, step2.getAction());
        assertEquals("cricket", step2.getEntityName());
    }

    @Test
    public void testConversationalCancellation() {
        CommandResult c1 = processor.processCommand("Ruko");
        assertEquals(CommandAction.CANCEL_ACTION, c1.getAction());

        CommandResult c2 = processor.processCommand("Cancel");
        assertEquals(CommandAction.CANCEL_ACTION, c2.getAction());

        CommandResult c3 = processor.processCommand("Band karo");
        assertEquals(CommandAction.CANCEL_ACTION, c3.getAction());

        CommandResult c4 = processor.processCommand("منسوخ کرو");
        assertEquals(CommandAction.CANCEL_ACTION, c4.getAction());
    }

    @Test
    public void testEmptySpeechInput() {
        CommandResult emptyResult = processor.processCommand("");
        assertEquals(CommandAction.EMPTY, emptyResult.getAction());
        assertFalse(emptyResult.isSuccess());

        CommandResult nullResult = processor.processCommand(null);
        assertEquals(CommandAction.EMPTY, nullResult.getAction());
        assertFalse(nullResult.isSuccess());
    }

    @Test
    public void testSmartReaderVoiceCommands() {
        CommandResult r1 = processor.processCommand("Scan page");
        assertEquals(CommandAction.READER_SCAN_PAGE, r1.getAction());

        CommandResult r2 = processor.processCommand("Read main content");
        assertEquals(CommandAction.READER_READ_MAIN, r2.getAction());

        CommandResult r3 = processor.processCommand("Read full page");
        assertEquals(CommandAction.READER_READ_FULL, r3.getAction());

        CommandResult r4 = processor.processCommand("Pause reading");
        assertEquals(CommandAction.READER_PAUSE, r4.getAction());

        CommandResult r5 = processor.processCommand("Resume reading");
        assertEquals(CommandAction.READER_RESUME, r5.getAction());

        CommandResult r6 = processor.processCommand("Stop reading");
        assertEquals(CommandAction.READER_STOP, r6.getAction());

        CommandResult r7 = processor.processCommand("Repeat paragraph");
        assertEquals(CommandAction.READER_REPEAT, r7.getAction());

        CommandResult r8 = processor.processCommand("Next paragraph");
        assertEquals(CommandAction.READER_NEXT_PARAGRAPH, r8.getAction());

        CommandResult r9 = processor.processCommand("Previous paragraph");
        assertEquals(CommandAction.READER_PREVIOUS_PARAGRAPH, r9.getAction());
    }

    @Test
    public void testVisualSceneUnderstandingQueries() {
        CommandResult q1 = processor.processCommand("Samne kya hai");
        assertEquals(CommandAction.SCENE_QUERY_FRONT, q1.getAction());

        CommandResult q2 = processor.processCommand("Dayen kya hai");
        assertEquals(CommandAction.SCENE_QUERY_RIGHT, q2.getAction());

        CommandResult q3 = processor.processCommand("Bayen kya hai");
        assertEquals(CommandAction.SCENE_QUERY_LEFT, q3.getAction());

        CommandResult q4 = processor.processCommand("Ye kya hai");
        assertEquals(CommandAction.SCENE_QUERY_WHAT_IS_THIS, q4.getAction());

        CommandResult q5 = processor.processCommand("As paas kya hai");
        assertEquals(CommandAction.SCENE_QUERY_SURROUNDINGS, q5.getAction());
    }
}
