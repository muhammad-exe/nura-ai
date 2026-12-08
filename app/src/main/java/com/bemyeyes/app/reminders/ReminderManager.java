package com.bemyeyes.app.reminders;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Production-grade Reminders Manager providing:
 * 1. Natural English and Roman Urdu speech-to-reminder parsing.
 * 2. Persistent storage surviving process death and device reboot.
 * 3. Exact alarm scheduling with AlarmManager and Android 13 permissions.
 * 4. Two-step voice confirmation workflow before scheduling.
 * 5. Full voice queries: list, cancel by title, delete all.
 */
public class ReminderManager {

    private static final String TAG = "ReminderManager";
    private static final String PREFS_NAME = "bemyeyes_reminders_prefs";
    private static final String KEY_REMINDERS_JSON = "key_reminders_json";

    private static volatile ReminderManager instance;
    private final Context context;
    private final SharedPreferences prefs;

    public static ReminderManager getInstance(@NonNull Context context) {
        if (instance == null) {
            synchronized (ReminderManager.class) {
                if (instance == null) {
                    instance = new ReminderManager(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private ReminderManager(@NonNull Context context) {
        this.context = context;
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /**
     * Parses a spoken reminder command (English or Roman Urdu) into a pending ReminderItem.
     */
    @Nullable
    public static ReminderItem parseReminderFromSpeech(@Nullable String rawSpeech) {
        return parseSpeechInternal(rawSpeech);
    }

    @Nullable
    public ReminderItem parseSpokenReminder(@Nullable String rawSpeech) {
        return parseSpeechInternal(rawSpeech);
    }

    @Nullable
    private static ReminderItem parseSpeechInternal(@Nullable String rawSpeech) {
        if (rawSpeech == null || rawSpeech.trim().isEmpty()) {
            return null;
        }

        String text = rawSpeech.trim();
        String lower = text.toLowerCase(Locale.ROOT);

        // Normalize Urdu words
        lower = lower.replace("شام", "shaam")
                     .replace("صبح", "subah")
                     .replace("رات", "raat")
                     .replace("بجے", "baje")
                     .replace("کل", "kal")
                     .replace("آج", "aaj");

        Calendar targetCal = Calendar.getInstance();
        boolean dateSpecified = false;
        boolean timeSpecified = false;

        // Relative Minutes / Hours Pattern (e.g. "in 2 minutes", "in two minutes", "2 minute baad", "do minute baad", "in 1 hour", "ek ghante baad")
        Pattern relPattern = Pattern.compile("(?i)(?:in\\s+(\\d+|one|two|three|four|five|six|seven|eight|nine|ten|fifteen|twenty|thirty)\\s+(minutes?|mins?|hours?|hrs?)|(\\d+|ek|do|teen|chaar|paanch|chhe|saat|aath|nau|das|pandrah|bees|tees)\\s+(minute|ghante|ghanta)\\s+baad)");
        Matcher relMatcher = relPattern.matcher(lower);
        if (relMatcher.find()) {
            int amount = 0;
            String unit = "";
            if (relMatcher.group(1) != null) {
                amount = parseWordOrDigit(relMatcher.group(1));
                unit = relMatcher.group(2).toLowerCase(Locale.ROOT);
            } else if (relMatcher.group(3) != null) {
                amount = parseWordOrDigit(relMatcher.group(3));
                unit = relMatcher.group(4).toLowerCase(Locale.ROOT);
            }

            if (amount > 0) {
                if (unit.startsWith("hour") || unit.startsWith("hr") || unit.startsWith("ghant")) {
                    targetCal.add(Calendar.HOUR_OF_DAY, amount);
                } else {
                    targetCal.add(Calendar.MINUTE, amount);
                }
                targetCal.set(Calendar.SECOND, 0);
                targetCal.set(Calendar.MILLISECOND, 0);
                dateSpecified = true;
                timeSpecified = true;
            }
        }

        // 1. Detect Day
        if (!timeSpecified) {
            if (lower.contains("tomorrow") || lower.contains("kal")) {
                targetCal.add(Calendar.DAY_OF_YEAR, 1);
                dateSpecified = true;
            } else if (lower.contains("day after tomorrow") || lower.contains("parson")) {
                targetCal.add(Calendar.DAY_OF_YEAR, 2);
                dateSpecified = true;
            }
        }

        // Specific Date match (e.g., "2 december", "december 2", "15 august")
        Pattern datePattern = Pattern.compile("(\\d{1,2})\\s+(january|february|march|april|may|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sep|oct|nov|dec)");
        Matcher dateMatcher = datePattern.matcher(lower);
        if (dateMatcher.find()) {
            try {
                int day = Integer.parseInt(dateMatcher.group(1));
                String monthStr = dateMatcher.group(2);
                int month = parseMonth(monthStr);
                targetCal.set(Calendar.MONTH, month);
                targetCal.set(Calendar.DAY_OF_MONTH, day);
                dateSpecified = true;
            } catch (Exception ignored) {}
        }

        // 2. Detect Time
        // Pattern A: "6:30 pm", "6 pm", "6:30 am", "6 am", "18:00"
        Pattern timePatternA = Pattern.compile("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)");
        Matcher timeMatcherA = timePatternA.matcher(lower);

        int hour = -1;
        int minute = 0;

        if (timeMatcherA.find()) {
            try {
                hour = Integer.parseInt(timeMatcherA.group(1));
                if (timeMatcherA.group(2) != null) {
                    minute = Integer.parseInt(timeMatcherA.group(2));
                }
                String ampm = timeMatcherA.group(3).replace(".", "");
                if (ampm.equalsIgnoreCase("pm") && hour < 12) {
                    hour += 12;
                } else if (ampm.equalsIgnoreCase("am") && hour == 12) {
                    hour = 0;
                }
                timeSpecified = true;
            } catch (Exception ignored) {}
        }

        // Pattern B: "subah 8 baje", "shaam 6 baje", "raat 9 baje", "8 baje"
        if (!timeSpecified) {
            Pattern timePatternB = Pattern.compile("(?:(subah|shaam|dopahar|raat)\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*baje");
            Matcher timeMatcherB = timePatternB.matcher(lower);
            if (timeMatcherB.find()) {
                try {
                    String timeOfDay = timeMatcherB.group(1);
                    hour = Integer.parseInt(timeMatcherB.group(2));
                    if (timeMatcherB.group(3) != null) {
                        minute = Integer.parseInt(timeMatcherB.group(3));
                    }
                    if (timeOfDay != null) {
                        if ((timeOfDay.equals("shaam") || timeOfDay.equals("raat")) && hour < 12) {
                            hour += 12;
                        } else if (timeOfDay.equals("dopahar") && hour < 12 && hour != 12) {
                            hour += 12;
                        }
                    } else {
                        // Default sensible hour: if hour <= 7, likely PM unless morning specified
                        if (hour >= 1 && hour <= 6) {
                            hour += 12; // 6 baje default to 6 PM
                        }
                    }
                    timeSpecified = true;
                } catch (Exception ignored) {}
            }
        }

        // If time still not found, check bare hour e.g. "at 6 for walk"
        if (!timeSpecified) {
            Pattern bareHourPattern = Pattern.compile("(?:at|ko)\\s+(\\d{1,2})\\s*(?:o'clock)?\\s+(?:for|to|ka|ki)");
            Matcher bareMatcher = bareHourPattern.matcher(lower);
            if (bareMatcher.find()) {
                try {
                    hour = Integer.parseInt(bareMatcher.group(1));
                    if (hour >= 1 && hour <= 7) {
                        hour += 12;
                    }
                    timeSpecified = true;
                } catch (Exception ignored) {}
            }
        }

        if (hour >= 0) {
            targetCal.set(Calendar.HOUR_OF_DAY, hour);
            targetCal.set(Calendar.MINUTE, minute);
            targetCal.set(Calendar.SECOND, 0);
            targetCal.set(Calendar.MILLISECOND, 0);
        } else if (!timeSpecified) {
            // Default to 1 hour from now if time omitted
            targetCal.add(Calendar.HOUR_OF_DAY, 1);
            targetCal.set(Calendar.MINUTE, 0);
            targetCal.set(Calendar.SECOND, 0);
            targetCal.set(Calendar.MILLISECOND, 0);
        }

        // If target time is in the past for today, advance to tomorrow
        if (!dateSpecified && targetCal.getTimeInMillis() <= System.currentTimeMillis()) {
            targetCal.add(Calendar.DAY_OF_YEAR, 1);
        }

        // 3. Extract Task Title
        String title = extractTitle(text);
        if (title.isEmpty()) {
            title = "Reminder";
        }

        // 4. Recurrence
        String recurrence = "NONE";
        if (lower.contains("every day") || lower.contains("rozana") || lower.contains("daily")) {
            recurrence = "DAILY";
        } else if (lower.contains("every week") || lower.contains("weekly") || lower.contains("har hafte")) {
            recurrence = "WEEKLY";
        }

        long id = System.currentTimeMillis();
        return new ReminderItem(id, title, targetCal.getTimeInMillis(), recurrence, false);
    }

    private static String extractTitle(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        String cleaned = text;

        // Strip trigger phrases e.g. "remind me at 6 pm for", "kal subah 8 baje", "yaad dilana"
        cleaned = cleaned.replaceAll("(?i)^(please\\s+)?remind\\s+me\\s+", "")
                         .replaceAll("(?i)^set\\s+(a\\s+)?reminder\\s+(for|at|to)?\\s*", "")
                         .replaceAll("(?i)^create\\s+(a\\s+)?reminder\\s+", "")
                         .replaceAll("(?i)\\b(yaad\\s+dilana|yaad\\s+karana|bata\\s+dena)\\b", "")
                         .replaceAll("(?i)\\b(in\\s+\\w+\\s+(minutes?|mins?|hours?|hrs?))\\b", "")
                         .replaceAll("(?i)\\b(\\w+\\s+(minute|ghante|ghanta)\\s+baad)\\b", "")
                         .replaceAll("(?i)\\b(tomorrow|today|kal|aaj|parson)\\b", "")
                         .replaceAll("(?i)\\b(subah|shaam|dopahar|raat)\\b", "")
                         .replaceAll("(?i)\\b\\d{1,2}(:\\d{2})?\\s*(am|pm|a\\.m\\.|p\\.m\\.|baje|o'clock)\\b", "")
                         .replaceAll("(?i)\\b(at|on|for|to|ka|ki|ke\\s+liye)\\b", " ")
                         .trim();

        // Remove extra punctuation
        cleaned = cleaned.replaceAll("[.,!?]", "").trim();
        if (cleaned.isEmpty()) {
            return "Task";
        }
        // Capitalize first letter
        return cleaned.substring(0, 1).toUpperCase(Locale.ROOT) + cleaned.substring(1);
    }

    private static int parseWordOrDigit(String str) {
        if (str == null) return 0;
        str = str.trim().toLowerCase(Locale.ROOT);
        try {
            return Integer.parseInt(str);
        } catch (NumberFormatException ignored) {}
        switch (str) {
            case "one": case "ek": return 1;
            case "two": case "do": return 2;
            case "three": case "teen": return 3;
            case "four": case "chaar": return 4;
            case "five": case "paanch": return 5;
            case "six": case "chhe": return 6;
            case "seven": case "saat": return 7;
            case "eight": case "aath": return 8;
            case "nine": case "nau": return 9;
            case "ten": case "das": return 10;
            case "fifteen": case "pandrah": return 15;
            case "twenty": case "bees": return 20;
            case "thirty": case "tees": return 30;
            default: return 0;
        }
    }

    private static int parseMonth(String monthStr) {
        if (monthStr.startsWith("jan")) return Calendar.JANUARY;
        if (monthStr.startsWith("feb")) return Calendar.FEBRUARY;
        if (monthStr.startsWith("mar")) return Calendar.MARCH;
        if (monthStr.startsWith("apr")) return Calendar.APRIL;
        if (monthStr.startsWith("may")) return Calendar.MAY;
        if (monthStr.startsWith("jun")) return Calendar.JUNE;
        if (monthStr.startsWith("jul")) return Calendar.JULY;
        if (monthStr.startsWith("aug")) return Calendar.AUGUST;
        if (monthStr.startsWith("sep")) return Calendar.SEPTEMBER;
        if (monthStr.startsWith("oct")) return Calendar.OCTOBER;
        if (monthStr.startsWith("nov")) return Calendar.NOVEMBER;
        if (monthStr.startsWith("dec")) return Calendar.DECEMBER;
        return Calendar.JANUARY;
    }

    /**
     * Formats the voice confirmation question requested in project specifications:
     * "Main aapko [time] [task] ke liye yaad dilaunga. Kya ye sahi hai?"
     */
    @NonNull
    public String getConfirmationPrompt(@NonNull ReminderItem item) {
        String timeDesc = item.getNaturalTimeDescription();
        return "Main aapko " + timeDesc + " " + item.getTitle() + " ke liye yaad dilaunga. Kya ye sahi hai? (Will remind you at " + item.getTimeFormatted() + ". Is this correct?)";
    }

    /**
     * Persistently saves and schedules an active ReminderItem.
     */
    public synchronized boolean scheduleReminder(@NonNull ReminderItem item) {
        List<ReminderItem> list = getAllRemindersInternal();
        list.add(item);
        saveRemindersInternal(list);

        setSystemAlarm(item);
        Log.i(TAG, "Scheduled reminder: '" + item.getTitle() + "' at " + new Date(item.getTriggerTimeMillis()));
        return true;
    }

    private void setSystemAlarm(@NonNull ReminderItem item) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;

        Intent intent = new Intent(context, ReminderReceiver.class);
        intent.putExtra(ReminderReceiver.EXTRA_REMINDER_ID, item.getId());
        intent.putExtra(ReminderReceiver.EXTRA_REMINDER_TITLE, item.getTitle());

        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pendingIntent = PendingIntent.getBroadcast(context, (int) item.getId(), intent, flags);

        long triggerAtMillis = item.getTriggerTimeMillis();

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent);
                } else {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent);
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent);
            } else {
                alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent);
            }
        } catch (SecurityException se) {
            Log.w(TAG, "Exact alarm permission restricted; falling back to setAndAllowWhileIdle", se);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent);
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent);
            }
        }
    }

    public synchronized void markReminderTriggered(long id) {
        List<ReminderItem> list = getAllRemindersInternal();
        for (ReminderItem item : list) {
            if (item.getId() == id) {
                if ("DAILY".equals(item.getRecurrence())) {
                    // Advance by 1 day
                    long nextDay = item.getTriggerTimeMillis() + 86400000L;
                    ReminderItem recurring = new ReminderItem(item.getId(), item.getTitle(), nextDay, "DAILY", false);
                    setSystemAlarm(recurring);
                } else if ("WEEKLY".equals(item.getRecurrence())) {
                    long nextWeek = item.getTriggerTimeMillis() + (7L * 86400000L);
                    ReminderItem recurring = new ReminderItem(item.getId(), item.getTitle(), nextWeek, "WEEKLY", false);
                    setSystemAlarm(recurring);
                } else {
                    item.setCompleted(true);
                }
                break;
            }
        }
        saveRemindersInternal(list);
    }

    /**
     * Reschedules all uncompleted alarms upon system boot.
     */
    public synchronized void rescheduleAllReminders() {
        List<ReminderItem> active = getActiveReminders();
        long now = System.currentTimeMillis();
        for (ReminderItem item : active) {
            if (item.getTriggerTimeMillis() > now) {
                setSystemAlarm(item);
            }
        }
        Log.i(TAG, "Rescheduled " + active.size() + " active reminders on device boot.");
    }

    /**
     * Returns sorted list of uncompleted future reminders.
     */
    @NonNull
    public synchronized List<ReminderItem> getActiveReminders() {
        List<ReminderItem> list = getAllRemindersInternal();
        List<ReminderItem> active = new ArrayList<>();
        long now = System.currentTimeMillis();

        for (ReminderItem item : list) {
            if (!item.isCompleted() && item.getTriggerTimeMillis() > now - 60000L) {
                active.add(item);
            }
        }

        Collections.sort(active, Comparator.comparingLong(ReminderItem::getTriggerTimeMillis));
        return active;
    }

    /**
     * Formats active reminders into a natural spoken description.
     */
    @NonNull
    public synchronized String formatActiveRemindersSpoken() {
        List<ReminderItem> active = getActiveReminders();
        if (active.isEmpty()) {
            return "Aapka koyi active reminder mojood nahi hai. (You have no active reminders)";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Aapke ").append(active.size()).append(" active reminders hain: ");
        for (int i = 0; i < active.size(); i++) {
            ReminderItem item = active.get(i);
            sb.append(i + 1).append(": ").append(item.getTitle())
              .append(" ").append(item.getNaturalTimeDescription()).append(". ");
        }
        return sb.toString().trim();
    }

    @NonNull
    public synchronized String getAllRemindersSpoken() {
        return formatActiveRemindersSpoken();
    }

    public synchronized boolean cancelReminder(@NonNull String query) {
        return cancelReminderByTitle(query);
    }

    /**
     * Cancels a reminder by matching title (e.g. "walk").
     */
    public synchronized boolean cancelReminderByTitle(@NonNull String query) {
        String cleanQuery = query.toLowerCase(Locale.ROOT).trim();
        List<ReminderItem> list = getAllRemindersInternal();
        ReminderItem matched = null;

        for (ReminderItem item : list) {
            if (!item.isCompleted() && item.getTitle().toLowerCase(Locale.ROOT).contains(cleanQuery)) {
                matched = item;
                break;
            }
        }

        if (matched != null) {
            cancelAlarm(matched.getId());
            matched.setCompleted(true);
            saveRemindersInternal(list);
            Log.i(TAG, "Cancelled reminder: " + matched.getTitle());
            return true;
        }
        return false;
    }

    /**
     * Deletes all reminders.
     */
    public synchronized void deleteAllReminders() {
        List<ReminderItem> list = getAllRemindersInternal();
        for (ReminderItem item : list) {
            cancelAlarm(item.getId());
        }
        prefs.edit().remove(KEY_REMINDERS_JSON).apply();
        Log.i(TAG, "Deleted all reminders.");
    }

    private void cancelAlarm(long id) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;

        Intent intent = new Intent(context, ReminderReceiver.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pendingIntent = PendingIntent.getBroadcast(context, (int) id, intent, flags);
        alarmManager.cancel(pendingIntent);
    }

    private List<ReminderItem> getAllRemindersInternal() {
        String json = prefs.getString(KEY_REMINDERS_JSON, "[]");
        List<ReminderItem> items = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                items.add(ReminderItem.fromJson(arr.getJSONObject(i)));
            }
        } catch (JSONException e) {
            Log.e(TAG, "Failed parsing reminders JSON", e);
        }
        return items;
    }

    private void saveRemindersInternal(List<ReminderItem> list) {
        JSONArray arr = new JSONArray();
        for (ReminderItem item : list) {
            try {
                arr.put(item.toJson());
            } catch (JSONException e) {
                Log.e(TAG, "Failed serializing reminder", e);
            }
        }
        prefs.edit().putString(KEY_REMINDERS_JSON, arr.toString()).apply();
    }
}
