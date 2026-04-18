package com.mappy.weather.common;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

public class PermissionsRequiringActivity
    extends AppCompatActivity
{
    private static final String TAG = "Common.Permissions";
    private static final int RC_ALL = 0;
    private static final int ACTIVITY_RESULT_SETTINGS = 1000;
    private static final boolean Retry = true;

    public interface Callback
    {
        void OnResult(String[] permissions, boolean success);
    }
    private Callback mCallback;

    // Manifest.permission.READ_CALENDAR
    public void StartRequestingPermissions(String[] permissions, Callback callback)
    {
        Log.d(TAG, "StartRequestingPermissions: " + PermissionsToString(permissions));

        mCallback = callback;

        List<String> missingPermissions = new ArrayList<String>();
        for(String permission : permissions)
        {
            int ret = ContextCompat.checkSelfPermission(getApplicationContext(), permission);
            if (ret != PackageManager.PERMISSION_GRANTED)
                missingPermissions.add(permission);
        }

        if (missingPermissions.isEmpty())
        {
            mCallback.OnResult(permissions, true);
        }
        else
        {
            String[] fixedArray = new String[missingPermissions.size()];
            missingPermissions.toArray(fixedArray);

            ActivityCompat.requestPermissions(this, fixedArray, RC_ALL);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults)
    {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        Log.d(TAG, "onRequestPermissionsResult");

        boolean success = false;
        switch (requestCode)
        {
            case RC_ALL:
            {
                // If request is cancelled, the result arrays are empty.
                ArrayList<String> failedPermissions = new ArrayList<>();
                for(int i = 0; i < grantResults.length; ++i)
                    if (grantResults[i] != PackageManager.PERMISSION_GRANTED)
                        failedPermissions.add(permissions[i]);

                if (failedPermissions.isEmpty())
                    success = true;
                else
                    ShowPermissionsFailedMessage(permissions, failedPermissions);
            }
        }

        // only fire callback on success, otherwise we will have called ShowPermissionsFailedMessage()
        if (mCallback != null && success)
        {
            Log.d(TAG, "callback: true");
            mCallback.OnResult(permissions, true);
        }
    }

    private void ShowPermissionsFailedMessage(@NonNull String[] allPermissions, @NonNull ArrayList<String> failedPermissions)
    {
        Log.d(TAG, "ShowPermissionsMessage"
                + " allPermissions:" + PermissionsToString(allPermissions)
                + " failedPermissions:" + PermissionsToString(failedPermissions.toArray(new String[failedPermissions.size()])));

        if (Retry)
        {
            String message = "Failed to acquire permissions:";
            for(String perm : failedPermissions)
            {
                message += "\n";
                message += perm;
            }

            AlertDialog.Builder builder = new AlertDialog.Builder(this);
            builder.setMessage(message);
            builder.setPositiveButton("Settings", (dialog, which) -> { dialog.dismiss(); PermissionsFailed_OpenSettings(allPermissions); });
            builder.setNegativeButton("Cancel",   (dialog, which) -> { dialog.dismiss(); PermissionsFailed_Cancel(allPermissions); } );
            builder.setOnCancelListener(dialog ->                        { dialog.dismiss(); PermissionsFailed_Cancel(allPermissions); } );
            builder.create().show();
        }
        else
        {
            Toast.makeText(this, "Failed to acquire permissions", Toast.LENGTH_SHORT).show();
            Log.d(TAG, "callback: false (no retry)");
        }
    }

    String[] mSettingsPermissions; // idk a way to get this in and out of the settings intent

    private void PermissionsFailed_OpenSettings(@NonNull String[] permissions)
    {
        Log.d(TAG, "Opening settings: " + PermissionsToString(permissions));

        mSettingsPermissions = permissions;

        // thanks https://stackoverflow.com/a/46387833
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        Uri uri = Uri.fromParts("package", getPackageName(), null);
        intent.setData(uri);
        startActivityForResult(intent, ACTIVITY_RESULT_SETTINGS); // note: we'll callback onActivityResult
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data)
    {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == ACTIVITY_RESULT_SETTINGS)
        {
            if (mSettingsPermissions != null)
            {
                Log.d(TAG, "Settings result - retry: " + PermissionsToString(mSettingsPermissions));
                StartRequestingPermissions(mSettingsPermissions, mCallback);
            }
            else
            {
                // - activity was killed during the permissions dialog and android has called onCreate.
                //   this actually happens reasonably often, clicking 'deny all' is pretty much 100%.
                // - since mSettingsPermissions is now null, we definitely can't go round to
                //   StartRequestingPermissions() again because we'd dereference that null
                // - also as the activity has been killed, it's pointless trying to raise a callback
                //   as our derived class would have forgotten about it anyway
                Log.d(TAG, "Settings result - activity killed, giving up");
            }
        }
    }

    private void PermissionsFailed_Cancel(@NonNull String[] permissions)
    {
        if (mCallback != null)
        {
            Log.d(TAG, "callback: false (cancel)");

            mCallback.OnResult(permissions, false);
        }
    }

    private String PermissionsToString(String[] permissions)
    {
        if (permissions == null)
            return "null";

        StringBuilder builder = new StringBuilder();
        for(String permission : permissions)
        {
            if (builder.length() > 0)
                builder.append("+");
            builder.append(permission);
        }
        return builder.toString();
    }
}
