package com.navasgroup.parkinglocevent;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    public static final String ACTION_SETTINGS = "com.navasgroup.parkinglocevent.ACTION_SETTINGS";

    private ScrollView setupContainer;
    private CheckBox enableRemindersCheckbox;
    private TextView calendarListLabel;
    private RadioGroup calendarRadioGroup;
    private Button saveAndCloseButton;
    private Button refreshCalendarsButton;
    private TextView setupErrorText;

    private LinearLayout actionContainer;
    private ProgressBar actionProgress;
    private TextView statusText;

    private ParkingPrefs parkingPrefs;
    private CalendarHelper calendarHelper;
    private LocationHelper locationHelper;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private long selectedCalendarId = -1L;
    private boolean isSetupMode = false;

    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), results -> {
                Boolean readCal = results.get(Manifest.permission.READ_CALENDAR);
                Boolean writeCal = results.get(Manifest.permission.WRITE_CALENDAR);
                Boolean fineLoc = results.get(Manifest.permission.ACCESS_FINE_LOCATION);

                boolean calendarGranted = Boolean.TRUE.equals(readCal) && Boolean.TRUE.equals(writeCal);
                boolean preciseLocationGranted = Boolean.TRUE.equals(fineLoc);

                if (isSetupMode) {
                    if (calendarGranted) {
                        loadWritableCalendars();
                    } else {
                        showSetupError("Calendar permission is required to read writable calendars on this device.");
                    }
                } else {
                    if (calendarGranted && preciseLocationGranted) {
                        verifyCalendarAndExecute();
                    } else if (!preciseLocationGranted) {
                        fallbackToSetupWithError("Precise Location permission is required (not Approximate). Please allow Precise location in App Info > Permissions.");
                    } else {
                        fallbackToSetupWithError("Calendar permission is required to save your parking location.");
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        parkingPrefs = new ParkingPrefs(this);
        calendarHelper = new CalendarHelper(this);
        locationHelper = new LocationHelper(this);

        bindViews();
        handleLaunchIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleLaunchIntent(intent);
    }

    private void handleLaunchIntent(Intent intent) {
        boolean openSettings = intent != null && ACTION_SETTINGS.equals(intent.getAction());
        if (openSettings || parkingPrefs.getCalendarId() <= 0L) {
            enterSetupMode(null);
        } else {
            enterActionMode();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        locationHelper.stop();
        executor.shutdown();
    }

    private void bindViews() {
        setupContainer = findViewById(R.id.setupContainer);
        enableRemindersCheckbox = findViewById(R.id.enableRemindersCheckbox);
        calendarListLabel = findViewById(R.id.calendarListLabel);
        calendarRadioGroup = findViewById(R.id.calendarRadioGroup);
        saveAndCloseButton = findViewById(R.id.saveAndCloseButton);
        refreshCalendarsButton = findViewById(R.id.refreshCalendarsButton);
        setupErrorText = findViewById(R.id.setupErrorText);

        actionContainer = findViewById(R.id.actionContainer);
        actionProgress = findViewById(R.id.actionProgress);
        statusText = findViewById(R.id.statusText);
    }

    // ==================== AUDIO FEEDBACK ====================

    private void playDingTone() {
        playTone(ToneGenerator.TONE_PROP_ACK, 300);
    }

    private void playBuzzerTone() {
        playTone(ToneGenerator.TONE_PROP_NACK, 500);
    }

    private void playTone(int toneType, int durationMs) {
        try {
            ToneGenerator toneGen = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100);
            toneGen.startTone(toneType, durationMs);
            mainHandler.postDelayed(toneGen::release, durationMs + 100L);
        } catch (Exception ignored) {
        }
    }

    // ==================== SETUP FLOW ====================

    private void enterSetupMode(String initialErrorMessage) {
        isSetupMode = true;
        locationHelper.stop();
        actionContainer.setVisibility(View.GONE);
        setupContainer.setVisibility(View.VISIBLE);
        saveAndCloseButton.setEnabled(true);

        enableRemindersCheckbox.setChecked(parkingPrefs.isRemindersEnabled());

        if (initialErrorMessage != null && !initialErrorMessage.isEmpty()) {
            showSetupError(initialErrorMessage);
        } else {
            setupErrorText.setVisibility(View.GONE);
        }

        refreshCalendarsButton.setOnClickListener(v -> {
            setupErrorText.setVisibility(View.GONE);
            if (hasCalendarPermissions()) {
                loadWritableCalendars();
            } else {
                requestAllPermissions();
            }
        });

        calendarRadioGroup.setOnCheckedChangeListener((group, checkedId) -> {
            RadioButton radio = calendarRadioGroup.findViewById(checkedId);
            if (radio != null && radio.getTag() instanceof Long) {
                selectedCalendarId = (Long) radio.getTag();
            } else {
                selectedCalendarId = -1L;
            }
        });

        saveAndCloseButton.setOnClickListener(v -> {
            parkingPrefs.setRemindersEnabled(enableRemindersCheckbox.isChecked());

            if (selectedCalendarId > 0L) {
                parkingPrefs.setCalendarId(selectedCalendarId);
                Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show();
            } else {
                parkingPrefs.clearCalendarId();
                Toast.makeText(this, "No workable calendar selected. Setup will appear on next launch.", Toast.LENGTH_SHORT).show();
            }
            finish();
        });

        if (hasCalendarPermissions()) {
            loadWritableCalendars();
        } else {
            requestAllPermissions();
        }
    }

    private void loadWritableCalendars() {
        calendarRadioGroup.removeAllViews();
        calendarListLabel.setVisibility(View.GONE);
        saveAndCloseButton.setEnabled(true);
        selectedCalendarId = -1L;

        long previousCalId = parkingPrefs.getCalendarId();

        executor.execute(() -> {
            try {
                List<CalendarHelper.CalendarItem> calendars = calendarHelper.queryWritableGoogleCalendars();
                mainHandler.post(() -> {
                    if (calendars.isEmpty()) {
                        showSetupError("No writable Google calendars found on this device. Make sure a Google account is added in Android Settings > Accounts and Calendar sync is enabled.");
                        return;
                    }

                    calendarListLabel.setVisibility(View.VISIBLE);
                    for (int i = 0; i < calendars.size(); i++) {
                        CalendarHelper.CalendarItem item = calendars.get(i);
                        RadioButton rb = new RadioButton(MainActivity.this);
                        rb.setId(View.generateViewId());
                        rb.setText(item.label);
                        rb.setTag(item.id);
                        calendarRadioGroup.addView(rb);

                        if (item.id == previousCalId || (previousCalId <= 0L && i == 0)) {
                            rb.setChecked(true);
                        }
                    }
                });
            } catch (Exception e) {
                mainHandler.post(() -> showSetupError("Error reading calendars: " +
                        (e.getLocalizedMessage() != null ? e.getLocalizedMessage() : "Unknown error")));
            }
        });
    }

    private void showSetupError(String message) {
        setupErrorText.setText(message);
        setupErrorText.setVisibility(View.VISIBLE);
    }

    // ==================== ACTION FLOW ====================

    private void enterActionMode() {
        isSetupMode = false;
        setupContainer.setVisibility(View.GONE);
        actionContainer.setVisibility(View.VISIBLE);
        actionProgress.setVisibility(View.VISIBLE);
        statusText.setText("Checking calendar...");

        if (hasCalendarPermissions() && hasPreciseLocationPermission()) {
            verifyCalendarAndExecute();
        } else {
            requestAllPermissions();
        }
    }

    private void verifyCalendarAndExecute() {
        long calendarId = parkingPrefs.getCalendarId();
        if (calendarId <= 0L) {
            enterSetupMode("No calendar selected. Please choose a calendar.");
            return;
        }

        executor.execute(() -> {
            boolean workable = calendarHelper.isCalendarWorkable(calendarId);
            mainHandler.post(() -> {
                if (!workable) {
                    fallbackToSetupWithError("Saved calendar is no longer available or writable. Please select a calendar.");
                } else {
                    acquireGpsAndProceed(calendarId);
                }
            });
        });
    }

    private void acquireGpsAndProceed(long calendarId) {
        actionProgress.setVisibility(View.VISIBLE);
        statusText.setText("Acquiring precise GPS lock...");

        locationHelper.acquirePreciseLocation(new LocationHelper.Callback() {
            @Override
            public void onProgress(float accuracyMeters) {
                statusText.setText(String.format(Locale.US, "Refining GPS (±%.0fm)...", accuracyMeters));
            }

            @Override
            public void onLocationAcquired(Location location) {
                onFinalLocationAcquired(calendarId, location);
            }

            @Override
            public void onError(String message) {
                fallbackToSetupWithError(message);
            }
        });
    }

    private void onFinalLocationAcquired(long calendarId, Location location) {
        if (!parkingPrefs.isRemindersEnabled()) {
            saveEventAndFinish(calendarId, location, 0, false);
            return;
        }

        actionProgress.setVisibility(View.GONE);
        statusText.setText("Set parking reminder");

        ReminderDialogHelper.show(
                this,
                parkingPrefs.getLastReminderMinutes(),
                new ReminderDialogHelper.Listener() {
                    @Override
                    public void onReminderSelected(int minutes) {
                        parkingPrefs.setLastReminderMinutes(minutes);
                        saveEventAndFinish(calendarId, location, minutes, true);
                    }

                    @Override
                    public void onSilentSelected() {
                        saveEventAndFinish(calendarId, location, 0, false);
                    }

                    @Override
                    public void onCancelSelected() {
                        finish();
                    }
                }
        );
    }

    private void saveEventAndFinish(
            long calendarId,
            Location location,
            int offsetMinutes,
            boolean withReminder
    ) {
        actionProgress.setVisibility(View.VISIBLE);
        statusText.setText("Saving to calendar...");

        executor.execute(() -> {
            try {
                String eventTimeStr = calendarHelper.insertParkingEvent(
                        calendarId,
                        location.getLatitude(),
                        location.getLongitude(),
                        location.getAccuracy(),
                        offsetMinutes,
                        withReminder
                );

                mainHandler.post(() -> {
                    playDingTone();
                    String toastMsg = withReminder
                            ? String.format(Locale.US, "Reminder set for %s (±%.0fm)", eventTimeStr, location.getAccuracy())
                            : String.format(Locale.US, "Parking location saved (±%.0fm)", location.getAccuracy());
                    Toast.makeText(MainActivity.this, toastMsg, Toast.LENGTH_SHORT).show();
                    finish();
                });
            } catch (Exception e) {
                mainHandler.post(() -> fallbackToSetupWithError(
                        e.getLocalizedMessage() != null ? e.getLocalizedMessage() : "Failed to save calendar event."
                ));
            }
        });
    }

    private void fallbackToSetupWithError(String message) {
        locationHelper.stop();
        playBuzzerTone();
        parkingPrefs.clearCalendarId();
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        enterSetupMode(message);
    }

    // ==================== PERMISSIONS ====================

    private boolean hasCalendarPermissions() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
                && ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasPreciseLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestAllPermissions() {
        permissionLauncher.launch(new String[]{
                Manifest.permission.READ_CALENDAR,
                Manifest.permission.WRITE_CALENDAR,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
        });
    }
}