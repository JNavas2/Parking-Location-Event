package com.navasgroup.parkinglocevent;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

public class CalendarHelper {

    public static final String EVENT_TITLE = "Parking Location";
    public static final long EVENT_BLOCK_DURATION_MS = 15L * 60L * 1000L;

    public static class CalendarItem {
        public final long id;
        public final String label;

        public CalendarItem(long id, String label) {
            this.id = id;
            this.label = label;
        }
    }

    private final ContentResolver contentResolver;

    public CalendarHelper(Context context) {
        this.contentResolver = context.getContentResolver();
    }

    public List<CalendarItem> queryWritableGoogleCalendars() {
        List<CalendarItem> result = new ArrayList<>();
        String[] projection = new String[]{
                CalendarContract.Calendars._ID,
                CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                CalendarContract.Calendars.ACCOUNT_NAME,
                CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
                CalendarContract.Calendars.IS_PRIMARY
        };
        String selection = CalendarContract.Calendars.ACCOUNT_TYPE + " = ? AND " +
                CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL + " >= ?";
        String[] selectionArgs = new String[]{
                "com.google",
                String.valueOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR)
        };
        String sortOrder = CalendarContract.Calendars.IS_PRIMARY + " DESC, " +
                CalendarContract.Calendars.ACCOUNT_NAME + " ASC, " +
                CalendarContract.Calendars.CALENDAR_DISPLAY_NAME + " ASC";

        try (Cursor cursor = contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder
        )) {
            if (cursor != null) {
                int idIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID);
                int nameIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME);
                int accountIdx = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_NAME);

                while (cursor.moveToNext()) {
                    long id = cursor.getLong(idIdx);
                    String displayName = cursor.getString(nameIdx);
                    String accountName = cursor.getString(accountIdx);

                    if (displayName == null || displayName.isEmpty()) {
                        displayName = "Unnamed Calendar (" + id + ")";
                    }

                    String label;
                    if (accountName != null && !accountName.isEmpty() && !displayName.equalsIgnoreCase(accountName)) {
                        label = displayName + " (" + accountName + ")";
                    } else {
                        label = displayName;
                    }

                    result.add(new CalendarItem(id, label));
                }
            }
        }
        return result;
    }

    public boolean isCalendarWorkable(long calendarId) {
        if (calendarId <= 0L) {
            return false;
        }
        String[] projection = new String[]{CalendarContract.Calendars._ID};
        String selection = CalendarContract.Calendars._ID + " = ? AND " +
                CalendarContract.Calendars.ACCOUNT_TYPE + " = ? AND " +
                CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL + " >= ?";
        String[] selectionArgs = new String[]{
                String.valueOf(calendarId),
                "com.google",
                String.valueOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR)
        };

        try (Cursor cursor = contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null
        )) {
            return cursor != null && cursor.moveToFirst();
        } catch (Exception e) {
            return false;
        }
    }

    public String insertParkingEvent(
            long calendarId,
            double lat,
            double lng,
            float accuracyMeters,
            int offsetMinutes,
            boolean withReminder
    ) {
        long parkedAtMillis = System.currentTimeMillis();
        long eventStartMillis = withReminder
                ? parkedAtMillis + (offsetMinutes * 60L * 1000L)
                : parkedAtMillis;
        long eventEndMillis = eventStartMillis + EVENT_BLOCK_DURATION_MS;

        SimpleDateFormat timeFmt = new SimpleDateFormat("h:mm a", Locale.getDefault());
        String parkedTimeStr = timeFmt.format(new Date(parkedAtMillis));
        String eventStartTimeStr = timeFmt.format(new Date(eventStartMillis));

        String mapsUrl = "https://www.google.com/maps/search/?api=1&query=" + lat + "," + lng;
        String description = mapsUrl + String.format(
                Locale.US,
                "\nParked at: %s\nAccuracy: ±%.0fm",
                parkedTimeStr,
                accuracyMeters
        );

        ContentValues eventValues = new ContentValues();
        eventValues.put(CalendarContract.Events.DTSTART, eventStartMillis);
        eventValues.put(CalendarContract.Events.DTEND, eventEndMillis);
        eventValues.put(CalendarContract.Events.TITLE, EVENT_TITLE);
        eventValues.put(CalendarContract.Events.DESCRIPTION, description);
        eventValues.put(CalendarContract.Events.EVENT_LOCATION, lat + ", " + lng);
        eventValues.put(CalendarContract.Events.CALENDAR_ID, calendarId);
        eventValues.put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().getID());
        eventValues.put(CalendarContract.Events.HAS_ALARM, withReminder ? 1 : 0);

        Uri eventUri = contentResolver.insert(CalendarContract.Events.CONTENT_URI, eventValues);
        if (eventUri == null) {
            throw new IllegalStateException("Calendar provider rejected the event. Verify the selected calendar still exists.");
        }

        long eventId = ContentUris.parseId(eventUri);

        // Strip any default reminders automatically attached by the calendar provider
        contentResolver.delete(
                CalendarContract.Reminders.CONTENT_URI,
                CalendarContract.Reminders.EVENT_ID + " = ?",
                new String[]{String.valueOf(eventId)}
        );

        if (withReminder) {
            ContentValues reminderValues = new ContentValues();
            reminderValues.put(CalendarContract.Reminders.EVENT_ID, eventId);
            reminderValues.put(CalendarContract.Reminders.MINUTES, 0);
            reminderValues.put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT);
            contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, reminderValues);
        }

        return eventStartTimeStr;
    }
}