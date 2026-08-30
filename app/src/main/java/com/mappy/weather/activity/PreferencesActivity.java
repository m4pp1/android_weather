// adjust global preferences
package com.mappy.weather.activity;

import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.mappy.weather.R;
import com.mappy.weather.common.Preferences;
import com.mappy.weather.util.WorkHelper;
import com.mappy.weather.util.forecast.Cache;
import com.mappy.weather.util.forecast.Forecast;

import java.util.ArrayList;

public class PreferencesActivity extends AppCompatActivity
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

        // widget
        mValidElements = new ArrayList<>();
        for (Forecast.Element element : Forecast.Record.GetElements())
            if (element != Forecast.Record.ELEMENT_DATE &&
                element != Forecast.Record.ELEMENT_CODE_AND_NIGHT)
                mValidElements.add(element);

        ArrayList<String> elementNames = new ArrayList<>();
        Forecast.Element topElement = Forecast.Record.GetElementForName(this, Forecast.Record.WidgetPart.Top);
        Forecast.Element botElement = Forecast.Record.GetElementForName(this, Forecast.Record.WidgetPart.Bottom);

        int topIndex = -1;
        int botIndex = -1;
        int outIndex = 0;
        for (Forecast.Element element : mValidElements)
        {
            if (element == topElement)
                topIndex = outIndex;
            else if (element == botElement)
                botIndex = outIndex;

            elementNames.add(element.mName);
            outIndex++;
        }

        ArrayAdapter<String> spinnerAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, elementNames);
        AdapterView.OnItemSelectedListener anySpinnerListener = new AdapterView.OnItemSelectedListener()
        {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id)
            {
                UpdateWeatherSpinners();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent)
            {
            }
        };

        mTopSpinner = findViewById(R.id.widget_data_top);
        mTopSpinner.setAdapter(spinnerAdapter);
        if (topIndex != -1) mTopSpinner.setSelection(topIndex);
        mTopSpinner.setOnItemSelectedListener(anySpinnerListener);
        mTopText = findViewById(R.id.rep_rain);

        mBotSpinner = findViewById(R.id.widget_data_bot);
        mBotSpinner.setAdapter(spinnerAdapter);
        if (botIndex != -1) mBotSpinner.setSelection(botIndex);
        mBotSpinner.setOnItemSelectedListener(anySpinnerListener);
        mBotText = findViewById(R.id.rep_temp);

        UpdateWeatherSpinners();
    }

    void UpdateWeatherSpinners()
    {
        UpdateWeatherSpinner(mTopSpinner, mTopText);
        UpdateWeatherSpinner(mBotSpinner, mBotText);
    }

    void UpdateWeatherSpinner(Spinner spinner, TextView textView)
    {
        int index = spinner.getSelectedItemPosition();
        Forecast.Element element = mValidElements.get(index);

        Forecast.FormattingData formattingData = new Forecast.FormattingData(this);
        formattingData.mWidgetMode = true;
        Forecast.Record record = Forecast.GetDefault();
        String text = Forecast.FormatRecordText(this, record, element, formattingData);
        textView.setText(text);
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
        needsFetch |= WriteWidgetPartElementNameToPreferences(mTopSpinner, Forecast.Record.WidgetPart.Top);
        needsFetch |= WriteWidgetPartElementNameToPreferences(mBotSpinner, Forecast.Record.WidgetPart.Bottom);

        // now we have completed, if there were no errors...
        if (needsFetch)
            ForceFetch();

        return true;
    }

    boolean WriteWidgetPartElementNameToPreferences(Spinner spinner, Forecast.Record.WidgetPart part)
    {
        String key = Forecast.Record.GetKeyForWidgetPart(part);
        if (key != null)
        {
            Forecast.Element oldElement = Forecast.Record.GetElementForName(this, part);

            int index = spinner.getSelectedItemPosition();
            if (index >= 0 && index < mValidElements.size())
            {
                Forecast.Element newElement = mValidElements.get(index);
                Preferences.SetString(this, key, newElement.mName);
                return newElement != oldElement; // convenient way of forcing widget update
            }
        }
        return false;
    }

    void ForceFetch()
    {
        if (mWidgetId != -1)
            mCache.RefreshWorker();
    }

    private int mWidgetId;
    private Cache mCache;
    private ArrayList<Forecast.Element> mValidElements;

    private EditText mNumDaysEdit;
    private EditText mFetchFrequencyEdit;
    private EditText mNumHoursOnWidgetEdit;
    private CheckBox mShortActivityCheckBox;
    private Spinner mTemperatureUnitSpinner;

    private Spinner mTopSpinner;
    private Spinner mBotSpinner;
    private TextView mTopText;
    private TextView mBotText;
}
