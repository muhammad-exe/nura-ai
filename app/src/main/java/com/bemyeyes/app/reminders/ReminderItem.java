package com.bemyeyes.app.reminders;

import androidx.annotation.NonNull;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Model representing a persistent scheduled reminder for blind users.
 */
public class ReminderItem {

    private final long id;
    private final String title;
    private final long triggerTimeMillis;
    private final String recurrence; // "NONE", "DAILY", "WEEKLY"
    private boolean isCompleted;

    public ReminderItem(long id,
                        @NonNull String title,
                        long triggerTimeMillis,
                        @NonNull String recurrence,
                        boolean isCompleted) {
        this.id = id;
        this.title = title;
        this.triggerTimeMillis = triggerTimeMillis;
        this.recurrence = recurrence;
        this.isCompleted = isCompleted;
    }

    public long getId() {
        return id;
    }

    @NonNull
    public String getTitle() {
        return title;
    }

    public long getTriggerTimeMillis() {
        return triggerTimeMillis;
    }

    @NonNull
    public String getRecurrence() {
        return recurrence;
    }

    public boolean isCompleted() {
        return isCompleted;
    }

    public void setCompleted(boolean completed) {
        isCompleted = completed;
    }

    @NonNull
    public String getTimeFormatted() {
        SimpleDateFormat sdf = new SimpleDateFormat("h:mm a", Locale.getDefault());
        return sdf.format(new Date(triggerTimeMillis));
    }

    @NonNull
    public String getFormattedTime() {
        return getTimeFormatted();
    }

    @NonNull
    public String getDateFormatted() {
        SimpleDateFormat sdf = new SimpleDateFormat("d MMMM", Locale.getDefault());
        return sdf.format(new Date(triggerTimeMillis));
    }

    @NonNull
    public String getNaturalTimeDescription() {
        long now = System.currentTimeMillis();
        long diff = triggerTimeMillis - now;

        SimpleDateFormat timeFormat = new SimpleDateFormat("h:mm a", Locale.getDefault());
        String timeStr = timeFormat.format(new Date(triggerTimeMillis));

        SimpleDateFormat dayFormat = new SimpleDateFormat("yyyyMMdd", Locale.getDefault());
        String targetDay = dayFormat.format(new Date(triggerTimeMillis));
        String today = dayFormat.format(new Date(now));
        String tomorrow = dayFormat.format(new Date(now + 86400000L));

        if (targetDay.equals(today)) {
            return "aaj " + timeStr;
        } else if (targetDay.equals(tomorrow)) {
            return "kal " + timeStr;
        } else {
            SimpleDateFormat fullDateFormat = new SimpleDateFormat("d MMMM h:mm a", Locale.getDefault());
            return fullDateFormat.format(new Date(triggerTimeMillis));
        }
    }

    @NonNull
    public String getConfirmationPrompt() {
        return getNaturalTimeDescription() + " '" + getTitle() + "' ka reminder. Kya main yeh reminder set kar doon?";
    }

    @NonNull
    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("id", id);
        obj.put("title", title);
        obj.put("triggerTimeMillis", triggerTimeMillis);
        obj.put("recurrence", recurrence);
        obj.put("isCompleted", isCompleted);
        return obj;
    }

    @NonNull
    public static ReminderItem fromJson(@NonNull JSONObject obj) throws JSONException {
        return new ReminderItem(
                obj.getLong("id"),
                obj.getString("title"),
                obj.getLong("triggerTimeMillis"),
                obj.optString("recurrence", "NONE"),
                obj.optBoolean("isCompleted", false)
        );
    }
}
