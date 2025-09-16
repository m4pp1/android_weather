// helper code for requesting your current location
package com.mappy.weather.util.location;

import static com.google.android.gms.location.LocationRequest.PRIORITY_BALANCED_POWER_ACCURACY;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.IntentSender;

import androidx.annotation.NonNull;

import com.google.android.gms.common.api.ResolvableApiException;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.LocationSettingsRequest;
import com.google.android.gms.location.LocationSettingsResponse;
import com.google.android.gms.location.SettingsClient;
import com.google.android.gms.tasks.CancellationTokenSource;
import com.google.android.gms.tasks.OnFailureListener;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.android.gms.tasks.Task;
import com.mappy.weather.common.FLogger;

public class LocationRequest
{
    private static final String TAG = "Weather.Location.Request";

    public interface Callback
    {
        String ErrorCancelled = "Cancelled";
        void OnLocation(float lat, float lon, String errorOrNull);
    }

    // assumes you have already checked and acquired the required permission
    @SuppressLint("MissingPermission")
    public LocationRequest(Context context, Callback callback, Activity activity)
    {
        FLogger.Log(TAG, "StartLocationRequest");
        mCallback = callback;

        // Process
        // - https://developer.android.com/develop/sensors-and-location/location/retrieve-current
        //   and following page
        // Configuring emulator location:
        // - https://stackoverflow.com/questions/2279647/how-to-emulate-gps-location-in-the-android-emulator
        // Handle getting null
        // - https://stackoverflow.com/questions/29441384/fusedlocationapi-getlastlocation-always-null
        // - Opening Google Maps is obviously a terrible fix
        // - Some advocate GoogleApiClient.connect(), but the class is deprecated
        // - Some advocate requestLocationUpdates(), which is advised against in the official docs
        //   https://developer.android.com/develop/sensors-and-location/location/retrieve-current
        // - I've gave in and switched from ACCESS_COARSE_LOCATION to ACCESS_FINE_LOCATION
        //   which worked immediately
        // Only ask once
        // - https://stackoverflow.com/questions/48002441/android-use-fusedlocationproviderclient-to-get-location-once
        // Clearly, Google caches your location, to clear the cache turn Location [services] on and off in Settings
        com.google.android.gms.location.LocationRequest locationRequest = com.google.android.gms.location.LocationRequest.create();
        locationRequest.setNumUpdates(1);
        LocationSettingsRequest.Builder builder = new LocationSettingsRequest.Builder()
                .addLocationRequest(locationRequest);

        SettingsClient client = LocationServices.getSettingsClient(context);
        Task<LocationSettingsResponse> task = client.checkLocationSettings(builder.build());
        task.addOnSuccessListener(new OnSuccessListener<LocationSettingsResponse>()
        {
            @Override
            public void onSuccess(LocationSettingsResponse locationSettingsResponse)
            {
                FusedLocationProviderClient client = LocationServices.getFusedLocationProviderClient(context);
                Task<android.location.Location> lastLocation = client.getCurrentLocation(PRIORITY_BALANCED_POWER_ACCURACY, mRequestCancel.getToken());
                lastLocation.addOnSuccessListener(
                        new OnSuccessListener<android.location.Location>()
                        {
                            @Override
                            public void onSuccess(android.location.Location location)
                            {
                                if (location != null)
                                {
                                    float lat = (float)location.getLatitude();
                                    float lon = (float)location.getLongitude();
                                    callback.OnLocation(lat, lon, null);
                                }
                                else
                                {
                                    String error = "Got null location";
                                    FLogger.Log(TAG, error);
                                    callback.OnLocation(0, 0, error);
                                }
                            }
                        });
                lastLocation.addOnFailureListener(
                        new OnFailureListener()
                        {
                            @Override
                            public void onFailure(@NonNull Exception e)
                            {
                                String error = "GetCurrentLocation threw: " + e.getMessage();

                                FLogger.Log(TAG, error);

                                if (activity != null)
                                    HandleException(activity, e);

                                callback.OnLocation(0, 0, error);
                            }
                        });
            }
        });
        task.addOnFailureListener(new OnFailureListener()
        {
            @Override
            public void onFailure(@NonNull Exception e)
            {
                String error = "CheckLocation threw: " + e.getMessage();

                FLogger.Log(TAG, error);
                if (activity != null)
                    HandleException(activity, e);

                callback.OnLocation(0, 0, error);
            }
        });
    }

    public void Cancel()
    {
        mRequestCancel.cancel();
        mCallback.OnLocation(0, 0, Callback.ErrorCancelled);
    }

    void HandleException(Activity activity, Exception e)
    {
        // handle "6: RESOLUTION_REQUIRED"
        if (e instanceof ResolvableApiException)
        {
            ResolvableApiException rae = (ResolvableApiException)e;
            try
            {
                // this starts another activity
                // it won't attempt to retry, it's up to the caller to issue another Request
                rae.startResolutionForResult(activity, 0);
            }
            catch(IntentSender.SendIntentException e2)
            {
                e2.printStackTrace();
            }
        }
    }

    CancellationTokenSource mRequestCancel = new CancellationTokenSource();
    Callback mCallback;
}
