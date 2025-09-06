package com.mappy.weather.common;

import android.content.pm.PackageManager;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import java.util.ArrayList;
import java.util.List;

public class PermissionsRequiringActivity
    extends AppCompatActivity
{
    private static final String TAG = "Common.Permissions";
    private static final int RC_ALL = 0;

    public interface Callback
    {
        void OnResult(boolean success);
    }
    private Callback mCallback;

    // Manifest.permission.READ_CALENDAR
    public void StartRequestingPermissions(String[] permissions, Callback callback)
    {
        Log.d(TAG, "StartRequestingPermissions");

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
            mCallback.OnResult(true);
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
                if (grantResults.length > 0 && grantResults[0] != PackageManager.PERMISSION_GRANTED)
                    ShowPermissionsFailedMessage();
                else
                    success = true;
            }
        }

        if (mCallback != null)
            mCallback.OnResult(success);
    }

    private void ShowPermissionsFailedMessage()
    {
        Log.d(TAG, "ShowPermissionsMessage");

        Toast.makeText(this, "Failed to acquire permissions", Toast.LENGTH_SHORT).show();
    }
}
