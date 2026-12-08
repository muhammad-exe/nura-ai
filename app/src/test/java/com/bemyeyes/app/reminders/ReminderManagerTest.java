package com.bemyeyes.app.reminders;

import org.junit.Test;

import java.util.Calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for speech parsing and time extraction in ReminderManager.
 */
public class ReminderManagerTest {

    @Test
    public void testParseReminderEnglishAtTime() {
        String speech = "Remind me at 6 PM for a walk";
        ReminderItem item = ReminderManager.parseReminderFromSpeech(speech);

        assertNotNull("Item should not be null", item);
        assertTrue("Title should contain walk", item.getTitle().toLowerCase().contains("walk"));

        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(item.getTriggerTimeMillis());
        assertEquals("Hour should be 18 (6 PM)", 18, cal.get(Calendar.HOUR_OF_DAY));
        assertEquals("Minute should be 0", 0, cal.get(Calendar.MINUTE));
    }

    @Test
    public void testParseReminderUrduMorningMedicine() {
        String speech = "Kal subah 8 baje medicine yaad dilana";
        ReminderItem item = ReminderManager.parseReminderFromSpeech(speech);

        assertNotNull("Item should not be null", item);
        assertTrue("Title should contain medicine", item.getTitle().toLowerCase().contains("medicine"));

        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(item.getTriggerTimeMillis());
        assertEquals("Hour should be 8 AM", 8, cal.get(Calendar.HOUR_OF_DAY));
        assertEquals("Minute should be 0", 0, cal.get(Calendar.MINUTE));
    }

    @Test
    public void testParseReminderUrduEveningCall() {
        String speech = "Shaam 5:30 baje doctor ko call yaad dilana";
        ReminderItem item = ReminderManager.parseReminderFromSpeech(speech);

        assertNotNull("Item should not be null", item);
        assertTrue("Title should contain doctor", item.getTitle().toLowerCase().contains("doctor"));

        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(item.getTriggerTimeMillis());
        assertEquals("Hour should be 17 (5 PM)", 17, cal.get(Calendar.HOUR_OF_DAY));
        assertEquals("Minute should be 30", 30, cal.get(Calendar.MINUTE));
    }

    @Test
    public void testParseReminderTomorrowMorning() {
        String speech = "Remind me tomorrow at 9 AM to take vitamins";
        ReminderItem item = ReminderManager.parseReminderFromSpeech(speech);

        assertNotNull("Item should not be null", item);
        assertTrue("Title should contain vitamins", item.getTitle().toLowerCase().contains("vitamins"));

        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(item.getTriggerTimeMillis());
        assertEquals("Hour should be 9 AM", 9, cal.get(Calendar.HOUR_OF_DAY));
        assertEquals("Minute should be 0", 0, cal.get(Calendar.MINUTE));
    }

    @Test
    public void testConfirmationPromptGeneration() {
        String speech = "Kal subah 10 baje meeting yaad dilana";
        ReminderItem item = ReminderManager.parseReminderFromSpeech(speech);

        assertNotNull(item);
        String prompt = item.getConfirmationPrompt();
        assertTrue("Confirmation prompt should mention title", prompt.toLowerCase().contains("meeting"));
        assertTrue("Confirmation prompt should ask confirmation", prompt.contains("Kya main yeh reminder set kar doon?"));
    }
}
