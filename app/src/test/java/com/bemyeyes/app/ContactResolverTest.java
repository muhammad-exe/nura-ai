package com.bemyeyes.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.bemyeyes.app.utils.ContactResolver;
import com.bemyeyes.app.utils.ContactResolver.ContactRecord;
import com.bemyeyes.app.utils.ContactResolver.ContactResolution;
import com.bemyeyes.app.utils.ContactResolver.PhoneNumberEntry;
import com.bemyeyes.app.utils.ContactResolver.ResolutionStatus;
import com.bemyeyes.app.voice.CommandAction;
import com.bemyeyes.app.voice.CommandProcessor;
import com.bemyeyes.app.voice.CommandResult;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Unit tests verifying ContactResolver and its integration with CommandProcessor.
 *
 * Covers:
 * 1. Exact contact match
 * 2. Partial contact match
 * 3. No match handling
 * 4. Duplicate contact name disambiguation
 * 5. Multiple phone numbers per contact handling
 * 6. Spelled-out name input resolution
 * 7. Direct spoken phone number extraction
 * 8. CommandProcessor Stage 1 safety (no phone call placed)
 */
public class ContactResolverTest {

    private ContactResolver contactResolver;
    private CommandProcessor commandProcessor;

    @Before
    public void setUp() {
        contactResolver = new ContactResolver();

        List<ContactRecord> testContacts = new ArrayList<>();

        // 1. Single number contact: Fizza
        testContacts.add(new ContactRecord("1", "Fizza", Collections.singletonList(
                new PhoneNumberEntry("+923001112233", "Mobile")
        )));

        // 2. Multi-word contact: Usman Tariq
        testContacts.add(new ContactRecord("2", "Usman Tariq", Collections.singletonList(
                new PhoneNumberEntry("+923214445566", "Mobile")
        )));

        // 3. Multi-number contact: Sarah Ahmad (Mobile + Work)
        testContacts.add(new ContactRecord("3", "Sarah Ahmad", Arrays.asList(
                new PhoneNumberEntry("+923337778899", "Mobile"),
                new PhoneNumberEntry("+924235551234", "Work")
        )));

        // 4. Duplicate names: Two distinct contacts both named "Ali Khan"
        testContacts.add(new ContactRecord("4", "Ali Khan", Collections.singletonList(
                new PhoneNumberEntry("+923009990001", "Mobile")
        )));
        testContacts.add(new ContactRecord("5", "Ali Khan", Collections.singletonList(
                new PhoneNumberEntry("+923009990002", "Home")
        )));

        // 5. Contact with Roman Urdu pronunciation variation: Hamza
        testContacts.add(new ContactRecord("6", "Hamza", Collections.singletonList(
                new PhoneNumberEntry("+923456789012", "Mobile")
        )));

        contactResolver.setContacts(testContacts);
        commandProcessor = new CommandProcessor(contactResolver);
    }

    // --- 1. Exact Name Matching ---

    @Test
    public void testExactContactMatch() {
        ContactResolution resolution = contactResolver.resolve("Fizza");

        assertEquals(ResolutionStatus.EXACT_MATCH, resolution.getStatus());
        assertTrue(resolution.isSuccess());
        assertNotNull(resolution.getMatchedContact());
        assertEquals("Fizza", resolution.getMatchedContact().getDisplayName());
        assertEquals("+923001112233", resolution.getMatchedContact().getPrimaryNumber().getNumber());
        assertTrue(resolution.getSpokenFeedback().contains("Fizza"));
    }

    @Test
    public void testExactContactMatchCaseInsensitive() {
        ContactResolution resolution = contactResolver.resolve("fizza");

        assertEquals(ResolutionStatus.EXACT_MATCH, resolution.getStatus());
        assertTrue(resolution.isSuccess());
        assertEquals("Fizza", resolution.getMatchedContact().getDisplayName());
    }

    @Test
    public void testExactMatchWithUrduSuffix() {
        // In spoken Urdu, user often says "Hamza ko" or "Fizza ko"
        ContactResolution resolution = contactResolver.resolve("Hamza ko");

        assertEquals(ResolutionStatus.EXACT_MATCH, resolution.getStatus());
        assertEquals("Hamza", resolution.getMatchedContact().getDisplayName());
    }

    // --- 2. Partial Name Matching ---

