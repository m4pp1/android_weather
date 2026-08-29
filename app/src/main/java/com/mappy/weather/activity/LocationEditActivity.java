// edit a location
package com.mappy.weather.activity;

import android.Manifest;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.inputmethod.InputMethodManager;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.widget.Toolbar;

import androidx.annotation.IdRes;
import androidx.annotation.LayoutRes;

import com.mappy.weather.R;
import com.mappy.weather.common.Crypt;
import com.mappy.weather.common.Download;
import com.mappy.loglib.FLogger;
import com.mappy.weather.common.PermissionsRequiringActivity;
import com.mappy.weather.util.forecast.Cache;
import com.mappy.weather.util.location.LocationData;
import com.mappy.weather.util.location.LocationRequest;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;

public class LocationEditActivity
    extends PermissionsRequiringActivity
    implements LocationRequest.Callback, PermissionsRequiringActivity.Callback, DialogInterface.OnDismissListener
{
    private static final String TAG = "Weather.LocationEdit";

    public static final String EXTRA_GUID = "guid";
    public static final String EXTRA_NAME = "name";
    public static final String EXTRA_LAT = "lat";
    public static final String EXTRA_LON = "lon";

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.weather_location_edit);

        mNameEdit = findViewById(R.id.loc_name_edit);
        mLatEdit = findViewById(R.id.loc_lat_edit);
        mLonEdit = findViewById(R.id.loc_lon_edit);

        Toolbar toolbar = findViewById(R.id.weather_toolbar);
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        mGUID = getIntent().getStringExtra(EXTRA_GUID);
        boolean addLocation = (mGUID == null);
        if (addLocation)
        {
            toolbar.setTitle(R.string.loc_heading_add);
            mLatEdit.setText("0");
            mLonEdit.setText("0");
        }
        else
        {
            toolbar.setTitle(R.string.loc_heading_edit);

            String name = getIntent().getStringExtra(EXTRA_NAME);
            float lat = getIntent().getFloatExtra(EXTRA_LAT, 0);
            float lon = getIntent().getFloatExtra(EXTRA_LON, 0);

            mNameEdit.setText(name);
            mLatEdit.setText(Float.toString(lat));
            mLonEdit.setText(Float.toString(lon));
        }

        Button findButton = findViewById(R.id.loc_find_button);
        findButton.setOnClickListener(v -> { OnFindClicked(); });

        Button pasteButton = findViewById(R.id.loc_search_button);
        pasteButton.setOnClickListener(v-> { OnSearchClicked(); });

        Button showButton = findViewById(R.id.loc_show_button);
        showButton.setOnClickListener(v-> { OnShowClicked(); });

        Button deleteButton = findViewById(R.id.loc_edit_delete_button);
        if (addLocation)
            deleteButton.setVisibility(View.GONE);
        else
            deleteButton.setOnClickListener(v-> { OnDeleteClicked(); });

        Button saveButton = findViewById(R.id.loc_edit_save_button);
        saveButton.setOnClickListener(v->
            {
                if (OnSaveClicked())
                    onBackPressed();
            });
    }

    @Override
    public boolean onSupportNavigateUp()
    {
        onBackPressed();
        return true;
    }

    /* replace menu with save button
    @Override
    public boolean onCreateOptionsMenu(Menu menu)
    {
        getMenuInflater().inflate(R.menu.weather_location_edit, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item)
    {
        switch(item.getItemId())
        {
            case R.id.action_prefs_save:
                if (OnSaveClicked())
                    onBackPressed();
                return true;
        }

        return super.onOptionsItemSelected(item);
    }
     */

    //
    // save
    //

    boolean OnSaveClicked()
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

                return true;
            }
            catch(NumberFormatException e)
            {
                Toast.makeText(this, e.toString(), Toast.LENGTH_SHORT).show(); // TODO: LOC
            }
        }
        else
            Toast.makeText(this, R.string.loc_error_save_with_no_name, Toast.LENGTH_SHORT).show();

        return false;
    }

    //
    // find (current location, using LocationRequest helper)
    //

    void OnFindClicked()
    {
        String[] permissions =
        {
            Manifest.permission.ACCESS_FINE_LOCATION,
        };
        StartRequestingPermissions(permissions, this);
    }

    AlertDialog mFindAlert;
    LocationRequest mLocationRequest;

    // PermissionsRequiringActivity.Callback
    public void OnResult(String[] permissions, boolean success)
    {
        if (success)
        {
            mLocationRequest = new LocationRequest(this, this, this);

            // Force a style or we get white text on a white background (likely as my default style is awful)
            AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.AlertStyle);
            builder.setMessage(R.string.loc_find_finding_label);
            builder.setNegativeButton(R.string.loc_find_cancel_button, (dialog, which) -> CancelFind());
            builder.setOnCancelListener(dialog -> CancelFind());
            mFindAlert = builder.create();
            mFindAlert.show();
        }
        // note: PermissionsRequiringActivity has already Toast()ed the failure
    }

    public void CancelFind()
    {
        if (mLocationRequest != null) // guard as both NegativeButton and OnCancelListener call this
        {
            mLocationRequest.Cancel();
            mLocationRequest = null;
        }
        CloseAlert();
    }

    void CloseAlert()
    {
        if (mFindAlert != null)
            mFindAlert.cancel();
        mFindAlert = null;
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
            Toast.makeText(this, getString(R.string.loc_error_acquiring_location) + errorOrNull, Toast.LENGTH_SHORT).show();
        }
    }

    //
    // show (on google maps)
    //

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

    //
    // search
    //

    private void OnSearchClicked()
    {
        try
        {
            mDialog = new SearchDialogClass(this);
            mDialog.setOnDismissListener(this);
            mDialog.show();
        }
        catch(Exception e)
        {
            Toast.makeText(this, e.toString(), Toast.LENGTH_SHORT).show(); // TODO: LOC
        }
    }

    // unless we keep a pointer to the dialog,
    // changing theme with the dialog open reports it as leaked
    SearchDialogClass mDialog;

    @Override
    protected void onDestroy()
    {
        super.onDestroy();

        if (mDialog != null)
        {
            mDialog.dismiss();
            mDialog = null;
        }

        CloseAlert();
    }

    // DialogInterface.OnDismissListener
    @Override
    public void onDismiss(DialogInterface dialogInterface)
    {
        mDialog = null;
    }

    // ultimately it maybe be clearer to the user
    // if split the results out onto a separate popup
    // and they can 'back' to search if necessary
    static class SearchDialogClass extends Dialog implements View.OnClickListener
    {
        public SearchDialogClass(LocationEditActivity activity)
        {
            super(activity);
            mActivity = activity;
        }

        @Override
        protected void onCreate(Bundle savedInstancedState)
        {
            super.onCreate(savedInstancedState);
            requestWindowFeature(Window.FEATURE_NO_TITLE);
            setContentView(R.layout.weather_location_search_popup);

            Toolbar toolbar = findViewById(R.id.weather_toolbar);
            toolbar.setTitle(R.string.search_lookup_heading);

            // google maps plus codes don't include a country in certain circumstances i can't determine
            // - doesn't seem to relate to where emulator device thinks you are (eg. adb emu geo fix X Y)
            // - doesn't seem to relate to your locale settings
            // - can't guarantee to be be acquired from telephony, as entry is blank on (simless) tablets
            //     TelephonyManager tm = (TelephonyManager)getSystemService(TELEPHONY_SERVICE);
            //     mCountryCode = tm.getNetworkCountryIso();
            // locale data seems better than nothing though
            // - https://stackoverflow.com/a/75015695/7273610
            // - both getCountry() and getDisplayCode() are human-readable
            // - but the latter is shorter for me, so going with that
            // future: also interesting is
            // - https://plus.codes/map
            // - this can get your current location
            // - it can search for locations
            // - it has a button a the bottom which will copy a full code, including region
            // - you can feed it some kinds of plus codes (can't see lat/lon).
            //   since enabling 'grid' on plus.codes site shows code length varies as you zoom
            //   this implies codes can be created programtically from lat/lon
            //   see: https://github.com/google/open-location-code/blob/main/java/src/main/java/com/google/openlocationcode/OpenLocationCode.java
            //   which is apache license
            Locale currentLocale = Locale.getDefault();
            mCountryCode = currentLocale.getCountry();

            mNameEdit = findViewById(R.id.search_edit);

            mPasteButton = findViewById(R.id.search_paste);
            mPasteButton.setOnClickListener(this);
            mAddCountryButton = findViewById(R.id.search_add_country);
            mAddCountryButton.setText(mAddCountryButton.getText() + mCountryCode);
            mAddCountryButton.setOnClickListener(this);
            mResolveButton = findViewById(R.id.search_resolve);
            mResolveButton.setOnClickListener(this);

            mResultsListView = findViewById(R.id.search_results);
            mListViewAdapter = new Adapter(
                    mActivity,
                    R.layout.weather_location_manage_row,
                    R.id.loc_row_text,
                    mResults);
            // as found elsewhere, .getSelectedItemPosition() doesn't work
            // even if you call .setSelection() from the callback below
            // so hook OnItemClick and set a member var
            mResultsListView.setOnItemClickListener(
                    new AdapterView.OnItemClickListener()
                    {
                        @Override
                        public void onItemClick(AdapterView<?> parent, View view, int position, long id)
                        {
                            mResultSelection = position;
                            HideVirtualKeyboard();
                            updateOkEnabled();
                        }
                    });
            mResultsListView.setAdapter(mListViewAdapter);

            mOkButton = findViewById(R.id.search_ok);
            mOkButton.setOnClickListener(this);
            mCancelButton = findViewById(R.id.search_cancel);
            mCancelButton.setOnClickListener(this);

            updateOkEnabled();
        }

        @Override
        public void onClick(View v)
        {
            if (v == mPasteButton)
            {
                ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(CLIPBOARD_SERVICE);
                ClipData clipData = clipboard.getPrimaryClip();

                // if clipboard data available, paste
                // if not, we'd like to open the ui regardless
                if (clipData != null)
                {
                    ClipData.Item item = clipData.getItemAt(0);
                    String text = item.getText().toString();
                    text = text.replaceAll("\n", ""); // remove trailing \n

                    mNameEdit.setText(text);
                }
            }
            else if (v == mAddCountryButton)
            {
                mNameEdit.setText(mNameEdit.getText() + ", " + mCountryCode);
            }
            else if (v == mResolveButton)
            {
                String text = mNameEdit.getText().toString();

                new Thread(new Runnable() {
                    @Override
                    public void run()
                    {
                        // on a child thread...
                        createResults(text);

                        mActivity.runOnUiThread(new Runnable()
                            {
                                @Override
                                public void run()
                                {
                                    // on the main thread...
                                    showResults();
                                }
                            });

                        HideVirtualKeyboard();
                    }
                }).start();
            }
            else if (v == mOkButton)
            {
                int index = mResultSelection;
                assert(isValidSelection());

                Result result = mResults.get(index);
                mActivity.SearchResolved(result.mName, result.mLat, result.mLon);
                dismiss();
            }
            else if (v == mCancelButton)
            {
                dismiss();
            }
        }

        void HideVirtualKeyboard()
        {
            View view = getCurrentFocus();
            if (view != null)
            {
                InputMethodManager imm = (InputMethodManager)mActivity.getSystemService(Context.INPUT_METHOD_SERVICE);
                imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
            }
        }

        boolean isValidSelection()
        {
            int index = mResultSelection;
            return (mResultsListView.getCount() != 0 && index >= 0 && index < mResults.size());
        }

        void updateOkEnabled()
        {
            mOkButton.setEnabled(isValidSelection());
        }

        String getAPIKey()
        {
            try
            {
                // string was generated by calling Crypt.Test(<my_api_key>)
                return Crypt.Decrypt("nV4qk8TMCX3vTbLAR36Fe+Pjd/VMLwPfHxJcXHHtKfjUXR3rV1eX93wi4Gwa2GRO");
            }
            catch(Exception e)
            {
                FLogger.Log(TAG, "decrypt failed: " + e);
                return null;
            }
        }

        void createResults(String searchText)
        {
            mResults.clear();

            try
            {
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
                // - addendum: this is actually pretty good at searching for things which aren't plus codes
                String apiKey = getAPIKey();
                String urlEncodedSearchText = URLEncoder.encode(searchText, StandardCharsets.UTF_8.toString());
                String url = "https://api.geoapify.com/v1/geocode/search?text=" + urlEncodedSearchText + "&format=json&apiKey=" + apiKey;
                String jsonString = Download.Download(url, null); // note: we don't get a failure reason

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
                            JSONObject object = results.getJSONObject(i);
                            Result result = createResultFromJSON(object);
                            if (result != null)
                                mResults.add(result);
                        }
                    }
                }

                if (error != null)
                    FLogger.Log(TAG, error + " createResults(" + searchText + ") failed");
            }
            catch(UnsupportedEncodingException | JSONException error)
            {
                FLogger.Log(TAG, error + " createResults(" + searchText + ") failed");
            }
        }

        static class Result
        {
            String mLat, mLon;
            String mName;
        };

        Result createResultFromJSON(JSONObject object)
        {
            try
            {
                String name = null;
                if (object.has("name"))
                    name = object.getString("name");
                else if (object.has("formatted"))
                    name = object.getString("formatted");

                if (name != null && object.has("lat") && object.has("lon"))
                {
                    Result result = new Result();

                    result.mName = name;
                    result.mLat = object.getString("lat");
                    result.mLon = object.getString("lon");

                    return result;
                }
            }
            catch(Exception e)
            {
                Toast.makeText(mActivity, "createResultFromJSON() failed: " + e, Toast.LENGTH_LONG).show(); // TODO: LOC
            }

            return null;
        }

        private void showResults()
        {
            if (mResults.size() == 0)
                Toast.makeText(mActivity, R.string.loc_error_search_returned_no_results, Toast.LENGTH_LONG).show();

            mResultsListView.setAdapter(mListViewAdapter);
            mListViewAdapter.notifyDataSetChanged();
        }

        static class Adapter extends ArrayAdapter<Result>
        {
            public Adapter(
                    Context applicationContext,
                    @LayoutRes int resource,
                    @IdRes int textViewResourceId,
                    ArrayList<Result> results)
            {
                super(applicationContext, resource, textViewResourceId, results);

                mInflater = LayoutInflater.from(applicationContext);
            }

            @Override
            public View getView(int position, View view, ViewGroup parent)
            {
                view = mInflater.inflate(R.layout.weather_location_manage_row, null);

                Result result = getItem(position);

                TextView nameTextView = view.findViewById(R.id.loc_row_text);
                nameTextView.setText(result.mName);

                TextView subtitleTextView = view.findViewById(R.id.loc_row_subtitle);
                float lat = Float.parseFloat(result.mLat);
                float lon = Float.parseFloat(result.mLon);

                subtitleTextView.setText(LocationData.FormatLatLon(lat, lon));

                return view;
            }

            final LayoutInflater mInflater;
        }

        final LocationEditActivity mActivity;
        final ArrayList<Result> mResults = new ArrayList<>();//ArrayList<String> mResults = new ArrayList<>();

        Adapter mListViewAdapter;
        TextView mNameEdit;
        Button mPasteButton, mAddCountryButton, mResolveButton;
        ListView mResultsListView;
        Button mOkButton, mCancelButton;

        String mCountryCode;
        int mResultSelection = -1;
    }

    private void SearchResolved(String name, String lat, String lon)
    {
        mNameEdit.setText(name);
        mLatEdit.setText(lat);
        mLonEdit.setText(lon);
    }

    //
    // delete (this location)
    //

    private void OnDeleteClicked()
    {
        AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.AlertStyle);
        builder.setMessage(R.string.loc_select_confirm_delete_prompt);
        builder.setPositiveButton(android.R.string.ok, (dialog, which) ->
        {
            ArrayList<LocationData> locations = LocationData.GetMutableLocations(this);
            for(LocationData location : locations)
            {
                if (location.mGUID.equals(mGUID))
                {
                    // remove from LocationData's map
                    locations.remove(location);
                    LocationData.SaveLocations(this);

                    // remove cache entry (which widget/ui will use via Cache.Get())
                    Cache.InvalidateCacheGUID(this, location.mGUID);

                    onBackPressed();
                    return;
                }
            }

            Toast.makeText(this, R.string.loc_error_delete_failed, Toast.LENGTH_SHORT).show();
        });
        builder.setNegativeButton(android.R.string.cancel, (dialog, which) -> { });
        builder.create().show();
    }

    //
    //
    //

    String mGUID;
    EditText mNameEdit, mLatEdit, mLonEdit;
}
