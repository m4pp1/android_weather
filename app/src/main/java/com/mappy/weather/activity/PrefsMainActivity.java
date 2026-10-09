// adjust global preferences (TODO: arguably quite a lot of this should be per widget, not global)
package com.mappy.weather.activity;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.Toast;
import android.widget.ToggleButton;

import androidx.annotation.IdRes;
import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.mappy.weather.R;
import com.mappy.weather.common.Preferences;
import com.mappy.weather.util.WorkHelper;
import com.mappy.weather.util.forecast.Cache;
import com.mappy.weather.util.forecast.Forecast;

import java.util.ArrayList;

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
        mEnableRangesCheckBox.setOnCheckedChangeListener(
            (buttonView, isChecked) -> SetRangesVisible()
        );
        SetRangesVisible();

        mValidElements = Forecast.GetConfigElements();

        // widget appearance
        Button button = findViewById(R.id.widget_appearance);
        button.setOnClickListener(v ->
            {
                Intent intent = new Intent(this, PrefsWidgetActivity.class);
                intent.putExtra(PrefsWidgetActivity.EXTRA_WIDGET_ID, mWidgetId);
                startActivity(intent);
            });

        // ranges
        ListView rangesListView = findViewById(R.id.listview_element_ranges);
        ElementRangeAdapter adapter = new ElementRangeAdapter(this, rangesListView, R.layout.preferences_element_range_row, mValidElements);
        rangesListView.setAdapter(adapter);
        mElementRangeAdapter = adapter;

        // resize listview so all items are visible
        View listItem = adapter.getView(0, null, rangesListView);
        listItem.measure(0,0);
        ViewGroup.LayoutParams layoutParams = rangesListView.getLayoutParams();
        layoutParams.height = listItem.getMeasuredHeight() * mValidElements.size();
        rangesListView.setLayoutParams(layoutParams);

        Button resetButton = findViewById(R.id.button_reset_element_ranges);
        resetButton.setOnClickListener(v ->
            {
                for(Forecast.Element element : mValidElements)
                    element.mRange.ResetToDefaults();
                adapter.notifyDataSetChanged();
            });
    }

    void SetRangesVisible()
    {
        boolean rangesEnabled = mEnableRangesCheckBox.isChecked();
        View section = findViewById(R.id.section_ranges);
        section.setVisibility(rangesEnabled ? View.VISIBLE : View.GONE);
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

        if (mEnableRangesCheckBox.isChecked())
            mElementRangeAdapter.WriteToElements();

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

        Forecast.Record.SaveElementRangesToPreferences(this);

        // now we have completed, if there were no errors...
        if (needsFetch)
            ForceFetch();

        return true;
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
    private CheckBox mEnableRangesCheckBox;
    private ElementRangeAdapter mElementRangeAdapter;

    static class ElementRangeAdapter extends ArrayAdapter<Forecast.Element>
    {
        ElementRangeAdapter(Context applicationContext, ListView listView, @LayoutRes int resource, ArrayList<Forecast.Element> elements)
        {
            super(applicationContext, resource, elements);
            mListView = listView;
            mResource = resource;
            mElements = elements;
        }

        @NonNull
        @Override
        public View getView(int position, View view, ViewGroup parent)
        {
            LayoutInflater layoutInflater = LayoutInflater.from(parent.getContext());
            Forecast.Element element = mElements.get(position);

            if (view == null)
                view = layoutInflater.inflate(mResource, null);

            CheckBox elementVisibleCheck = view.findViewById(R.id.element_visible);
            elementVisibleCheck.setText(element.mName);
            elementVisibleCheck.setChecked(true); // TODO: use WeatherActivity.IsColumnEnabled()

            LinearLayout expandedArea = view.findViewById(R.id.element_expanded_area);
            expandedArea.setVisibility(View.GONE);

            ToggleButton expandCollapseCheck = view.findViewById(R.id.expand_collapse_button);
            expandCollapseCheck.setChecked(false);
            expandCollapseCheck.setOnCheckedChangeListener(
                (buttonView, isChecked) -> {
                    expandedArea.setVisibility(isChecked ? View.VISIBLE : View.GONE);
                }
            );

            boolean isDecimal =
                element.mType == Forecast.Element.Type.IntPercent ||
                element.mType == Forecast.Element.Type.IntUVIndex;

            // we also somehow have to deal with range conversion for fahrenheit values,
            // probably we display in local units, but always store in celsius
            SetEditValue(view.findViewById(R.id.range_min), element.mRange.mMin, isDecimal);
            SetEditValue(view.findViewById(R.id.range_max), element.mRange.mMax, isDecimal);
            CheckBox rangeVisibleCheck = view.findViewById(R.id.range_visible);
            rangeVisibleCheck.setChecked(element.mRange.mVisible);

            return view;
        }

        public void WriteToElements()
        {
            for(int i = 0; i < mElements.size(); ++i)
            {
                Forecast.Element element = mElements.get(i);
                View childView = mListView.getChildAt(i);

                element.mRange.mMin = GetEditValue(childView, R.id.range_min);
                element.mRange.mMax = GetEditValue(childView, R.id.range_max);
                CheckBox visibleCheck = childView.findViewById(R.id.range_visible);
                element.mRange.mVisible = visibleCheck.isChecked();
            }
        }

        void SetEditValue(EditText editText, float value, boolean isDecimal)
        {
            editText.setText(isDecimal ? Integer.toString((int)value) : Float.toString(value));

            int inputType = InputType.TYPE_CLASS_NUMBER | (isDecimal ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0);
            editText.setInputType(inputType);
        }

        float GetEditValue(View childView, @IdRes int editIdRes)
        {
            EditText editText = childView.findViewById(editIdRes);
            String text = String.valueOf(editText.getText());
            return Float.parseFloat(text);
        }

        final ListView mListView;
        final @LayoutRes int mResource;
        final ArrayList<Forecast.Element> mElements;
    }
}
