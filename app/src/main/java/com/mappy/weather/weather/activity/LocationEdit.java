package com.mappy.weather.weather.activity;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import com.mappy.weather.R;
import com.mappy.weather.common.Download;
import com.mappy.weather.common.PermissionsRequiringActivity;
import com.mappy.weather.weather.location.LocationData;
import com.mappy.weather.weather.location.LocationRequest;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

public class LocationEdit
    extends PermissionsRequiringActivity
    implements LocationRequest.Callback, PermissionsRequiringActivity.Callback
{
    private static final String TAG = "Weather.LocationEdit";

    public static final String ExtraGuid = "guid";
    public static final String ExtraName = "name";
    public static final String ExtraLat = "lat";
    public static final String ExtraLon = "lon";

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.weather_location_edit);

        mNameEdit = findViewById(R.id.loc_name_edit);
        mLatEdit = findViewById(R.id.loc_lat_edit);
        mLonEdit = findViewById(R.id.loc_lon_edit);

        TextView header = findViewById(R.id.loc_heading_add_edit);

        mGUID = getIntent().getStringExtra(ExtraGuid);
        if (mGUID == null)
        {
            header.setText(R.string.loc_heading_add);
            mLatEdit.setText("0");
            mLonEdit.setText("0");
        }
        else
        {
            header.setText(R.string.loc_heading_edit);

            String name = getIntent().getStringExtra(ExtraName);
            float lat = getIntent().getFloatExtra(ExtraLat, 0);
            float lon = getIntent().getFloatExtra(ExtraLon, 0);

            mNameEdit.setText(name);
            mLatEdit.setText(Float.toString(lat));
            mLonEdit.setText(Float.toString(lon));
        }

        Button findButton = findViewById(R.id.loc_find_button);
        findButton.setOnClickListener(v -> { OnFindClicked(); });

        Button pasteButton = findViewById(R.id.loc_paste_button);
        pasteButton.setOnClickListener(v-> { OnPasteClicked(); });

        Button showButton = findViewById(R.id.loc_show_button);
        showButton.setOnClickListener(v-> { OnShowClicked(); });

        Button saveButton = findViewById(R.id.loc_save_button);
        saveButton.setOnClickListener(v -> { OnSaveClicked(); });
    }

    void OnSaveClicked()
    {
        String newName = mNameEdit.getText().toString();
        if (newName.length() > 0)
        {
            try
            {
                float newLat = Float.parseFloat(mLatEdit.getText().toString());
                float newLon = Float.parseFloat(mLonEdit.getText().toString());

                ArrayList<LocationData> locations = LocationData.GetMutableLocations(this);
                if (mGUID == null)
                {
                    // add
                    LocationData location = new LocationData(newName, newLat, newLon, null);
                    locations.add(location);
                }
                else
                {
                    // edit
                    for(LocationData location : locations)
                    {
                        if (location.mGUID.equals(mGUID))
                        {
                            location.mName = newName;
                            location.mLat = newLat;
                            location.mLon = newLon;
                        }
                    }
                }
                LocationData.SaveLocations(this);

                // pop back to previous activity
                finish();
            }
            catch(NumberFormatException e)
            {
                Toast.makeText(this, e.toString(), Toast.LENGTH_SHORT).show(); // TODO: LOC
            }
        }
        else
            Toast.makeText(this, "No name specified", Toast.LENGTH_SHORT).show(); // TODO: LOC
    }

    void OnFindClicked()
    {
        String[] permissions =
        {
            Manifest.permission.ACCESS_FINE_LOCATION,
        };
        StartRequestingPermissions(permissions, this);
    }

    AlertDialog mAlert;
    LocationRequest mLocationRequest;

    // PermissionsRequiringActivity.Callback
    public void OnResult(boolean success)
    {
        if (success)
        {
            mLocationRequest = new LocationRequest(this, this, this);

            // Force a style or we get white text on a white background (likely as my default style is awful)
            AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.AlertStyle);
            builder.setMessage(R.string.loc_find_finding_label);
            builder.setNegativeButton(R.string.loc_find_cancel_button, (dialog, which) -> CancelFind());
            builder.setOnCancelListener(dialog -> CancelFind());
            mAlert = builder.create();
            mAlert.show();
        }
    }

    public void CancelFind()
    {
        mLocationRequest.Cancel();
        mLocationRequest = null;
        CloseAlert();
    }

    void CloseAlert()
    {
        if (mAlert != null)
            mAlert.hide();
        mAlert = null;
    }

    // implement weather.location.Request
    @Override
    public void OnLocation(float lat, float lon, String errorOrNull)
    {
        CloseAlert();

        if (errorOrNull == null)
        {
            mLatEdit.setText(Float.toString(lat));
            mLonEdit.setText(Float.toString(lon));
        }
        else if (errorOrNull != LocationRequest.Callback.ErrorCancelled)
        {
            Toast.makeText(this, "Failed to acquire location: " + errorOrNull, Toast.LENGTH_SHORT).show();
        }
    }

    private void OnShowClicked()
    {
        try
        {
            float lat = Float.parseFloat(mLatEdit.getText().toString());
            float lon = Float.parseFloat(mLonEdit.getText().toString());

            // https://developers.google.com/maps/documentation/urls/android-intents
            // - my sdk 28 came without google play store support enabled
            //   (see PlayStore.enabled in your avd device details)
            // - so when we launch google maps it says its out of date
            //   but cannot update itself
            // - to fix, follow the process here: https://stackoverflow.com/a/62680014
            //   note to be able to see the play store in the link,
            //   in sdk manager you need to 'show package details'
            Uri gmmIntentUri = Uri.parse("geo:" + lat + "," + lon);
            Intent mapIntent = new Intent(Intent.ACTION_VIEW, gmmIntentUri);
            mapIntent.setPackage("com.google.android.apps.maps");
            if (mapIntent.resolveActivity(getPackageManager()) != null)
            {
                startActivity(mapIntent);
            }
        }
        catch(NumberFormatException e)
        {
            Toast.makeText(this, e.toString(), Toast.LENGTH_SHORT).show(); // TODO: LOC
        }
    }

    private void OnPasteClicked()
    {
        try
        {
            // Get text from clipboard
            ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            ClipData clipData = clipboard.getPrimaryClip();
            if (clipData == null)
                return;

            ClipData.Item item = clipData.getItemAt(0);
            String plusCode = item.getText().toString(); // TODO: ideally we'd do some validation here

            // https://support.google.com/maps/thread/6081030/is-there-a-way-to-convert-a-plus-code-in-google-maps-to-lattitude-and-longitude?hl=en
            // - plus codes are cool!
            // - you can decode long codes with: https://github.com/google/open-location-code
            // - but not the short codes, which google maps gives from the app and the website
            // - short codes are { a 4+2 character string, space delimiter, a location string }
            // - the plus codes website can decode those, but otherwise you need a geocoder
            // - google have their own api, but you can't use it without supplying billing info
            //   and i'm not putting an api key with my billing info on github :P
            // - so, this free one seems great:
            //   - Please don't rinse my API key, get your own (free at low usage!) :)
            //   - acquired from: https://www.geoapify.com/tools/geocoding-online/
            //   - you can test by pasting your short code here https://www.geoapify.com/geocoding-api/
            //   - signup link is further down the page
            String apiKey = "7839e1adb86e4f2381169c8d4b4c9568";
            String urlEncodePlusCode = URLEncoder.encode(plusCode, StandardCharsets.UTF_8.toString());
            String url = "https://api.geoapify.com/v1/geocode/search?text=" + urlEncodePlusCode + "&format=json&apiKey=" + apiKey;
            String jsonString = Download.Download(url, null);

            String error = null;
            if (jsonString == null)
                error = "null string";
            else
            {
                JSONObject root = new JSONObject(jsonString);
                JSONArray results = root.getJSONArray("results");
                if (results.length() == 0)
                    error = "No results";
                else
                {
                    for(int i = 0; i < results.length(); ++i)
                    {
                        JSONObject result = results.getJSONObject(i);
                        String name = null;
                        if (result.has("name"))
                            name = result.getString("name");
                        else if (result.has("formatted"))
                            name = result.getString("formatted");
                        if (name != null)
                            mNameEdit.setText(name);

                        String lat = result.getString("lat");
                        String lon = result.getString("lon");
                        mLatEdit.setText(lat);
                        mLonEdit.setText(lon);
                    }
                }
            }

            if (error != null)
                Toast.makeText(this, error + " from clipboard data: " + plusCode, Toast.LENGTH_LONG).show(); // TODO: LOC
        }
        catch(Exception e)
        {
            Toast.makeText(this, e.toString(), Toast.LENGTH_SHORT).show(); // TODO: LOC
        }
    }

    String mGUID;
    EditText mNameEdit, mLatEdit, mLonEdit;
}