    @Test
    public void testPartialMatchFirstName() {
        // "Usman" should partially match "Usman Tariq"
        ContactResolution resolution = contactResolver.resolve("Usman");

        assertEquals(ResolutionStatus.EXACT_MATCH, resolution.getStatus());
        assertEquals("Usman Tariq", resolution.getMatchedContact().getDisplayName());
        assertEquals("+923214445566", resolution.getMatchedContact().getPrimaryNumber().getNumber());
    }

    @Test
    public void testPartialMatchLastName() {
        // "Tariq" should match "Usman Tariq"
        ContactResolution resolution = contactResolver.resolve("Tariq");

        assertEquals(ResolutionStatus.EXACT_MATCH, resolution.getStatus());
        assertEquals("Usman Tariq", resolution.getMatchedContact().getDisplayName());
    }

    // --- 3. No Match Handling ---

    @Test
    public void testNoMatchContact() {
        ContactResolution resolution = contactResolver.resolve("Zainab Bilquis");

        assertEquals(ResolutionStatus.NO_MATCH, resolution.getStatus());
        assertFalse(resolution.isSuccess());
        assertNull(resolution.getMatchedContact());
        assertTrue(resolution.getSpokenFeedback().contains("No contact found"));
    }

    @Test
    public void testEmptyQuery() {
        ContactResolution resolution = contactResolver.resolve("");

        assertEquals(ResolutionStatus.NO_MATCH, resolution.getStatus());
        assertFalse(resolution.isSuccess());
    }

    @Test
    public void testNullQuery() {
        ContactResolution resolution = contactResolver.resolve(null);

        assertEquals(ResolutionStatus.NO_MATCH, resolution.getStatus());
        assertFalse(resolution.isSuccess());
    }

    // --- 4. Duplicate Contact Names (Ambiguity Disambiguation) ---

    @Test
    public void testDuplicateContactNames() {
        ContactResolution resolution = contactResolver.resolve("Ali Khan");

        assertEquals(ResolutionStatus.AMBIGUOUS_CONTACTS, resolution.getStatus());
        assertFalse(resolution.isSuccess());
        assertEquals(2, resolution.getCandidates().size());
        assertTrue(resolution.getSpokenFeedback().contains("Found 2 contacts"));
        assertTrue(resolution.getSpokenFeedback().contains("Which one would you like"));
    }

    // --- 5. Multiple Phone Numbers Per Contact ---

    @Test
    public void testMultipleNumbersPerContact() {
        ContactResolution resolution = contactResolver.resolve("Sarah Ahmad");

        assertEquals(ResolutionStatus.MULTIPLE_NUMBERS, resolution.getStatus());
        assertFalse(resolution.isSuccess());
        assertNotNull(resolution.getMatchedContact());
        assertEquals(2, resolution.getMatchedContact().getPhoneNumbers().size());

        // Spoken prompt should mention number count, labels (Mobile, Work) and last 4 digits
        String feedback = resolution.getSpokenFeedback();
        assertTrue(feedback.contains("Sarah Ahmad has 2 phone numbers"));
        assertTrue(feedback.contains("Mobile ending in 8899"));
        assertTrue(feedback.contains("Work ending in 1234"));
        assertTrue(feedback.contains("Which number would you like?"));
    }

    // --- 6. Spelled-Out Input Handling ---

    @Test
    public void testSpellingCollapseUtility() {
        assertEquals("fizza", contactResolver.tryCollapseSpelling("f i z z a"));
        assertEquals("ali", contactResolver.tryCollapseSpelling("a - l - i"));
        assertNull(contactResolver.tryCollapseSpelling("regular contact"));
        assertNull(contactResolver.tryCollapseSpelling("f"));
    }

    @Test
    public void testSpelledNameResolution() {
        ContactResolution resolution = contactResolver.resolve("f i z z a");

        assertEquals(ResolutionStatus.EXACT_MATCH, resolution.getStatus());
        assertEquals("Fizza", resolution.getMatchedContact().getDisplayName());
    }

    // --- 7. Direct Phone Number Extraction ---

    @Test
    public void testExtractDirectRawNumber() {
        String number = contactResolver.extractDirectPhoneNumber("03001234567");
        assertEquals("03001234567", number);
    }

