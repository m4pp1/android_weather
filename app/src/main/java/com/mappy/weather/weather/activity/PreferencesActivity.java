package com.mappy.weather.weather.activity;

import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.mappy.weather.R;
import com.mappy.weather.weather.forecast.Cache;

public class PreferencesActivity extends AppCompatActivity
{
    private static final String TAG = "Weather.Preferences";

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);

        mWidgetId = getIntent().getIntExtra("widgetId", -1);
        mCache = Cache.Get(this, mWidgetId, false);

        setContentView(R.layout.preferences);

        Toolbar toolbar = findViewById(R.id.weather_toolbar);
        toolbar.setTitle(R.string.prefs_header);
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
    }

    @Override
    protected void onResume()
    {
        super.onResume();

        mNumDaysEdit = findViewById(R.id.weather_cfg_days);
        int numDays = com.mappy.weather.common.Preferences.GetInt(this, "numDays", com.mappy.weather.common.Preferences.DefaultNumDays);
        mNumDaysEdit.setText(String.valueOf(numDays));
    }

    @Override
    public boolean onSupportNavigateUp()
    {
        onBackPressed();
        return true;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu)
    {
        getMenuInflater().inflate(R.menu.preferences_overflow, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item)
    {
        switch(item.getItemId())
        {
            case R.id.action_prefs_save:
                if (TrySave())
                {
                    ForceFetch();
                    onBackPressed();
                }
                return true;
        }

        return super.onOptionsItemSelected(item);
    }

    boolean TrySave()
    {
        // read to locals
        int numDays;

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

        // config write
        com.mappy.weather.common.Preferences.SetInt(this, "numDays", numDays);

        return true;
    }

    void ForceFetch()
    {
        if (mWidgetId != -1)
            mCache.RefreshWorker();
    }

    int mWidgetId;
    Cache mCache;
    EditText mNumDaysEdit;
}
