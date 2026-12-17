package com.navasgroup.parkinglocevent;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.SeekBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class ReminderDialogHelper {

    public interface Listener {
        void onReminderSelected(int minutes);
        void onSilentSelected();
        void onCancelSelected();
    }

    private static final int MIN_MINUTES = 5;
    private static final int MAX_SLIDER_MINUTES = 240;
    private static final int STEP_MINUTES = 5;

    private ReminderDialogHelper() {
    }

    public static void show(Context context, int initialMinutes, Listener listener) {
        View dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_parking_reminder, null);
        SeekBar seekBar = dialogView.findViewById(R.id.reminderSeekBar);
        EditText minutesEdit = dialogView.findViewById(R.id.reminderMinutesEdit);
        View buttonRow = dialogView.findViewById(R.id.reminderButtonRow);
        Button btnRemind = dialogView.findViewById(R.id.btnRemind);
        Button btnSilent = dialogView.findViewById(R.id.btnSilent);
        Button btnCancel = dialogView.findViewById(R.id.btnCancel);

        equalizeButtonWidths(buttonRow, btnRemind, btnSilent, btnCancel);

        int safeInitial = initialMinutes >= 1 ? initialMinutes : ParkingPrefs.DEFAULT_REMINDER_MINUTES;
        seekBar.setMax(MAX_SLIDER_MINUTES);
        attachHourTickMarks(seekBar);
        seekBar.setProgress(clampMinutes(safeInitial));
        minutesEdit.setText(String.valueOf(safeInitial));
        minutesEdit.setSelection(minutesEdit.getText().length());

        final boolean[] isSyncing = {false};

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser || isSyncing[0]) {
                    return;
                }
                isSyncing[0] = true;
                int snapped = snapToStep(progress);
                bar.setProgress(snapped);
                minutesEdit.setText(String.valueOf(snapped));
                minutesEdit.setSelection(minutesEdit.getText().length());
                isSyncing[0] = false;
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
            }
        });

        minutesEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (isSyncing[0]) {
                    return;
                }
                String raw = s.toString().trim();
                if (raw.isEmpty()) {
                    return;
                }
                try {
                    int entered = Integer.parseInt(raw);
                    isSyncing[0] = true;
                    seekBar.setProgress(clampMinutes(entered));
                    isSyncing[0] = false;
                } catch (NumberFormatException ignored) {
                }
            }
        });

        float density = context.getResources().getDisplayMetrics().density;
        int halfInsetPx = Math.round(12 * density);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle("Parking Reminder")
                .setView(dialogView)
                .setBackgroundInsetStart(halfInsetPx)
                .setBackgroundInsetEnd(halfInsetPx)
                .setCancelable(false)
                .create();

        btnRemind.setOnClickListener(v -> {
            int chosenMinutes = parseMinutesOrFallback(minutesEdit, safeInitial);
            dialog.dismiss();
            listener.onReminderSelected(chosenMinutes);
        });

        btnSilent.setOnClickListener(v -> {
            dialog.dismiss();
            listener.onSilentSelected();
        });

        btnCancel.setOnClickListener(v -> {
            dialog.dismiss();
            listener.onCancelSelected();
        });

        dialog.show();

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private static void equalizeButtonWidths(View buttonRow, Button... buttons) {
        int unspec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        int maxMeasured = 0;
        for (Button btn : buttons) {
            btn.measure(unspec, unspec);
            maxMeasured = Math.max(maxMeasured, btn.getMeasuredWidth());
        }
        if (maxMeasured > 0) {
            setButtonWidths(maxMeasured, buttons);
        }

        final int targetWidth = maxMeasured;
        buttonRow.post(() -> {
            int rowWidth = buttonRow.getWidth();
            if (rowWidth <= 0) {
                return;
            }
            int minGapPx = Math.round(6f * buttonRow.getResources().getDisplayMetrics().density);
            int maxAllowedPerButton = (rowWidth - (minGapPx * 2)) / buttons.length;
            if (targetWidth > maxAllowedPerButton && maxAllowedPerButton > 0) {
                setButtonWidths(maxAllowedPerButton, buttons);
            }
        });
    }

    private static void setButtonWidths(int widthPx, Button... buttons) {
        for (Button btn : buttons) {
            ViewGroup.LayoutParams lp = btn.getLayoutParams();
            if (lp != null && lp.width != widthPx) {
                lp.width = widthPx;
                btn.setLayoutParams(lp);
            }
        }
    }

    private static void attachHourTickMarks(SeekBar seekBar) {
        Drawable baseProgress = seekBar.getProgressDrawable();
        if (baseProgress == null) {
            return;
        }
        float density = seekBar.getResources().getDisplayMetrics().density;
        Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        tickPaint.setColor(0x9949454F);
        tickPaint.setStrokeWidth(2f * density);
        float halfTickHeight = 13f * density;

        Drawable tickOverlay = new Drawable() {
            @Override
            public void draw(@NonNull Canvas canvas) {
                Rect bounds = getBounds();
                if (bounds.width() <= 0) {
                    return;
                }
                float cy = bounds.centerY();
                for (int hourMinutes = 60; hourMinutes <= MAX_SLIDER_MINUTES; hourMinutes += 60) {
                    float fraction = hourMinutes / (float) MAX_SLIDER_MINUTES;
                    float x = bounds.left + (bounds.width() * fraction);
                    canvas.drawLine(x, cy - halfTickHeight, x, cy + halfTickHeight, tickPaint);
                }
            }

            @Override
            public void setAlpha(int alpha) {
                tickPaint.setAlpha(alpha);
            }

            @Override
            public void setColorFilter(@Nullable ColorFilter colorFilter) {
                tickPaint.setColorFilter(colorFilter);
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };

        LayerDrawable layered = new LayerDrawable(new Drawable[]{baseProgress, tickOverlay});
        seekBar.setProgressDrawable(layered);
    }

    private static int snapToStep(int rawProgress) {
        int clamped = clampMinutes(rawProgress);
        int snapped = Math.round(clamped / (float) STEP_MINUTES) * STEP_MINUTES;
        return clampMinutes(snapped);
    }

    private static int clampMinutes(int minutes) {
        return Math.max(MIN_MINUTES, Math.min(MAX_SLIDER_MINUTES, minutes));
    }

    private static int parseMinutesOrFallback(EditText editText, int fallback) {
        String raw = editText.getText() != null ? editText.getText().toString().trim() : "";
        if (raw.isEmpty()) {
            return fallback;
        }
        try {
            int val = Integer.parseInt(raw);
            return val >= 1 ? val : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}