    @Test
    public void testExtractDirectNumberWithSpaces() {
        String number = contactResolver.extractDirectPhoneNumber("0300 123 4567");
        assertEquals("03001234567", number);
    }

    @Test
    public void testExtractDirectInternationalNumber() {
        String number = contactResolver.extractDirectPhoneNumber("+92 300 1234567");
        assertEquals("+923001234567", number);
    }

    @Test
    public void testExtractSpokenDigits() {
        // "zero three zero zero one two three four five six seven"
        String number = contactResolver.extractDirectPhoneNumber("zero three zero zero one two three four five six seven");
        assertEquals("03001234567", number);
    }

    @Test
    public void testExtractUrduSpokenDigits() {
        // "sifar teen sifar sifar ek do teen char panch che sat"
        String number = contactResolver.extractDirectPhoneNumber("sifar teen sifar sifar ek do teen char panch che sat");
        assertEquals("03001234567", number);
    }

    @Test
    public void testDirectPhoneNumberResolution() {
        ContactResolution resolution = contactResolver.resolve("03001234567");

        assertEquals(ResolutionStatus.DIRECT_PHONE_NUMBER, resolution.getStatus());
        assertTrue(resolution.isSuccess());
        assertEquals("03001234567", resolution.getDirectPhoneNumber());
        assertTrue(resolution.getSpokenFeedback().contains("03001234567"));
    }

    // --- 8. CommandProcessor Integration & Stage 1 Call Safety ---

    @Test
    public void testCommandProcessorCallContactExactMatch() {
        CommandResult result = commandProcessor.processCommand("Call Fizza");

        assertEquals(CommandAction.PHONE_CALL, result.getAction());
        assertEquals("Fizza", result.getEntityName());
        assertEquals("contact_resolved", result.getEntityType());
        assertTrue(result.getFeedbackMessage().contains("Contact resolved: Fizza"));
        // CRITICAL STAGE 1 SAFETY CHECK:
        assertTrue(result.getFeedbackMessage().contains("Stage 1 validation: No call placed"));
        assertNull(result.getTargetActivity());
        assertNull(result.getDirectAction());
    }

    @Test
    public void testCommandProcessorCallContactUrduPhrasing() {
        CommandResult result = commandProcessor.processCommand("Fizza ko call karo");

        assertEquals(CommandAction.PHONE_CALL, result.getAction());
        assertEquals("Fizza", result.getEntityName());
        assertEquals("contact_resolved", result.getEntityType());
        assertTrue(result.getFeedbackMessage().contains("Fizza"));
        assertTrue(result.getFeedbackMessage().contains("No call placed"));
    }

    @Test
    public void testCommandProcessorCallDirectPhoneNumber() {
        CommandResult result = commandProcessor.processCommand("Call 03001234567");

        assertEquals(CommandAction.PHONE_CALL, result.getAction());
        assertEquals("03001234567", result.getEntityName());
        assertEquals("direct_number", result.getEntityType());
        assertTrue(result.getFeedbackMessage().contains("Recognized direct phone number: 03001234567"));
        assertTrue(result.getFeedbackMessage().contains("No call placed"));
    }

    @Test
    public void testCommandProcessorCallMultiNumberContact() {
        CommandResult result = commandProcessor.processCommand("Call Sarah Ahmad");

        assertEquals(CommandAction.PHONE_CALL, result.getAction());
        assertEquals("Sarah Ahmad", result.getEntityName());
        assertEquals("multiple_numbers", result.getEntityType());
        assertTrue(result.getFeedbackMessage().contains("Sarah Ahmad has 2 phone numbers"));
    }

    @Test
    public void testCommandProcessorCallDuplicateContact() {
        CommandResult result = commandProcessor.processCommand("Call Ali Khan");

        assertEquals(CommandAction.PHONE_CALL, result.getAction());
        assertEquals("ambiguous_contacts", result.getEntityType());
        assertTrue(result.getFeedbackMessage().contains("Found 2 contacts"));
    }

    @Test
    public void testCommandProcessorCallUnknownContact() {
        CommandResult result = commandProcessor.processCommand("Call Zoya");

        assertEquals(CommandAction.PHONE_CALL, result.getAction());
        assertFalse(result.isSuccess());
        assertTrue(result.getFeedbackMessage().contains("No contact found for"));
    }
}
