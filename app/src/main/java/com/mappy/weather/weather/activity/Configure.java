package com.mappy.weather.weather.activity;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.SubMenu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.IdRes;
import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.work.WorkInfo;

import com.google.android.material.navigation.NavigationView;
import com.mappy.weather.R;
import com.mappy.weather.common.Alarm;
import com.mappy.weather.common.FLogger;
import com.mappy.weather.common.LogViewActivity;
import com.mappy.weather.common.Preferences;
import com.mappy.weather.weather.forecast.Cache;
import com.mappy.weather.weather.forecast.Record;
import com.mappy.weather.weather.location.LocationData;
import com.mappy.weather.weather.widget.WeatherIcons;
import com.mappy.weather.weather.widget.WeatherWidget;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;

public class Configure
    extends AppCompatActivity
    implements Cache.Callback
{
    private static final String TAG = "Weather.Configure";
    private static final boolean CreateWorker = false; // should be true, except when debugging Worker issues

    //
    // public
    //

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);
        mWidgetId = getIntent().getIntExtra("widgetId", -1);

        setContentView(R.layout.weather_config);

        Toolbar toolbar = findViewById(R.id.weather_cfg_toolbar);
        setSupportActionBar(toolbar);

        mDrawer = findViewById(R.id.weather_cfg_drawer);

        ActionBarDrawerToggle toggle = new ActionBarDrawerToggle(this, mDrawer, toolbar, R.string.weather_cfg_appdrawer_open, R.string.weather_cfg_appdrawer_close);
        mDrawer.addDrawerListener(toggle);
        toggle.syncState();
    }

    DrawerLayout mDrawer;

    @Override
    public boolean onSupportNavigateUp()
    {
        if (mDrawer.isDrawerOpen(GravityCompat.START))
        {
            // does this happen?
            mDrawer.closeDrawer(GravityCompat.START);
        }
        else
        {
            mDrawer.openDrawer(GravityCompat.START);
        }

        return true;
    }

    void RefreshCache(boolean recreate)
    {
        if (mCache != null)
        {
            mCache.Unregister(this);
            mCache = null;
        }

        // indirectly call Cache.Invalidate() to unload our cache entry
        if (recreate)
            WeatherWidget.RecreateCacheForWidgetId(this, mWidgetId);

        mCache = Cache.Get(this, mWidgetId, CreateWorker);
        mCache.Register(this);

        WorkInfo.State state = mCache.GetWorkerState();
        FLogger.Log(TAG, "RefreshCache() state:" + ((state != null) ? state.toString() : "null"));
    }

    @Override
    protected void onResume()
    {
        super.onResume();

        FLogger.Log(TAG, "onResume");

        RefreshCache(false);
        CompletedOnMainThread();
    }

    @Override
    protected void onDestroy()
    {
        super.onDestroy();
        mCache.Unregister(this);
    }

    // overflow menu
    @Override
    public boolean onCreateOptionsMenu(Menu menu)
    {
        getMenuInflater().inflate(R.menu.weather_config, menu);
        return true;
    }

    // overflow menu
    @Override
    public boolean onOptionsItemSelected(MenuItem item)
    {
        switch(item.getItemId())
        {
        case R.id.action_settings:
            Intent intent = new Intent(this, PreferencesActivity.class);
            intent.putExtra("widgetId", mWidgetId);
            startActivity(intent);
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    private void CompletedOnMainThread()
    {
        // TODO: figure out how we can show this
        //ConfigureTextAndEnabled(WeatherWidget.AlarmConfig, R.id.widget_cfg_widget_alarm_enabled, R.id.widget_cfg_widget_alarm_time);
        //ConfigureTextAndEnabled(Cache.AlarmConfig, R.id.widget_cfg_forecast_alarm_enabled, R.id.widget_cfg_forecast_alarm_time);
        UpdateWorkManagerState();
        TextView lastFetchTectView = findViewById(R.id.weather_cfg_last_fetch_text);
        Date lastFetchTime = mCache.GetLastFetchTime();
        if (lastFetchTime != null)
        {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm");
            lastFetchTectView.setText(format.format(lastFetchTime));
        }
        else
            lastFetchTectView.setText("-");

        Button cancelButton = findViewById(R.id.weather_cfg_cancel_button);
        cancelButton.setOnClickListener(v -> { CancelWorker(); });
        Button forceButton = findViewById(R.id.weather_cfg_force_button);
        forceButton.setOnClickListener(v -> { ForceFetch(); });

        // get records
        if (mCache == null)
        {
            // widget not found in cache, so cache is bad
            // this can happen legitimately if the intent caused the load, but no widget data is currently loaded.
            // create our own local cache (see function, will work in most cases, but not all)
            LoadCacheClicked();
        }

        if (mCache != null)
        {
            Date date = GetAlignedDate();
            int row = -1;

            Record[] records = mCache.GetCachedRecords();
            mRecords = new ArrayList<>();
            if (records != null)
            {
                for (int i = 0; i < records.length; ++i)
                {
                    Record record = records[i];

                    Calendar calendar = Calendar.getInstance();
                    calendar.setTimeInMillis(record.mDate.getTime());
                    if (calendar.get(Calendar.HOUR_OF_DAY) == 0)
                        mRecords.add(null);

                    if (record.mDate.equals(date))
                        row = mRecords.size();

                    mRecords.add(record);
                }
            }

            // list
            ListView listView = findViewById(R.id.weather_cfg_list);
            mWeatherAdapter = new WeatherAdapter(this, R.layout.weather_config_row, R.id.weather_cfg_list, mRecords);
            listView.setAdapter(mWeatherAdapter);
            if (row != -1)
            {
                listView.setSelection(row);
                listView.setItemChecked(row, true);
            }
        }

        // widget id
        TextView widgetIdTextView = findViewById(R.id.weather_cfg_id);
        widgetIdTextView.setText(Integer.toString(mWidgetId));

        // location selection, via drawer
        NavigationView navigationView = findViewById(R.id.weather_cfg_navigation);
        Menu menu = navigationView.getMenu();

        menu.clear();
        SubMenu subMenu = menu.addSubMenu("Locations");
        int index = 0;
        for(LocationData location : LocationData.GetMutableLocations(this))
        {
            MenuItem item = subMenu.add(0, index++, Menu.NONE, location.mName);
            item.setIcon(android.R.drawable.ic_menu_mylocation);
        }
        {
            MenuItem item = subMenu.add(0, -1, Menu.NONE, "Manage locations"); // TODO: LOC
            item.setIcon(android.R.drawable.ic_menu_edit);
        }

        navigationView.setNavigationItemSelectedListener( menuItem ->
            {
                int pos = menuItem.getItemId();
                if (pos != -1)
                {
                    LocationData location = mLocations.get(pos);

                    FLogger.Log(TAG, "loc select: " + location.mName);
                    LocationData.Set(getApplicationContext(), mWidgetId, location);

                    // effectively call onResume(), but with 'true' to force cache update
                    RefreshCache(true);
                    CompletedOnMainThread();
                }
                else
                {
                    Intent intent = new Intent(this, LocationManage.class);
                    intent.putExtra("widgetId", mWidgetId);
                    startActivity(intent);
                }

                mDrawer.closeDrawer(GravityCompat.START);

                return true;
            });

        // set toolbar title
        if (mCache != null)
            getSupportActionBar().setTitle(mCache.GetLocationName());
        else
            getSupportActionBar().setTitle("INVALID");

        // location spinner
        mLocations = LocationData.GetMutableLocations(this);
        mLocationAdapter = new LocationAdapter(this, R.layout.weather_config_location_row, R.id.weather_cfg_location_row_text, mLocations);
        Spinner locationSpinner = findViewById(R.id.weather_cfg_loc);
        locationSpinner.setAdapter(mLocationAdapter);
        if (mCache != null)
        {
            // set selection (before we hook onItemSelected)
            locationSpinner.setOnItemSelectedListener(null);
            for(int i = 0; i < mLocations.size(); ++i)
                if (mLocations.get(i).mName == mCache.GetLocationName())
                    locationSpinner.setSelection(i, false);
        }
        locationSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener()
            {
                @Override
                public void onItemSelected(AdapterView<?> parent, View view, int pos, long id)
                {
                    LocationData location = mLocations.get(pos);

                    FLogger.Log(TAG, "loc select: " + location.mName);
                    LocationData.Set(getApplicationContext(), mWidgetId, location);

                    // effectively call onResume(), but with 'true' to force cache update
                    RefreshCache(true);
                    CompletedOnMainThread();
                }

                @Override
                public void onNothingSelected(AdapterView<?> parent)
                {
                    FLogger.Log(TAG, "loc select: none");
                }
            });

        // manage locations
        ImageButton locationButton = findViewById(R.id.weather_cfg_manage);
        if (mCache != null)
        {
            locationButton.setOnClickListener(v ->
            {
                Intent intent = new Intent(this, LocationManage.class);
                intent.putExtra("widgetId", mWidgetId);
                startActivity(intent);
            });
        }

        // header
        LinearLayout linearLayout = findViewById(R.id.weather_cfg_header);
        if (mWeatherAdapter != null)
            mWeatherAdapter.setColumnHeaders(linearLayout);

        // debug
        CheckBox debugsCheckBox = findViewById(R.id.weather_cfg_debugs);
        boolean debugs = Preferences.GetBool(this, "debug", false);
        debugsCheckBox.setChecked(debugs);
        debugsCheckBox.setOnCheckedChangeListener(
            (buttonView, isChecked) ->
            {
                ShowDebugs(isChecked);
                Preferences.SetBool(this, "debug", isChecked);
            });
        ShowDebugs(debugsCheckBox.isChecked());

        // load cache
        Button loadCacheButton = findViewById(R.id.weather_cfg_load_cache);
        //loadCacheButton.setEnabled(mCache == null);
        loadCacheButton.setOnClickListener(v -> { LoadCacheClicked(); });

        // show logs
        Button showLogsButton = findViewById(R.id.weather_cfg_logs);
        showLogsButton.setOnClickListener(v ->
        {
            Intent intent = new Intent(this, LogViewActivity.class);
            startActivity(intent);
        });
    }

    //
    // private
    //

    int mWidgetId;
    ArrayList<LocationData> mLocations;
    LocationAdapter mLocationAdapter;

    ArrayList<Record> mRecords;
    WeatherAdapter mWeatherAdapter;
    Cache mCache;

    void UpdateWorkManagerState()
    {
        // R.id.widget_cfg_forecast_alarm_enabled, R.id.widget_cfg_forecast_alarm_time
        WorkInfo.State state = mCache.GetWorkerState();

        TextView textView = findViewById(R.id.widget_cfg_widget_stauts);
        textView.setText((state != null) ? state.toString() : "null");
    }

    void ConfigureTextAndEnabled(Alarm.Config config, @IdRes int idEnabled, @IdRes int idTime)
    {
        Calendar alarmTime = Alarm.getNextTime(this, config);

        CheckBox checkBox = findViewById(idEnabled);
        checkBox.setChecked(Alarm.isSet(this, config));

        TextView textView = findViewById(idTime);
        String text = "?";
        if (alarmTime != null)
        {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm");
            Date date = new Date();
            date.setTime(alarmTime.getTimeInMillis());

            text = format.format(date) + " " + this.getString(R.string.weather_approx_suffix);
        }
        textView.setText(text);
    }

    void ShowDebugs(boolean showDebugs)
    {
        LinearLayout layout = findViewById(R.id.weather_cfg_debug_group);
        layout.setVisibility(showDebugs ? View.VISIBLE : View.GONE);
    }

    void LoadCacheClicked()
    {
        if (mWidgetId == -1)
            FLogger.Log(TAG, "mWidgetId == -1");
        else
        {
            RefreshCache(true);
        }
    }

    void ForceFetch()
    {
        if (mWidgetId != -1)
            mCache.RefreshWorker();
    }

    void CancelWorker()
    {
        if (mWidgetId != -1)
            mCache.CancelWorker();
    }

    // forecast.Cache.Callback
    @Override
    public void ForecastComplete(Context context, int handle, Record[] records)
    {
        if (handle == mWidgetId)
            CompletedOnMainThread();
    }

    // forecast.Cache.Callback
    @Override
    public void StatusChanged(Context context, int handle, WorkInfo.State newState)
    {
        if (handle == mWidgetId)
            UpdateWorkManagerState();
    }

    static Date GetAlignedDate()
    {
        Calendar now = Calendar.getInstance();
        now.set(Calendar.MINUTE, 0);
        now.set(Calendar.SECOND, 0);
        now.set(Calendar.MILLISECOND, 0);

        Date dateNow = new Date();
        dateNow.setTime(now.getTimeInMillis());
        return dateNow;
    }

    class LocationAdapter extends ArrayAdapter<LocationData>
    {
        public LocationAdapter(
                Context applicationContext,
                @LayoutRes int resource,
                @IdRes int textViewResourceId,
                ArrayList<LocationData> locations)
        {
            super(applicationContext, resource, textViewResourceId, locations);

            mResource = resource;
            mTextViewResourceId = textViewResourceId;
            mInflater = LayoutInflater.from(applicationContext);
        }

        @Override
        public View getView(int position, View view, ViewGroup parent)
        {
            view = mInflater.inflate(mResource, null);

            LocationData location = getItem(position);

            TextView titleView = view.findViewById(mTextViewResourceId);
            titleView.setText(location.mName);

            return view;
        }

        @Override
        public View getDropDownView(int position, View convertView, ViewGroup parent)
        {
            return getView(position, convertView, parent);
        }

        LayoutInflater mInflater;
        @LayoutRes int mResource;
        @IdRes int mTextViewResourceId;
    }

    class WeatherAdapter extends ArrayAdapter<Record>
    {
        public WeatherAdapter(
            Context applicationContext,
            @LayoutRes int resource,
            @IdRes int textViewResourceId,
            ArrayList<Record> records)
        {
            super(applicationContext, resource, textViewResourceId, records);

            mInflater = LayoutInflater.from(applicationContext);
        }

        @Override
        public View getView(int position, View view, ViewGroup parent)
        {
            view = mInflater.inflate(R.layout.weather_config_row, null);


            TextView headerTextView       = view.findViewById(R.id.weatherrow_col_day_heading);
            TextView timeTextView         = view.findViewById(R.id.weatherrow_col_time);
            TextView rainChanceTextView   = view.findViewById(R.id.weatherrow_col_rain_chance);
            TextView rainMMTextView       = view.findViewById(R.id.weatherrow_col_rain_mm);
            ImageView iconImageView       = view.findViewById(R.id.weatherrow_col_icon);
            TextView tempActualTextView   = view.findViewById(R.id.weatherrow_col_temp_actual);
            TextView windSpeedTextView    = view.findViewById(R.id.weatherrow_col_windspeed);

            Record record = getItem(position);
            boolean valid = (record != null);
            int visibility = (valid ? View.VISIBLE : View.GONE);
            int invVisibility = (valid ? View.GONE : View.VISIBLE);

            headerTextView.setVisibility(invVisibility);
            timeTextView.setVisibility(visibility);
            rainChanceTextView.setVisibility(visibility);
            rainMMTextView.setVisibility(visibility);
            iconImageView.setVisibility(visibility);
            tempActualTextView.setVisibility(visibility);
            windSpeedTextView.setVisibility(visibility);

            if (valid)
            {
                WeatherIcons.Key key = new WeatherIcons.Key(record.mWMOCode, !record.IsDay());
                WeatherIcons.Condition condition = WeatherIcons.Conditions.get(key);

                SimpleDateFormat shortDateFormat = new SimpleDateFormat("HH:mm");
                timeTextView.setText(shortDateFormat.format(record.mDate));

                rainChanceTextView.setText(Integer.toString(record.mRainChance) + "%");
                rainMMTextView.setText((record.mRainMM > 0) ? Double.toString(record.mRainMM) : "-");
                tempActualTextView.setText(Double.toString(record.mTempActual) + "°");
                windSpeedTextView.setText(Double.toString(record.mWindSpeed));
                if (condition == null)
                {
                    FLogger.Log(TAG, "missing WeatherCondition for WMO:" + key.mCode + " Night:" + key.mNight);
                    iconImageView.setImageResource(R.drawable.weather_appwidget_preview);
                }
                else
                    iconImageView.setImageResource(condition.mResource);
            }
            else
            {
                record = getItem(position + 1);

                SimpleDateFormat shortDateFormat = new SimpleDateFormat("EEE dd MMM");
                headerTextView.setText(shortDateFormat.format(record.mDate));
            }

            return view;
        }

        public void setColumnHeaders(LinearLayout linearLayout)
        {
            int backgroundColor = getResources().getColor(R.color.colorBorder);
            linearLayout.setBackgroundColor(backgroundColor);

            TextView headerTextView = linearLayout.findViewById(R.id.weatherrow_col_day_heading);
            headerTextView.setVisibility(View.GONE);

            TextView time = linearLayout.findViewById(R.id.weatherrow_col_time);
            time.setText("Time");

            TextView rainChance = linearLayout.findViewById(R.id.weatherrow_col_rain_chance);
            rainChance.setText("Rain\n%");

            TextView rainMM = linearLayout.findViewById(R.id.weatherrow_col_rain_mm);
            rainMM.setText("Rain\nmm");

            ImageView icon = linearLayout.findViewById(R.id.weatherrow_col_icon);
            icon.setImageResource(R.drawable.weather_d_01);
            icon.setVisibility(View.INVISIBLE); // INVISIBLE but not GONE

            TextView tempActual = linearLayout.findViewById(R.id.weatherrow_col_temp_actual);
            tempActual.setText("Temp\n°C");

            TextView windSpeed = linearLayout.findViewById(R.id.weatherrow_col_windspeed);
            windSpeed.setText("Wind\nkm/h");
        }

        LayoutInflater mInflater;
    };
}
