package com.mappy.weather.weather.activity;

import android.content.Context;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.mappy.weather.R;
import com.mappy.weather.common.FLogger;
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

        Toolbar toolbar = findViewById(R.id.prefs_toolbar);
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
    }

    @Override
    protected void onResume()
    {
        super.onResume();

        EditText numDaysEdit = findViewById(R.id.weather_cfg_days);
        int numDays = com.mappy.weather.common.Preferences.GetInt(this, "numDays", com.mappy.weather.common.Preferences.DefaultNumDays);
        numDaysEdit.setText(String.valueOf(numDays));
        numDaysEdit.setOnEditorActionListener(new MyOnEditorActionListener(this, TAG));
    }

    @Override
    public boolean onSupportNavigateUp()
    {
        onBackPressed();
        return true;
    }

    void ForceFetch()
    {
        if (mWidgetId != -1)
            mCache.RefreshWorker();
    }

    class MyOnEditorActionListener implements TextView.OnEditorActionListener
    {
        public MyOnEditorActionListener(Context context, String tag)
        {
            mContext = context;
            mTag = tag;
        }

        @Override
        public boolean onEditorAction(TextView v, int actionId, KeyEvent event)
        {
            if (actionId == EditorInfo.IME_ACTION_DONE)
            {
                // only do anything when they click Done
                String text = v.getText().toString();
                try
                {
                    int numDays = Integer.parseInt(text);
                    FLogger.Log(mTag, "numDays = " + numDays);
                    // config write
                    com.mappy.weather.common.Preferences.SetInt(mContext, "numDays", numDays);
                    // manual re-fetch
                    ForceFetch();
                }
                catch (NumberFormatException e)
                {
                    FLogger.Log(mTag, "Failed parsing numDays integer [" + text + "]");
                }
            }
            return false;
        }

        Context mContext;
        String mTag;
    }

    int mWidgetId;
    Cache mCache;
}
