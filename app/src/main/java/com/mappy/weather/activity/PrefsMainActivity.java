// adjust global preferences (TODO: arguably quite a lot of this should be per widget, not global)
package com.mappy.weather.activity;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.mappy.weather.R;
import com.mappy.weather.common.Preferences;
import com.mappy.weather.util.WorkHelper;
import com.mappy.weather.util.forecast.Cache;
import com.mappy.weather.widget.WeatherWidget;

public class PrefsMainActivity extends AppCompatActivity
{
    private static final String TAG = "Weather.Preferences";

    public static final String EXTRA_WIDGET_ID = "widgetId";

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);

        mWidgetId = getIntent().getIntExtra(EXTRA_WIDGET_ID, -1);
        mCache = Cache.Get(this, mWidgetId, new WorkHelper.Params()); // just get existing Cache

        setContentView(R.layout.preferences);

        Toolbar toolbar = findViewById(R.id.weather_toolbar);
        toolbar.setTitle(R.string.prefs_header); // well, kinda Global - we take in mWidgetID :P
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        Button saveButton = findViewById(R.id.action_prefs_save);
        saveButton.setOnClickListener(v ->
            {
                if (TrySave())
                    onBackPressed();
            });
    }

    @Override
    protected void onResume()
    {
        super.onResume();

        // options
        mNumDaysEdit = findViewById(R.id.weather_cfg_days);
        int numDays = Preferences.GetInt(this, Preferences.KEY_NUM_DAYS, Preferences.DefaultNumDays);
        mNumDaysEdit.setText(String.valueOf(numDays));

        mFetchFrequencyEdit = findViewById(R.id.weather_cfg_frequency);
        int fetchFreqHours = Preferences.GetInt(this, Preferences.KEY_FETCH_FREQUENCY_HOURS, Preferences.DefaultFetchFrequencyHours);
        mFetchFrequencyEdit.setText(String.valueOf(fetchFreqHours));

        mNumHoursOnWidgetEdit = findViewById(R.id.edit_widget_display_hours);
        int numHoursOnWidget = Preferences.GetInt(this, Preferences.KEY_NUM_HOURS_ON_WIDGET, Preferences.DefaultNumHoursOnWidget);
        mNumHoursOnWidgetEdit.setText(String.valueOf(numHoursOnWidget));

        boolean shortActivityData = Preferences.GetBool(this, Preferences.KEY_SHORT_ACTIVITY_DATA, Preferences.DefaultShortActivityData);
        mShortActivityCheckBox = findViewById(R.id.checkbox_short_activity_data);
        mShortActivityCheckBox.setChecked(shortActivityData);

        int temperatureUnit = Preferences.GetInt(this, Preferences.KEY_TEMPERATURE_UNIT, Preferences.DefaultTemperatureUnit);
        mTemperatureUnitSpinner = findViewById(R.id.spinner_temperature_unit);
        mTemperatureUnitSpinner.setSelection(temperatureUnit);

        boolean enableRanges = WeatherRecordAdapter.RangesEnabled(this);
        mEnableRangesCheckBox = findViewById(R.id.checkbox_enable_ranges);
        mEnableRangesCheckBox.setChecked(enableRanges);

        // widget appearance
        Button button = findViewById(R.id.widget_appearance);
        button.setOnClickListener(v ->
            {
                Intent intent = new Intent(this, PrefsWidgetActivity.class);
                intent.putExtra(PrefsWidgetActivity.EXTRA_WIDGET_ID, mWidgetId);
                startActivity(intent);
            });
    }

    @Override
    public boolean onSupportNavigateUp()
    {
        onBackPressed();
        return true;
    }

    int GetEditValue(EditText edit, String name)
    {
        String text = edit.getText().toString();
        try
        {
            return Integer.parseInt(text);
        }
        catch (NumberFormatException e)
        {
            Toast.makeText(this, "Failed parsing " + name + " integer \"" + text + "\"", Toast.LENGTH_SHORT).show();
            return -1;
        }
    }

    boolean TrySave()
    {
        // read to locals
        int numDays = GetEditValue(mNumDaysEdit, "numDays");
        if (numDays < 0)
            return false;

        int fetchFrequencyHours = GetEditValue(mFetchFrequencyEdit, "fetchFrequencyHours");
        if (fetchFrequencyHours < 0)
            return false;

        int oldNumHoursOnWidget = Preferences.GetInt(this, Preferences.KEY_NUM_HOURS_ON_WIDGET, Preferences.DefaultNumHoursOnWidget);
        int numHoursOnWidget = GetEditValue(mNumHoursOnWidgetEdit, "numHoursOnWidget");
        if (numHoursOnWidget < 0)
            return false;

        // imo only a subset of changes require us to explicitly fetch the forecast again.
        // we do have a refresh button, so the user is completely capable of manually refreshing
        boolean needsFetch = false;
        int oldNumDays = Preferences.GetInt(this, Preferences.KEY_NUM_DAYS, Preferences.DefaultNumDays);
        if (numDays != oldNumDays)
            needsFetch = true;

        // config write
        Preferences.SetInt(this, Preferences.KEY_NUM_DAYS, numDays);
        Preferences.SetInt(this, Preferences.KEY_FETCH_FREQUENCY_HOURS, fetchFrequencyHours);
        Preferences.SetInt(this, Preferences.KEY_NUM_HOURS_ON_WIDGET, numHoursOnWidget);
        Preferences.SetBool(this, Preferences.KEY_SHORT_ACTIVITY_DATA, mShortActivityCheckBox.isChecked());
        Preferences.SetInt(this, Preferences.KEY_TEMPERATURE_UNIT, mTemperatureUnitSpinner.getSelectedItemPosition());
        Preferences.SetBool(this, Preferences.KEY_ENABLE_RANGES, mEnableRangesCheckBox.isChecked());

        // now we have completed, if there were no errors...
        if (needsFetch)
            ForceFetch();
        else if (numHoursOnWidget != oldNumHoursOnWidget)
            WeatherWidget.HourlyWorker_Now(this); // just repaint

        return true;
    }

    void ForceFetch()
    {
        if (mWidgetId != -1)
            mCache.RefreshWorker();
    }

    private int mWidgetId;
    private Cache mCache;

    private EditText mNumDaysEdit;
    private EditText mFetchFrequencyEdit;
    private EditText mNumHoursOnWidgetEdit;
    private CheckBox mShortActivityCheckBox;
    private Spinner mTemperatureUnitSpinner;
    private CheckBox mEnableRangesCheckBox;
}
