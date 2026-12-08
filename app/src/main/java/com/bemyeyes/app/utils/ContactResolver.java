package com.bemyeyes.app.utils;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.util.Log;

import com.bemyeyes.app.dsa.CustomTrie;
import com.bemyeyes.app.voice.BilingualNormalizer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Universal Contact Resolver for BeMyEyes.
 *
 * Integrates Android ContactsContract with CustomTrie to support:
 * - Exact and partial name search over all saved contacts
 * - Roman Urdu and English phonetic matching
 * - Ambiguous contact name resolution and spelling input disambiguation
 * - Multi-number detection per contact with type labels (Mobile, Home, Work)
 * - Direct spoken phone number extraction
 *
 * Stage 1 Safety: Resolves entities and provides spoken clarification prompts;
 * NEVER initiates calls.
 */
public class ContactResolver {

    private static final String TAG = "ContactResolver";

    public static class PhoneNumberEntry {
        private final String number;
        private final String typeLabel;

        public PhoneNumberEntry(String number, String typeLabel) {
            this.number = (number != null) ? number.trim() : "";
            this.typeLabel = (typeLabel != null) ? typeLabel.trim() : "Phone";
        }

        public String getNumber() {
            return number;
        }

        public String getTypeLabel() {
            return typeLabel;
        }

        public String getLastFourDigits() {
            String digits = number.replaceAll("[^0-9]", "");
            if (digits.length() <= 4) {
                return digits;
            }
            return digits.substring(digits.length() - 4);
        }
    }

    public static class ContactRecord {
        private final String id;
        private final String displayName;
        private final List<PhoneNumberEntry> phoneNumbers;

        public ContactRecord(String id, String displayName, List<PhoneNumberEntry> phoneNumbers) {
            this.id = id;
            this.displayName = displayName;
            this.phoneNumbers = (phoneNumbers != null) ? phoneNumbers : new ArrayList<>();
        }

        public String getId() {
            return id;
        }

        public String getDisplayName() {
            return displayName;
        }

        public List<PhoneNumberEntry> getPhoneNumbers() {
            return phoneNumbers;
        }

        public boolean hasMultipleNumbers() {
            return phoneNumbers.size() > 1;
        }

        public PhoneNumberEntry getPrimaryNumber() {
            return phoneNumbers.isEmpty() ? null : phoneNumbers.get(0);
        }
    }

    public enum ResolutionStatus {
        EXACT_MATCH,
        MULTIPLE_NUMBERS,
        AMBIGUOUS_CONTACTS,
        DIRECT_PHONE_NUMBER,
        NO_MATCH
    }

    public static class ContactResolution {
        private final ResolutionStatus status;
        private final ContactRecord matchedContact;
        private final List<ContactRecord> candidates;
        private final String directPhoneNumber;
        private final String spokenFeedback;

        public ContactResolution(
                ResolutionStatus status,
                ContactRecord matchedContact,
                List<ContactRecord> candidates,
                String directPhoneNumber,
                String spokenFeedback
        ) {
            this.status = status;
            this.matchedContact = matchedContact;
            this.candidates = (candidates != null) ? candidates : new ArrayList<>();
            this.directPhoneNumber = directPhoneNumber;
            this.spokenFeedback = spokenFeedback;
        }

        public ResolutionStatus getStatus() {
            return status;
        }

        public ContactRecord getMatchedContact() {
            return matchedContact;
        }

        public List<ContactRecord> getCandidates() {
            return candidates;
        }

        public String getDirectPhoneNumber() {
            return directPhoneNumber;
        }

        public String getSpokenFeedback() {
            return spokenFeedback;
        }

        public boolean isSuccess() {
            return status == ResolutionStatus.EXACT_MATCH || status == ResolutionStatus.DIRECT_PHONE_NUMBER;
        }
    }

    private final List<ContactRecord> allContacts = new ArrayList<>();
    private final Map<String, List<ContactRecord>> contactsByNameIndex = new HashMap<>();
    private final CustomTrie contactTrie = new CustomTrie();

    public ContactResolver() {
    }

    /**
     * Loads contacts from custom list (for testing and manual provisioning).
     */
    public synchronized void setContacts(List<ContactRecord> contacts) {
        allContacts.clear();
        contactsByNameIndex.clear();
        contactTrie.clear();

        if (contacts != null) {
            for (ContactRecord record : contacts) {
                addContactRecord(record);
            }
        }
    }

