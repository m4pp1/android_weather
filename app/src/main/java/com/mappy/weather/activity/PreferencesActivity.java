// adjust global preferences
package com.mappy.weather.activity;

import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.mappy.weather.R;
import com.mappy.weather.common.Preferences;
import com.mappy.weather.util.forecast.Cache;

public class PreferencesActivity extends AppCompatActivity
{
    private static final String TAG = "Weather.Preferences";

    public static final String EXTRA_WIDGET_ID = "widgetId";

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);

        mWidgetId = getIntent().getIntExtra(EXTRA_WIDGET_ID, -1);
        mCache = Cache.Get(this, mWidgetId, false);

        setContentView(R.layout.preferences);

        Toolbar toolbar = findViewById(R.id.weather_toolbar);
        toolbar.setTitle(R.string.prefs_header); // well, kinda Global - we take in mWidgetID :P
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        Button saveButton = findViewById(R.id.action_prefs_save);
        saveButton.setOnClickListener(v ->
            {
                if (TrySave())
                {
                    ForceFetch();
                    onBackPressed();
                }
            });
    }

    @Override
    protected void onResume()
    {
        super.onResume();

        mNumDaysEdit = findViewById(R.id.weather_cfg_days);
        int numDays = Preferences.GetInt(this, Preferences.KEY_NUM_DAYS, Preferences.DefaultNumDays);
        mNumDaysEdit.setText(String.valueOf(numDays));

        mFetchFrequencyEdit = findViewById(R.id.weather_cfg_frequency);
        int fetchFreqHours = Preferences.GetInt(this, Preferences.KEY_FETCH_FREQUENCY_HOURS, Preferences.DefaultFetchFrequencyHours);
        mFetchFrequencyEdit.setText(String.valueOf(fetchFreqHours));

        mNumHoursOnWidgetEdit = findViewById(R.id.edit_widget_display_hours);
        int numHoursOnWidget = Preferences.GetInt(this, Preferences.KEY_NUM_HOURS_ON_WIDGET, Preferences.DefaultNumHoursOnWidget);
        mNumHoursOnWidgetEdit.setText(String.valueOf(numHoursOnWidget));
    }

    @Override
    public boolean onSupportNavigateUp()
    {
        onBackPressed();
        return true;
    }

    boolean TrySave()
    {
        // read to locals
        int numDays;
        {
            String text = mNumDaysEdit.getText().toString();
            try
            {
                numDays = Integer.parseInt(text);
            }
            catch (NumberFormatException e)
            {
                Toast.makeText(this, "Failed parsing numDays integer \"" + text + "\"", Toast.LENGTH_SHORT).show();
                return false;
            }
        }

        //
        int fetchFrequencyHours;
        {
            String text = mFetchFrequencyEdit.getText().toString();
            try
            {
                fetchFrequencyHours = Integer.parseInt(text);
            }
            catch (NumberFormatException e)
            {
                Toast.makeText(this, "Failed parsing fetchFrequencyHours integer \"" + text + "\"", Toast.LENGTH_SHORT).show();
                return false;
            }
        }

        //
        int numHoursOnWidget;
        {
            String text = mNumHoursOnWidgetEdit.getText().toString();
            try
            {
                numHoursOnWidget = Integer.parseInt(text);
            }
            catch (NumberFormatException e)
            {
                Toast.makeText(this, "Failed parsing numHoursOnWidget integer \"" + text + "\"", Toast.LENGTH_SHORT).show();
                return false;
            }
        }

        // config write
        Preferences.SetInt(this, Preferences.KEY_NUM_DAYS, numDays);
        Preferences.SetInt(this, Preferences.KEY_FETCH_FREQUENCY_HOURS, fetchFrequencyHours);
        Preferences.SetInt(this, Preferences.KEY_NUM_HOURS_ON_WIDGET, numHoursOnWidget);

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
}
