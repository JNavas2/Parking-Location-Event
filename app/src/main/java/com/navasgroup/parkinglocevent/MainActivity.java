package com.navasgroup.parkinglocevent;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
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

    private static final String URL_REVIEW_MARKET =
            "market://details?id=com.navasgroup.parkinglocevent";
    private static final String URL_REVIEW_WEB =
            "https://play.google.com/store/apps/details?id=com.navasgroup.parkinglocevent";
    private static final String URL_ISSUE =
            "https://github.com/JNavas2/Parking-Location-Event/issues";
    private static final String URL_HELP =
            "https://github.com/JNavas2/Parking-Location-Event/blob/main/README.md";

    private ScrollView setupContainer;
    private CheckBox enableRemindersCheckbox;
    private TextView calendarListLabel;
    private RadioGroup calendarRadioGroup;
    private Button saveAndCloseButton;
    private Button refreshCalendarsButton;
    private Button reviewButton;
    private Button issueButton;
    private Button helpButton;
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
                        showSetupError(getString(R.string.error_calendar_permission));
                    }
                } else {
                    if (calendarGranted && preciseLocationGranted) {
                        verifyCalendarAndExecute();
                    } else if (!preciseLocationGranted) {
                        fallbackToSetupWithError(getString(R.string.error_precise_location_required));
                    } else {
                        fallbackToSetupWithError(getString(R.string.error_calendar_save_permission));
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
        reviewButton = findViewById(R.id.reviewButton);
        issueButton = findViewById(R.id.issueButton);
        helpButton = findViewById(R.id.helpButton);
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
                Toast.makeText(this, R.string.toast_settings_saved, Toast.LENGTH_SHORT).show();
            } else {
                parkingPrefs.clearCalendarId();
                Toast.makeText(this, R.string.toast_no_calendar_selected, Toast.LENGTH_SHORT).show();
            }
            finish();
        });

        reviewButton.setOnClickListener(v -> openPlayStoreReview());
        issueButton.setOnClickListener(v -> openExternalUrl(URL_ISSUE));
        helpButton.setOnClickListener(v -> openExternalUrl(URL_HELP));

        if (hasCalendarPermissions()) {
            loadWritableCalendars();
        } else {
            requestAllPermissions();
        }
    }

    private void openPlayStoreReview() {
        try {
            Intent marketIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(URL_REVIEW_MARKET));
            marketIntent.setPackage("com.android.vending");
            marketIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(marketIntent);
        } catch (ActivityNotFoundException e) {
            openExternalUrl(URL_REVIEW_WEB);
        } catch (Exception e) {
            Toast.makeText(this, R.string.toast_unable_open_link, Toast.LENGTH_SHORT).show();
        }
    }

    private void openExternalUrl(String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, R.string.toast_unable_open_link, Toast.LENGTH_SHORT).show();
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
                        showSetupError(getString(R.string.error_no_writable_calendars));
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
                String detail = e.getLocalizedMessage() != null
                        ? e.getLocalizedMessage()
                        : getString(R.string.error_unknown);
                mainHandler.post(() -> showSetupError(getString(R.string.error_reading_calendars_fmt, detail)));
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
        statusText.setText(R.string.status_checking_calendar);

        if (hasCalendarPermissions() && hasPreciseLocationPermission()) {
            verifyCalendarAndExecute();
        } else {
            requestAllPermissions();
        }
    }

    private void verifyCalendarAndExecute() {
        long calendarId = parkingPrefs.getCalendarId();
        if (calendarId <= 0L) {
            enterSetupMode(getString(R.string.error_no_calendar_selected));
            return;
        }

        executor.execute(() -> {
            boolean workable = calendarHelper.isCalendarWorkable(calendarId);
            mainHandler.post(() -> {
                if (!workable) {
                    fallbackToSetupWithError(getString(R.string.error_calendar_unavailable));
                } else {
                    acquireGpsAndProceed(calendarId);
                }
            });
        });
    }

    private void acquireGpsAndProceed(long calendarId) {
        actionProgress.setVisibility(View.VISIBLE);
        statusText.setText(R.string.status_acquiring_gps);

        locationHelper.acquirePreciseLocation(new LocationHelper.Callback() {
            @Override
            public void onProgress(float accuracyMeters) {
                statusText.setText(getString(R.string.status_refining_gps_fmt, accuracyMeters));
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
        statusText.setText(R.string.status_set_parking_reminder);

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
        statusText.setText(R.string.status_saving_to_calendar);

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
                String errorMsg = e.getLocalizedMessage() != null
                        ? e.getLocalizedMessage()
                        : getString(R.string.error_failed_save_event);
                mainHandler.post(() -> fallbackToSetupWithError(errorMsg));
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