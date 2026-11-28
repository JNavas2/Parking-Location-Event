package com.navasgroup.parkinglocevent;

import android.content.Context;
import android.content.SharedPreferences;

public class ParkingPrefs {

    private static final String PREFS_NAME = "parking_location_event_prefs";
    private static final String KEY_CALENDAR_ID = "calendar_id";
    private static final String KEY_REMINDERS_ENABLED = "reminders_enabled";
    private static final String KEY_LAST_REMINDER_MINUTES = "last_reminder_minutes";

    public static final int DEFAULT_REMINDER_MINUTES = 55;

    private final SharedPreferences prefs;

    public ParkingPrefs(Context context) {
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public long getCalendarId() {
        return prefs.getLong(KEY_CALENDAR_ID, -1L);
    }

    public void setCalendarId(long calendarId) {
        prefs.edit().putLong(KEY_CALENDAR_ID, calendarId).apply();
    }

    public void clearCalendarId() {
        prefs.edit().remove(KEY_CALENDAR_ID).apply();
    }

    public boolean isRemindersEnabled() {
        return prefs.getBoolean(KEY_REMINDERS_ENABLED, true);
    }

    public void setRemindersEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_REMINDERS_ENABLED, enabled).apply();
    }

    public int getLastReminderMinutes() {
        int val = prefs.getInt(KEY_LAST_REMINDER_MINUTES, DEFAULT_REMINDER_MINUTES);
        return val >= 1 ? val : DEFAULT_REMINDER_MINUTES;
    }

    public void setLastReminderMinutes(int minutes) {
        if (minutes >= 1) {
            prefs.edit().putInt(KEY_LAST_REMINDER_MINUTES, minutes).apply();
        }
    }
}