    /**
     * Loads all saved contacts from Android device ContactsContract provider.
     */
    public synchronized boolean loadDeviceContacts(Context context) {
        if (context == null) return false;

        allContacts.clear();
        contactsByNameIndex.clear();
        contactTrie.clear();

        ContentResolver resolver = context.getContentResolver();
        Uri uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI;
        String[] projection = {
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL
        };

        Map<String, Map<String, Object>> contactMap = new HashMap<>();

        try (Cursor cursor = resolver.query(uri, projection, null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC")) {
            if (cursor == null) {
                return false;
            }

            int idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID);
            int nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME);
            int numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
            int typeIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE);
            int labelIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL);

            while (cursor.moveToNext()) {
                String id = cursor.getString(idIdx);
                String name = cursor.getString(nameIdx);
                String number = cursor.getString(numIdx);
                int type = cursor.getInt(typeIdx);
                String customLabel = cursor.getString(labelIdx);

                if (name == null || number == null) continue;

                String typeLabel = resolvePhoneTypeLabel(context, type, customLabel);

                Map<String, Object> data = contactMap.get(id);
                if (data == null) {
                    data = new HashMap<>();
                    data.put("id", id);
                    data.put("name", name);
                    data.put("numbers", new ArrayList<PhoneNumberEntry>());
                    contactMap.put(id, data);
                }

                @SuppressWarnings("unchecked")
                List<PhoneNumberEntry> numbers = (List<PhoneNumberEntry>) data.get("numbers");
                numbers.add(new PhoneNumberEntry(number, typeLabel));
            }

            for (Map<String, Object> data : contactMap.values()) {
                String id = (String) data.get("id");
                String name = (String) data.get("name");
                @SuppressWarnings("unchecked")
                List<PhoneNumberEntry> numbers = (List<PhoneNumberEntry>) data.get("numbers");
                addContactRecord(new ContactRecord(id, name, numbers));
            }

            Log.i(TAG, "Successfully indexed " + allContacts.size() + " device contacts into CustomTrie");
            return true;
        } catch (SecurityException e) {
            Log.e(TAG, "READ_CONTACTS permission not granted", e);
            return false;
        } catch (Exception e) {
            Log.e(TAG, "Failed to read contacts", e);
            return false;
        }
    }

    private void addContactRecord(ContactRecord record) {
        allContacts.add(record);
        String normalizedName = normalizeContactName(record.getDisplayName());

        List<ContactRecord> list = contactsByNameIndex.get(normalizedName);
        if (list == null) {
            list = new ArrayList<>();
            contactsByNameIndex.put(normalizedName, list);
        }
        list.add(record);

        // Index full name into CustomTrie
        contactTrie.insert(normalizedName, record.getId(), record.getDisplayName(), normalizedName);

        // Index individual name tokens (e.g. "Fizza" and "Ali")
        String[] parts = normalizedName.split(" ");
        for (String part : parts) {
            if (part.length() >= 2) {
                contactTrie.insert(part, record.getId(), record.getDisplayName(), normalizedName);
            }
        }
    }

    /**
     * Resolves contact from spoken speech query, supporting:
     * - Spoken phone numbers (e.g. "0300 1234567")
     * - Spelled out names (e.g. "F - I - Z - Z - A")
     * - Exact & partial contact names
     * - Duplicate and multi-number disambiguation
     */
    public synchronized ContactResolution resolve(String speechQuery) {
        if (speechQuery == null || speechQuery.trim().isEmpty()) {
            return new ContactResolution(
                    ResolutionStatus.NO_MATCH, null, null, null,
                    "No contact name or phone number was heard. (کوئی نام یا نمبر سنائی نہیں دیا)"
            );
        }

        // 1. Direct phone number check
        String directDigits = extractDirectPhoneNumber(speechQuery);
        if (directDigits != null) {
            return new ContactResolution(
                    ResolutionStatus.DIRECT_PHONE_NUMBER, null, null, directDigits,
                    "Phone number recognized: " + directDigits + ". (فون نمبر موصول ہوا)"
            );
        }

        // 2. Check for spelled-out letters (e.g., "F I Z Z A" or "A - L - I" or "eff eye zee zee ay")
        String collapsedSpelling = tryCollapseSpelling(speechQuery);
        if (collapsedSpelling != null) {
            return resolveSpelling(speechQuery);
        }

        String candidateQuery = speechQuery;
        String normalizedQuery = normalizeContactName(candidateQuery);
        if (normalizedQuery.isEmpty()) {
            return new ContactResolution(
                    ResolutionStatus.NO_MATCH, null, null, null,
                    "Please specify a contact name or phone number."
            );
        }

        // 3. Search exact and partial matches
        List<ContactRecord> exactMatches = contactsByNameIndex.get(normalizedQuery);
        if (exactMatches != null && exactMatches.size() > 1) {
            // Duplicate contacts sharing identical display name
            return buildAmbiguousResolution(exactMatches, normalizedQuery);
        }

        // Search partial / prefix matches across all loaded contacts
        List<ContactRecord> partialMatches = new ArrayList<>();
        for (ContactRecord record : allContacts) {
            String contactNorm = normalizeContactName(record.getDisplayName());
            if (contactNorm.isEmpty()) {
                continue;
            }
            if (contactNorm.equals(normalizedQuery) || contactNorm.startsWith(normalizedQuery + " ") || contactNorm.contains(normalizedQuery)) {
                if (!partialMatches.contains(record)) {
                    partialMatches.add(record);
                }
            } else {
                // Word-level partial match (e.g. query "Fizza" matches "Fizza Khan")
                String[] words = contactNorm.split(" ");
                for (String w : words) {
                    if (w.startsWith(normalizedQuery) || (normalizedQuery.startsWith(w) && w.length() >= 3)) {
                        if (!partialMatches.contains(record)) {
                            partialMatches.add(record);
                        }
                        break;
                    }
                }
            }
        }

        if (partialMatches.size() == 1) {
            ContactRecord contact = partialMatches.get(0);
            if (contact.hasMultipleNumbers()) {
                return buildMultiNumberResolution(contact);
            }
            String phone = (contact.getPrimaryNumber() != null) ? contact.getPrimaryNumber().getNumber() : "";
            return new ContactResolution(
                    ResolutionStatus.EXACT_MATCH, contact, partialMatches, phone,
                    "Found " + contact.getDisplayName() + " at " + phone + "."
            );
        } else if (partialMatches.size() > 1) {
            return buildAmbiguousResolution(partialMatches, normalizedQuery);
        }

        return new ContactResolution(
                ResolutionStatus.NO_MATCH, null, null, null,
                "No contact found for \"" + speechQuery.trim() + "\". Please check name or spell it out."
        );
    }

    private ContactResolution buildMultiNumberResolution(ContactRecord contact) {
        StringBuilder sb = new StringBuilder();
        sb.append(contact.getDisplayName()).append(" has ").append(contact.getPhoneNumbers().size()).append(" phone numbers: ");
        for (int i = 0; i < contact.getPhoneNumbers().size(); i++) {
            PhoneNumberEntry entry = contact.getPhoneNumbers().get(i);
            sb.append(entry.getTypeLabel()).append(" ending in ").append(entry.getLastFourDigits());
            if (i < contact.getPhoneNumbers().size() - 1) {
                sb.append(", ");
            }
        }
        sb.append(". Which number would you like? (کون سے نمبر پر رابطہ کرنا چاہتے ہیں؟)");

        return new ContactResolution(
                ResolutionStatus.MULTIPLE_NUMBERS, contact, Collections.singletonList(contact), null,
                sb.toString()
        );
    }

    private ContactResolution buildAmbiguousResolution(List<ContactRecord> matches, String query) {
        StringBuilder sb = new StringBuilder();
        int count = matches.size();
        String countUrdu = (count == 2) ? "Do" : String.valueOf(count);
        sb.append("Found ").append(count).append(" contacts for ").append(query)
                .append(" (").append(countUrdu).append(" contacts mile hain):\n");
        int limit = Math.min(count, 4);
        for (int i = 0; i < limit; i++) {
            sb.append("Option ").append(i + 1).append(": ").append(matches.get(i).getDisplayName()).append(".\n");
        }
        sb.append("Kis ko call karna hai? Which one would you like, or please say Option 1 or Option 2? (کونسا نمبر چاہیے؟)");

        return new ContactResolution(
                ResolutionStatus.AMBIGUOUS_CONTACTS, null, matches, null,
                sb.toString()
        );
    }

    /**
     * Extracts direct spoken telephone number digits from speech text.
     */
    public String extractDirectPhoneNumber(String text) {
        if (text == null) return null;

        // Convert spoken digits if present
        String parsed = convertSpokenDigits(text.toLowerCase(Locale.US));

        // Remove non-digit characters except leading '+'
        String rawDigits = parsed.replaceAll("[^0-9+]", "");
        if (rawDigits.startsWith("+")) {
            String digitsOnly = rawDigits.substring(1).replaceAll("[^0-9]", "");
            if (digitsOnly.length() >= 7 && digitsOnly.length() <= 15) {
                return "+" + digitsOnly;
            }
        } else {
            String digitsOnly = rawDigits.replaceAll("[^0-9]", "");
            if (digitsOnly.length() >= 7 && digitsOnly.length() <= 15) {
                return digitsOnly;
            }
        }
        return null;
    }

    private String convertSpokenDigits(String text) {
        return text.replace("zero", "0")
                   .replace("sifar", "0")
                   .replace("one", "1")
                   .replace("ek", "1")
                   .replace("two", "2")
                   .replace("do", "2")
                   .replace("three", "3")
                   .replace("teen", "3")
                   .replace("four", "4")
                   .replace("char", "4")
                   .replace("five", "5")
                   .replace("panch", "5")
                   .replace("six", "6")
                   .replace("che", "6")
                   .replace("seven", "7")
                   .replace("sat", "7")
                   .replace("eight", "8")
                   .replace("aath", "8")
                   .replace("nine", "9")
                   .replace("nau", "9");
    }

    private static final Map<String, Character> SPOKEN_LETTER_MAP = new HashMap<>();
    static {
        // English single letters
        for (char c = 'a'; c <= 'z'; c++) {
            SPOKEN_LETTER_MAP.put(String.valueOf(c), c);
        }
        // English phonetic letter pronunciations
        SPOKEN_LETTER_MAP.put("ay", 'a');
        SPOKEN_LETTER_MAP.put("ey", 'a');
        SPOKEN_LETTER_MAP.put("bee", 'b');
        SPOKEN_LETTER_MAP.put("be", 'b');
        SPOKEN_LETTER_MAP.put("see", 'c');
        SPOKEN_LETTER_MAP.put("sea", 'c');
        SPOKEN_LETTER_MAP.put("cee", 'c');
        SPOKEN_LETTER_MAP.put("dee", 'd');
        SPOKEN_LETTER_MAP.put("de", 'd');
        SPOKEN_LETTER_MAP.put("ee", 'e');
        SPOKEN_LETTER_MAP.put("ef", 'f');
        SPOKEN_LETTER_MAP.put("eff", 'f');
        SPOKEN_LETTER_MAP.put("gee", 'g');
        SPOKEN_LETTER_MAP.put("jee", 'g');
        SPOKEN_LETTER_MAP.put("aitch", 'h');
        SPOKEN_LETTER_MAP.put("eitch", 'h');
        SPOKEN_LETTER_MAP.put("he", 'h');
        SPOKEN_LETTER_MAP.put("eye", 'i');
        SPOKEN_LETTER_MAP.put("aye", 'i');
        SPOKEN_LETTER_MAP.put("ai", 'i');
        SPOKEN_LETTER_MAP.put("jay", 'j');
        SPOKEN_LETTER_MAP.put("je", 'j');
        SPOKEN_LETTER_MAP.put("kay", 'k');
        SPOKEN_LETTER_MAP.put("ka", 'k');
        SPOKEN_LETTER_MAP.put("el", 'l');
        SPOKEN_LETTER_MAP.put("ell", 'l');
        SPOKEN_LETTER_MAP.put("em", 'm');
        SPOKEN_LETTER_MAP.put("en", 'n');
        SPOKEN_LETTER_MAP.put("oh", 'o');
        SPOKEN_LETTER_MAP.put("pee", 'p');
        SPOKEN_LETTER_MAP.put("pe", 'p');
        SPOKEN_LETTER_MAP.put("cue", 'q');
        SPOKEN_LETTER_MAP.put("queue", 'q');
        SPOKEN_LETTER_MAP.put("ar", 'r');
        SPOKEN_LETTER_MAP.put("are", 'r');
        SPOKEN_LETTER_MAP.put("es", 's');
        SPOKEN_LETTER_MAP.put("ess", 's');
        SPOKEN_LETTER_MAP.put("tee", 't');
        SPOKEN_LETTER_MAP.put("tea", 't');
        SPOKEN_LETTER_MAP.put("te", 't');
        SPOKEN_LETTER_MAP.put("you", 'u');
        SPOKEN_LETTER_MAP.put("yu", 'u');
        SPOKEN_LETTER_MAP.put("vee", 'v');
        SPOKEN_LETTER_MAP.put("ve", 'v');
        SPOKEN_LETTER_MAP.put("double u", 'w');
        SPOKEN_LETTER_MAP.put("double-u", 'w');
        SPOKEN_LETTER_MAP.put("doubleu", 'w');
        SPOKEN_LETTER_MAP.put("ex", 'x');
        SPOKEN_LETTER_MAP.put("why", 'y');
        SPOKEN_LETTER_MAP.put("wai", 'y');
        SPOKEN_LETTER_MAP.put("zed", 'z');
        SPOKEN_LETTER_MAP.put("zee", 'z');
        SPOKEN_LETTER_MAP.put("ze", 'z');

        // Urdu letter names
        SPOKEN_LETTER_MAP.put("alif", 'a');
        SPOKEN_LETTER_MAP.put("الف", 'a');
        SPOKEN_LETTER_MAP.put("bay", 'b');
        SPOKEN_LETTER_MAP.put("ب", 'b');
        SPOKEN_LETTER_MAP.put("pay", 'p');
        SPOKEN_LETTER_MAP.put("پ", 'p');
        SPOKEN_LETTER_MAP.put("tay", 't');
        SPOKEN_LETTER_MAP.put("ت", 't');
        SPOKEN_LETTER_MAP.put("ٹ", 't');
        SPOKEN_LETTER_MAP.put("say", 's');
        SPOKEN_LETTER_MAP.put("ث", 's');
        SPOKEN_LETTER_MAP.put("jeem", 'j');
        SPOKEN_LETTER_MAP.put("ج", 'j');
        SPOKEN_LETTER_MAP.put("chay", 'c');
        SPOKEN_LETTER_MAP.put("چ", 'c');
        SPOKEN_LETTER_MAP.put("hey", 'h');
        SPOKEN_LETTER_MAP.put("ح", 'h');
        SPOKEN_LETTER_MAP.put("ہ", 'h');
        SPOKEN_LETTER_MAP.put("khey", 'k');
        SPOKEN_LETTER_MAP.put("خ", 'k');
        SPOKEN_LETTER_MAP.put("daal", 'd');
        SPOKEN_LETTER_MAP.put("ڈ", 'd');
        SPOKEN_LETTER_MAP.put("د", 'd');
        SPOKEN_LETTER_MAP.put("zaal", 'z');
        SPOKEN_LETTER_MAP.put("ذ", 'z');
        SPOKEN_LETTER_MAP.put("ray", 'r');
        SPOKEN_LETTER_MAP.put("ڑ", 'r');
        SPOKEN_LETTER_MAP.put("ر", 'r');
        SPOKEN_LETTER_MAP.put("zay", 'z');
        SPOKEN_LETTER_MAP.put("ز", 'z');
        SPOKEN_LETTER_MAP.put("ژ", 'z');
        SPOKEN_LETTER_MAP.put("seen", 's');
        SPOKEN_LETTER_MAP.put("س", 's');
        SPOKEN_LETTER_MAP.put("sheen", 's');
        SPOKEN_LETTER_MAP.put("ش", 's');
        SPOKEN_LETTER_MAP.put("saad", 's');
        SPOKEN_LETTER_MAP.put("ص", 's');
        SPOKEN_LETTER_MAP.put("zaad", 'z');
        SPOKEN_LETTER_MAP.put("ض", 'z');
        SPOKEN_LETTER_MAP.put("toey", 't');
        SPOKEN_LETTER_MAP.put("ط", 't');
        SPOKEN_LETTER_MAP.put("zoey", 'z');
        SPOKEN_LETTER_MAP.put("ظ", 'z');
        SPOKEN_LETTER_MAP.put("ain", 'a');
        SPOKEN_LETTER_MAP.put("ع", 'a');
        SPOKEN_LETTER_MAP.put("ghain", 'g');
        SPOKEN_LETTER_MAP.put("غ", 'g');
        SPOKEN_LETTER_MAP.put("fay", 'f');
        SPOKEN_LETTER_MAP.put("ف", 'f');
        SPOKEN_LETTER_MAP.put("qaaf", 'q');
        SPOKEN_LETTER_MAP.put("ق", 'q');
        SPOKEN_LETTER_MAP.put("kaaf", 'k');
        SPOKEN_LETTER_MAP.put("ک", 'k');
        SPOKEN_LETTER_MAP.put("gaaf", 'g');
        SPOKEN_LETTER_MAP.put("گ", 'g');
        SPOKEN_LETTER_MAP.put("laam", 'l');
        SPOKEN_LETTER_MAP.put("ل", 'l');
        SPOKEN_LETTER_MAP.put("meem", 'm');
        SPOKEN_LETTER_MAP.put("م", 'm');
        SPOKEN_LETTER_MAP.put("noon", 'n');
        SPOKEN_LETTER_MAP.put("ن", 'n');
        SPOKEN_LETTER_MAP.put("wao", 'w');
        SPOKEN_LETTER_MAP.put("و", 'w');
        SPOKEN_LETTER_MAP.put("choti ye", 'i');
        SPOKEN_LETTER_MAP.put("bari ye", 'e');
        SPOKEN_LETTER_MAP.put("ye", 'i');
        SPOKEN_LETTER_MAP.put("yay", 'i');
        SPOKEN_LETTER_MAP.put("ی", 'i');
        SPOKEN_LETTER_MAP.put("ے", 'e');

        // NATO Phonetic Alphabet
        SPOKEN_LETTER_MAP.put("alpha", 'a');
        SPOKEN_LETTER_MAP.put("alfa", 'a');
        SPOKEN_LETTER_MAP.put("bravo", 'b');
        SPOKEN_LETTER_MAP.put("charlie", 'c');
        SPOKEN_LETTER_MAP.put("delta", 'd');
        SPOKEN_LETTER_MAP.put("echo", 'e');
        SPOKEN_LETTER_MAP.put("foxtrot", 'f');
        SPOKEN_LETTER_MAP.put("golf", 'g');
        SPOKEN_LETTER_MAP.put("hotel", 'h');
        SPOKEN_LETTER_MAP.put("india", 'i');
        SPOKEN_LETTER_MAP.put("juliet", 'j');
        SPOKEN_LETTER_MAP.put("juliett", 'j');
        SPOKEN_LETTER_MAP.put("kilo", 'k');
        SPOKEN_LETTER_MAP.put("lima", 'l');
        SPOKEN_LETTER_MAP.put("mike", 'm');
        SPOKEN_LETTER_MAP.put("november", 'n');
        SPOKEN_LETTER_MAP.put("oscar", 'o');
        SPOKEN_LETTER_MAP.put("papa", 'p');
        SPOKEN_LETTER_MAP.put("quebec", 'q');
        SPOKEN_LETTER_MAP.put("romeo", 'r');
        SPOKEN_LETTER_MAP.put("sierra", 's');
        SPOKEN_LETTER_MAP.put("tango", 't');
        SPOKEN_LETTER_MAP.put("uniform", 'u');
        SPOKEN_LETTER_MAP.put("victor", 'v');
        SPOKEN_LETTER_MAP.put("whiskey", 'w');
        SPOKEN_LETTER_MAP.put("whisky", 'w');
        SPOKEN_LETTER_MAP.put("xray", 'x');
        SPOKEN_LETTER_MAP.put("x-ray", 'x');
        SPOKEN_LETTER_MAP.put("yankee", 'y');
        SPOKEN_LETTER_MAP.put("zulu", 'z');
    }

    /**
     * Detects if speech contains individual spelled-out letters (e.g. "f i z z a" or "f-i-z-z-a" or "eff eye zee zee ay")
     * and collapses them into a single token ("fizza").
     */
    public String tryCollapseSpelling(String speech) {
        if (speech == null) return null;
        String s = speech.toLowerCase(Locale.US).trim();

        // Strip prefix phrases
        s = s.replaceAll("(?i)^(?:spell(?:ing)?\\s+|naam\\s+spell\\s+(?:karo|karein)\\s+)", "");

        // Multi-word letter replacements
        s = s.replace("choti ye", "i").replace("bari ye", "e").replace("double u", "w").replace("double-u", "w");

        // Replace punctuation separators with space
        String cleaned = s.replace("-", " ").replace(".", " ").replace(",", " ").replace("_", " ").trim();
        String[] tokens = cleaned.split("\\s+");

        if (tokens.length >= 2) {
            StringBuilder sb = new StringBuilder();
            boolean allTokensMapped = true;
            for (String t : tokens) {
                if (t.isEmpty()) continue;
                if (t.length() == 1 && Character.isLetter(t.charAt(0))) {
                    sb.append(t.charAt(0));
                } else if (SPOKEN_LETTER_MAP.containsKey(t)) {
                    sb.append(SPOKEN_LETTER_MAP.get(t));
                } else {
                    allTokensMapped = false;
                    break;
                }
            }
            if (allTokensMapped && sb.length() >= 2) {
                return sb.toString();
            }
        }
        return null;
    }

    /**
     * Normalizes spelling input whether spoken letter-by-letter or as a whole word during spelling mode.
     */
    public String normalizeSpellingInput(String speech) {
        if (speech == null) return null;
        String collapsed = tryCollapseSpelling(speech);
        if (collapsed != null) return collapsed;

        String s = speech.toLowerCase(Locale.US).trim();
        s = s.replaceAll("(?i)^(?:spell(?:ing)?\\s+|naam\\s+spell\\s+(?:karo|karein)\\s+)", "").trim();
        s = s.replaceAll("[^a-zA-Z]", "");
        if (s.length() >= 2) {
            return s;
        }
        return null;
    }

    /**
     * Formats reconstructed spelling for read-back (e.g. "fizza" -> "F - I - Z - Z - A").
     */
    public String formatSpellingReadBack(String spelling) {
        if (spelling == null || spelling.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < spelling.length(); i++) {
            sb.append(Character.toUpperCase(spelling.charAt(i)));
            if (i < spelling.length() - 1) {
                sb.append(" - ");
            }
        }
        return sb.toString();
    }

    /**
     * Computes Levenshtein edit distance for controlled fuzzy contact ranking.
     */
    public static int computeLevenshteinDistance(String s1, String s2) {
        if (s1 == null || s2 == null) return 999;
        int[][] dp = new int[s1.length() + 1][s2.length() + 1];
        for (int i = 0; i <= s1.length(); i++) dp[i][0] = i;
        for (int j = 0; j <= s2.length(); j++) dp[0][j] = j;

        for (int i = 1; i <= s1.length(); i++) {
            for (int j = 1; j <= s2.length(); j++) {
                int cost = (s1.charAt(i - 1) == s2.charAt(j - 1)) ? 0 : 1;
                dp[i][j] = Math.min(
                        Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                        dp[i - 1][j - 1] + cost
                );
            }
        }
        return dp[s1.length()][s2.length()];
    }

    /**
     * Stage 1 Spelling Resolution:
     * High-precision matching against ContactsContract indexed contacts.
     * Enforces:
     * 1. Exact normalized spelling gets highest priority.
     * 2. Exact token matches next.
     * 3. Prefix matches next.
     * 4. Controlled fuzzy matches (distance <= 1 or 2) only when no exact matches exist,
     *    with explicit user prompt and confirmation.
     */
    public synchronized ContactResolution resolveSpelling(String speechQuery) {
        String reconstructed = normalizeSpellingInput(speechQuery);
        if (reconstructed == null || reconstructed.isEmpty()) {
            return new ContactResolution(
                    ResolutionStatus.NO_MATCH, null, null, null,
                    "Naam ke hifz samajh nahi aaye. Meharbani karke ek ek letter bol kar spell karein. (Could not recognize spelling. Please spell letter by letter.)"
            );
        }

        String readBack = formatSpellingReadBack(reconstructed);

        List<ContactRecord> tier1Exact = new ArrayList<>();
        List<ContactRecord> tier2Token = new ArrayList<>();
        List<ContactRecord> tier3Prefix = new ArrayList<>();
        List<ContactRecord> tier4Fuzzy = new ArrayList<>();

        for (ContactRecord record : allContacts) {
            String contactNorm = normalizeContactName(record.getDisplayName());
            if (contactNorm.equalsIgnoreCase(reconstructed)) {
                if (!tier1Exact.contains(record)) tier1Exact.add(record);
            } else {
                String[] words = contactNorm.split("\\s+");
                boolean tokenMatched = false;
                for (String w : words) {
                    if (w.equalsIgnoreCase(reconstructed)) {
                        if (!tier2Token.contains(record)) tier2Token.add(record);
                        tokenMatched = true;
                        break;
                    }
                }
                if (!tokenMatched) {
                    if (contactNorm.startsWith(reconstructed + " ") || contactNorm.startsWith(reconstructed)) {
                        if (!tier3Prefix.contains(record)) tier3Prefix.add(record);
                    } else {
                        int dist = computeLevenshteinDistance(contactNorm, reconstructed);
                        int maxAllowed = reconstructed.length() >= 5 ? 2 : 1;
                        if (dist <= maxAllowed) {
                            if (!tier4Fuzzy.contains(record)) tier4Fuzzy.add(record);
                        }
                    }
                }
            }
        }

        // Tier 1: Highest priority to exact normalized full name match
        if (!tier1Exact.isEmpty()) {
            if (tier1Exact.size() == 1) {
                ContactRecord contact = tier1Exact.get(0);
                if (contact.hasMultipleNumbers()) {
                    return buildMultiNumberResolution(contact);
                }
                String phone = (contact.getPrimaryNumber() != null) ? contact.getPrimaryNumber().getNumber() : "";
                return new ContactResolution(
                        ResolutionStatus.EXACT_MATCH, contact, tier1Exact, phone,
                        "Spelling matched: " + readBack + ". Found " + contact.getDisplayName() + " at " + phone + ". (ہجے کے مطابق کانٹیکٹ مل گیا)"
                );
            } else {
                // Exact duplicates sharing identical name
                return buildAmbiguousResolution(tier1Exact, reconstructed);
            }
        }

        // Tier 2 & 3: Word-level token or prefix matches
        List<ContactRecord> candidates = new ArrayList<>();
        candidates.addAll(tier2Token);
        for (ContactRecord rec : tier3Prefix) {
            if (!candidates.contains(rec)) candidates.add(rec);
        }

        if (!candidates.isEmpty()) {
            if (candidates.size() == 1) {
                ContactRecord contact = candidates.get(0);
                if (contact.hasMultipleNumbers()) {
                    return buildMultiNumberResolution(contact);
                }
                String phone = (contact.getPrimaryNumber() != null) ? contact.getPrimaryNumber().getNumber() : "";
                return new ContactResolution(
                        ResolutionStatus.EXACT_MATCH, contact, candidates, phone,
                        "Spelling matched " + contact.getDisplayName() + " (" + readBack + ") at " + phone + "."
                );
            } else {
                return buildAmbiguousResolution(candidates, reconstructed);
            }
        }

        // Tier 4: Controlled fuzzy suggestion only when no exact matches exist
        if (!tier4Fuzzy.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            sb.append("No exact contact found for spelling ").append(readBack)
                    .append(". (ہجے کے مطابق کوئی کانٹیکٹ نہیں ملا). Did you mean: ");
            int limit = Math.min(tier4Fuzzy.size(), 3);
            for (int i = 0; i < limit; i++) {
                sb.append(tier4Fuzzy.get(i).getDisplayName());
                if (i < limit - 1) sb.append(", ya ");
            }
            sb.append("? Please spell again or say cancel. (براہ کرم دوبارہ بولیں یا منسوخ کریں)");
            return new ContactResolution(
                    ResolutionStatus.NO_MATCH, null, tier4Fuzzy, null,
                    sb.toString()
            );
        }

        return new ContactResolution(
                ResolutionStatus.NO_MATCH, null, null, null,
                "No contact found for spelling " + readBack + ". (ہجے " + readBack + " کے مطابق کوئی کانٹیکٹ نہیں ملا). Please spell again or say cancel."
        );
    }

    /**
     * Strict exact full-name matching only (Spelling Search Mode).
     * Disables fuzzy, Levenshtein, prefix, phonetic, and substring matching completely.
     * Returns ONLY contacts whose normalized display name exactly matches the query.
     */
    public synchronized ContactResolution resolveExactOnly(String speechQuery) {
        if (speechQuery == null || speechQuery.trim().isEmpty()) {
            return new ContactResolution(
                    ResolutionStatus.NO_MATCH, null, null, null,
                    "Is exact spelling se koi contact nahi mila. (No contact found with this exact spelling.)"
            );
        }

        String candidate = normalizeSpellingInput(speechQuery);
        if (candidate == null || candidate.isEmpty()) {
            candidate = normalizeContactName(speechQuery);
        }
        String normalizedQuery = normalizeContactName(candidate);
        if (normalizedQuery.isEmpty()) {
            return new ContactResolution(
                    ResolutionStatus.NO_MATCH, null, null, null,
                    "Is exact spelling se koi contact nahi mila. (No contact found with this exact spelling.)"
            );
        }

        List<ContactRecord> exactMatches = contactsByNameIndex.get(normalizedQuery);
        if (exactMatches == null || exactMatches.isEmpty()) {
            exactMatches = new ArrayList<>();
            for (ContactRecord record : allContacts) {
                String contactNorm = normalizeContactName(record.getDisplayName());
                if (contactNorm.equalsIgnoreCase(normalizedQuery)) {
                    if (!exactMatches.contains(record)) {
                        exactMatches.add(record);
                    }
                }
            }
        }

        if (exactMatches.isEmpty()) {
            return new ContactResolution(
                    ResolutionStatus.NO_MATCH, null, null, null,
                    "Is exact spelling se koi contact nahi mila. (No contact found with this exact spelling.)"
            );
        }

        if (exactMatches.size() == 1) {
            ContactRecord contact = exactMatches.get(0);
            if (contact.hasMultipleNumbers()) {
                return buildMultiNumberResolution(contact);
            }
            String phone = (contact.getPrimaryNumber() != null) ? contact.getPrimaryNumber().getNumber() : "";
            return new ContactResolution(
                    ResolutionStatus.EXACT_MATCH, contact, exactMatches, phone,
                    "Exact contact match: " + contact.getDisplayName() + "."
            );
        } else {
            // Multiple exact matches with identical name
            return buildAmbiguousResolution(exactMatches, normalizedQuery);
        }
    }

    /**
     * Cleans and normalizes contact names for indexing and querying.
     */
    public String normalizeContactName(String name) {
        if (name == null) return "";
        String normalized = BilingualNormalizer.normalize(name);
        // Strip common Urdu / conversational suffixes often spoken with names
        normalized = normalized.replace(" ko", "").replace(" ki", "").replace(" ka", "").trim();
        return normalized;
    }

    private String resolvePhoneTypeLabel(Context context, int type, String customLabel) {
        switch (type) {
            case ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE:
                return "Mobile";
            case ContactsContract.CommonDataKinds.Phone.TYPE_HOME:
                return "Home";
            case ContactsContract.CommonDataKinds.Phone.TYPE_WORK:
                return "Work";
            case ContactsContract.CommonDataKinds.Phone.TYPE_MAIN:
                return "Main";
            case ContactsContract.CommonDataKinds.Phone.TYPE_CUSTOM:
                return (customLabel != null && !customLabel.isEmpty()) ? customLabel : "Custom";
            default:
                return "Phone";
        }
    }

    public List<ContactRecord> getAllContacts() {
        return allContacts;
    }

    public int getContactCount() {
        return allContacts.size();
    }
}
