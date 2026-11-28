package com.navasgroup.parkinglocevent;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

public class LocationHelper {

    public interface Callback {
        void onProgress(float accuracyMeters);
        void onLocationAcquired(Location location);
        void onError(String message);
    }

    private static final float TARGET_ACCURACY_METERS = 25.0f;
    private static final long GPS_TIMEOUT_MS = 12_000L;
    private static final long MAX_FIX_AGE_MS = 15_000L;

    private final FusedLocationProviderClient locationClient;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private LocationCallback activeCallback;
    private Runnable timeoutRunnable;
    private Location bestLocationSoFar;
    private boolean handled = false;

    public LocationHelper(Context context) {
        this.locationClient = LocationServices.getFusedLocationProviderClient(context);
    }

    @SuppressLint("MissingPermission")
    public void acquirePreciseLocation(Callback callback) {
        stop();
        bestLocationSoFar = null;
        handled = false;

        LocationRequest request = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
                .setMinUpdateIntervalMillis(500L)
                .setWaitForAccurateLocation(true)
                .build();

        activeCallback = new LocationCallback() {
            @Override
            public void onLocationResult(@NonNull LocationResult locationResult) {
                if (handled) {
                    return;
                }
                for (Location loc : locationResult.getLocations()) {
                    if (loc == null) {
                        continue;
                    }
                    long ageMs = System.currentTimeMillis() - loc.getTime();
                    if (ageMs > MAX_FIX_AGE_MS) {
                        continue;
                    }

                    if (bestLocationSoFar == null || loc.getAccuracy() < bestLocationSoFar.getAccuracy()) {
                        bestLocationSoFar = loc;
                    }

                    callback.onProgress(loc.getAccuracy());

                    if (loc.hasAccuracy() && loc.getAccuracy() <= TARGET_ACCURACY_METERS) {
                        completeWithLocation(callback, loc);
                        return;
                    }
                }
            }
        };

        timeoutRunnable = () -> {
            if (handled) {
                return;
            }
            if (bestLocationSoFar != null) {
                completeWithLocation(callback, bestLocationSoFar);
            } else {
                stop();
                callback.onError("Timed out waiting for GPS signal. Ensure Location is turned on.");
            }
        };

        mainHandler.postDelayed(timeoutRunnable, GPS_TIMEOUT_MS);
        locationClient.requestLocationUpdates(request, activeCallback, Looper.getMainLooper())
                .addOnFailureListener(e -> {
                    if (!handled) {
                        stop();
                        callback.onError(e.getLocalizedMessage() != null
                                ? e.getLocalizedMessage()
                                : "Failed to start GPS.");
                    }
                });
    }

    private void completeWithLocation(Callback callback, Location location) {
        if (handled) {
            return;
        }
        handled = true;
        stop();
        callback.onLocationAcquired(location);
    }

    public void stop() {
        if (timeoutRunnable != null) {
            mainHandler.removeCallbacks(timeoutRunnable);
            timeoutRunnable = null;
        }
        if (activeCallback != null) {
            locationClient.removeLocationUpdates(activeCallback);
            activeCallback = null;
        }
    }
}