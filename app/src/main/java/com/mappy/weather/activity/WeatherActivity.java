// main (widget) configure activity
// - view more weather data than the widget can fit
// - manage/select locations
// - change global preferences
package com.mappy.weather.activity;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.SubMenu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.work.WorkInfo;

import com.google.android.material.navigation.NavigationView;
import com.mappy.weather.R;
import com.mappy.weather.common.Alarm;
import com.mappy.weather.common.CheckableLinearLayout;
import com.mappy.loglib.FLogger;
import com.mappy.loglib.LogViewActivity;
import com.mappy.weather.common.Preferences;
import com.mappy.weather.util.MyLinearLayoutManager;
import com.mappy.weather.util.WorkHelper;
import com.mappy.weather.util.forecast.Cache;
import com.mappy.weather.util.forecast.Forecast;
import com.mappy.weather.util.location.LocationData;
import com.mappy.weather.util.icons.WeatherIcons;
import com.mappy.weather.widget.WeatherWidget;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;

public class WeatherActivity
    extends AppCompatActivity
{
    private static final String TAG = "Weather.Activity";

    static final int MENU_ID_MANAGE_LOCATIONS = -1;
    static final int MENU_ID_LOCATIONS_BASE = 0;
    static final int MENU_ID_ELEMENTS_BASE = 100;

    //
    // public
    //

    public static final String EXTRA_WIDGET_ID = "widgetId";

    WorkHelper.Completed<Cache.OwnerData> mCacheCompleted = new WorkHelper.Completed<Cache.OwnerData>() {
        @Override public void Main_Completed(WorkInfo.State state, Cache.OwnerData o)
        {
            Main_CacheCompleted(state, o);
        }
    };
    WorkHelper.StatusChanged mCacheStatusChanged = new WorkHelper.StatusChanged()
    {
        @Override public void Main_StatusChanged(WorkInfo.State state)
        {
            Main_CacheStatusChanged(state);
        }
    };
    WorkHelper.StatusChanged mWidgetStatusChanged = new WorkHelper.StatusChanged()
    {
        @Override public void Main_StatusChanged(WorkInfo.State state)
        {
            Main_WidgetStatusChanged(state);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);
        mWidgetId = getIntent().getIntExtra(EXTRA_WIDGET_ID, -1);

        setContentView(R.layout.weather_activity);

        Toolbar toolbar = findViewById(R.id.weather_toolbar);
        setSupportActionBar(toolbar);

        mDrawer = findViewById(R.id.weather_cfg_drawer);

        ActionBarDrawerToggle toggle = new ActionBarDrawerToggle(this, mDrawer, toolbar, R.string.weather_act_appdrawer_open, R.string.weather_act_appdrawer_close);
        mDrawer.addDrawerListener(toggle);
        toggle.syncState();

        mInvalidStatusString = getString(R.string.weather_act_debug_status_label);;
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

    enum RefreshCacheAction
    {
        None,
        JustInvalidateHashMap,
        Full,
    };

    void UnregisterCache()
    {
        mCache.RemoveCompletedCallback(mCacheCompleted);
        mCache.RemoveStatusChangedCallback(mCacheStatusChanged);
        mCache = null;
    }

    void RefreshCache(RefreshCacheAction refreshCacheAction)
    {
        if (mCache != null)
            UnregisterCache();

        // indirectly call Cache.Invalidate() to unload our cache entry
        boolean forceRefresh = false;
        if (refreshCacheAction != RefreshCacheAction.None)
        {
            WeatherWidget.RecreateCacheForWidgetId(this, mWidgetId, refreshCacheAction == RefreshCacheAction.Full);
            forceRefresh = true;
        }

        // fetch Cache from hashmap for our widget id
        // - when refreshCacheAction != None, we will have just invalidated and recreated the cache
        //   and optionally triggered a refresh
        // - for None, in most cases the hashmap will hit, so we would never attempt to create (or refresh).
        //   the only exceptional case is when the user deletes the location the current widget is using,
        //   invalidating it in the hash map, and in this case we will actually new a Cache,
        //   but we won't (and previously didn't) create a worker or trigger a refresh
        mCache = Cache.Get(this, mWidgetId, new WorkHelper.Params());
        mCache.AddCompletedCallback(mCacheCompleted);
        mCache.AddStatusChangedCallback(mCacheStatusChanged);
    }

    @Override
    protected void onResume()
    {
        super.onResume();

        FLogger.Init(this); // i have managed to get here with no logger
        FLogger.Log(TAG, "onResume");

        RefreshCache(RefreshCacheAction.None);
        CompletedOnMainThread();

        // runs multiply compared to onDestroy, but WorkHelper strips duplicate adds
        WeatherWidget.HourlyWorker_AddStatusChangedCallback(this, mWidgetStatusChanged);
    }

    @Override
    protected void onDestroy()
    {
        super.onDestroy();

        UnregisterCache();
        WeatherWidget.HourlyWorker_RemoveStatusChangedCallback(this, mWidgetStatusChanged);
    }

    // overflow menu
    @Override
    public boolean onCreateOptionsMenu(Menu menu)
    {
        getMenuInflater().inflate(R.menu.weather_config_overflow, menu);
        return true;
    }

    // overflow menu
    @Override
    public boolean onOptionsItemSelected(MenuItem item)
    {
        int menuId = item.getItemId();
        if (menuId == R.id.action_now)
        {
            ScrollToNow();
            return true;
        }
        else if (menuId == R.id.action_refresh)
        {
            LoadCacheClicked();
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    private void StartPreferencesActivity()
    {
        Intent intent = new Intent(this, PreferencesActivity.class);
        intent.putExtra(PreferencesActivity.EXTRA_WIDGET_ID, mWidgetId);
        startActivity(intent);
    }

    private void CompletedOnMainThread()
    {
        // TODO: figure out how we can show this
        //ConfigureTextAndEnabled(WeatherWidget.AlarmConfig, R.id.widget_cfg_widget_alarm_enabled, R.id.widget_cfg_widget_alarm_time);
        //ConfigureTextAndEnabled(Cache.AlarmConfig, R.id.widget_cfg_forecast_alarm_enabled, R.id.widget_cfg_forecast_alarm_time);
        TextView lastFetchTectView = findViewById(R.id.weather_cfg_last_fetch_text);
        Date lastFetchTime = mCache.GetLastFetchTime();
        if (lastFetchTime != null)
        {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm");
            lastFetchTectView.setText(format.format(lastFetchTime));
        }
        else
            lastFetchTectView.setText("-");

        Button downloadCancelButton = findViewById(R.id.weather_cfg_download_cancel_button);
        downloadCancelButton.setOnClickListener(v -> { CancelWorker(); });
        Button downloadForceButton = findViewById(R.id.weather_cfg_download_force_button);
        downloadForceButton.setOnClickListener(v -> { ForceFetch(); });
        Button requeueButton = findViewById(R.id.weather_cfg_download_requeue_button);
        requeueButton.setOnClickListener(v -> { ForceRequeue(); });
        Button widgetForceButton = findViewById(R.id.weather_cfg_widget_force_button);
        widgetForceButton.setOnClickListener(v -> { WidgetForce(); });

        Forecast.FormattingData localisationData = new Forecast.FormattingData(this);

        // get records
        if (mCache == null)
        {
            // widget not found in cache, so cache is bad
            // this can happen legitimately if the intent caused the load, but no widget data is currently loaded.
            // create our own local cache (see function, will work in most cases, but not all)
            LoadCacheClicked();
        }

        boolean hasValidData = false;
        if (mCache != null)
        {
            Forecast forecast = mCache.GetCachedForecast();
            mDays = null;
            mRecords = new ArrayList<>();
            if (forecast != null)
            {
                mDays = forecast.mDays;
                for (int i = 0; i < forecast.mRecords.length; ++i)
                {
                    Forecast.Record record = forecast.mRecords[i];

                    Calendar calendar = Calendar.getInstance();
                    calendar.setTimeInMillis(record.mDate.getTime());

                    // first hour of day needs a (rounded) Top
                    if (calendar.get(Calendar.HOUR_OF_DAY) == 0)
                    {
                        Row top = new Row();
                        top.mType = Row.Type.Top;
                        top.mRecord = record;
                        mRecords.add(top);
                    }

                    // all hours need a Mid
                    {
                        Row mid = new Row();
                        mid.mType = Row.Type.Mid;
                        mid.mRecord = record;
                        mRecords.add(mid);
                    }

                    // last hour of day needs a (rounded) Bot
                    if (calendar.get(Calendar.HOUR_OF_DAY) == 23)
                    {
                        Row bot = new Row();
                        bot.mType = Row.Type.Bot;
                        bot.mRecord = null;
                        mRecords.add(bot);
                    }

                    hasValidData = true;
                    //break; // debug HACK
                }
            }

            // list
            RecyclerView listView = findViewById(R.id.weather_cfg_list);
            LinearLayoutManager layoutManager = new LinearLayoutManager(this);
            layoutManager.setOrientation(LinearLayoutManager.VERTICAL);
            layoutManager.scrollToPosition(0);
            listView.setLayoutManager(layoutManager);
            //listView.setHasFixedSize(true); << optimisation, if assets permit

            LoadEnabledColumns();
            mWeatherAdapter = new WeatherRecordAdapter(this, mRecords, mDays, listView, localisationData, mEnabledColumns);
            listView.setAdapter(mWeatherAdapter);
            ScrollToNow();
        }

        // show either listview or error message, based on availability of data
        {
            RecyclerView listView   = findViewById(R.id.weather_cfg_list);
            TextView noDataTextView = findViewById(R.id.weather_cfg_no_data);

            listView.setVisibility(      hasValidData ? View.VISIBLE : View.GONE   );
            noDataTextView.setVisibility(hasValidData ? View.GONE    : View.VISIBLE);
        }

        // widget id
        TextView widgetIdTextView = findViewById(R.id.weather_cfg_id);
        widgetIdTextView.setText(Integer.toString(mWidgetId));

        // location selection, via drawer
        mLocations = LocationData.GetMutableLocations(this);
        NavigationView navigationView = findViewById(R.id.weather_cfg_navigation);

        {
            View header = navigationView.getHeaderView(0);
            TextView version = header.findViewById(R.id.nav_version);

            try
            {
                PackageInfo packageInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
                version.setText("v" + packageInfo.versionName);
            }
            catch (Exception ignored)
            {
            }
        }

        Menu menu = navigationView.getMenu();

        MenuItem subMenuItem = menu.findItem(R.id.action_nav_locations_submenu);
        if (subMenuItem != null)
        {
            SubMenu subMenu = subMenuItem.getSubMenu();
            subMenu.clear();

            int index = MENU_ID_LOCATIONS_BASE;
            for(LocationData location : LocationData.GetMutableLocations(this))
            {
                MenuItem item = subMenu.add(0, index++, Menu.NONE, location.mName);
                item.setIcon(android.R.drawable.ic_menu_mylocation);
            }

            {
                MenuItem item = subMenu.add(0, MENU_ID_MANAGE_LOCATIONS, Menu.NONE, R.string.weather_act_appdrawer_manage_locations);
                item.setIcon(android.R.drawable.ic_menu_edit);
            }
        }

        subMenuItem = menu.findItem(R.id.action_nav_elements_submenu);
        if (subMenuItem != null)
        {
            SubMenu subMenu = subMenuItem.getSubMenu();
            subMenu.clear();

            int index = MENU_ID_ELEMENTS_BASE;
            for(Forecast.Element element : Forecast.Record.GetElements())
            {
                MenuItem item = subMenu.add(0, index++, Menu.NONE, element.mName);

                boolean checked = IsColumnEnabled(element);
                SetMenuItemIcon(item, checked);
            }
        }

        navigationView.setNavigationItemSelectedListener( menuItem ->
            {
                int id = menuItem.getItemId();
                boolean close = true;

                if (id == R.id.actions_nav_app_preferences)
                {
                    StartPreferencesActivity();
                }
                else if (id == MENU_ID_MANAGE_LOCATIONS)
                {
                    Intent intent = new Intent(this, LocationManageActivity.class);
                    intent.putExtra(LocationManageActivity.EXTRA_WIDGET_ID, mWidgetId);
                    startActivity(intent);
                }
                else if (id < MENU_ID_ELEMENTS_BASE)
                {
                    LocationData location = mLocations.get(id);

                    FLogger.Log(TAG, "loc select: " + location.mName);
                    LocationData.Set(getApplicationContext(), mWidgetId, location);

                    // - similar to onResume(), but we at least want to invalidate the
                    //   widgetid -> location_guid hash map as we've changed the
                    //   location for this widget
                    // - arguably we could pass Full here, which would also cause
                    //   cause the worker to be forced to update now,
                    //   which tbh is probably desirable but imo it would be nice
                    //   if it was optional
                    RefreshCache(RefreshCacheAction.JustInvalidateHashMap);
                    CompletedOnMainThread();
                }
                else if (id - MENU_ID_ELEMENTS_BASE < Forecast.Record.GetElements().length)
                {
                    Forecast.Element element = Forecast.Record.GetElements()[id - MENU_ID_ELEMENTS_BASE];
                    boolean checked = IsColumnEnabled(element);
                    checked = !checked;
                    SetColumnEnabled(element, checked);

                    mWeatherAdapter.RefreshColumns(mEnabledColumns);
                    setColumnHeaders(findViewById(R.id.weather_cfg_header), localisationData);

                    SetMenuItemIcon(menuItem, checked);

                    close = false;
                }

                if (close)
                    mDrawer.closeDrawer(GravityCompat.START);

                return true;
            });

        // set toolbar title
        if (mCache != null)
            getSupportActionBar().setTitle(mCache.GetLocationName());
        else
            getSupportActionBar().setTitle("INVALID");

        // header
        LinearLayout linearLayout = findViewById(R.id.weather_cfg_header);
        setColumnHeaders(linearLayout, localisationData);

        int color = getResources().getColor(R.color.colorPrimary, getTheme());
        linearLayout.setBackgroundColor(color);

        // debug
        CheckBox debugsCheckBox = findViewById(R.id.weather_cfg_debugs);
        boolean debugs = com.mappy.weather.common.Preferences.GetBool(this, Preferences.KEY_DEBUG, false);
        debugsCheckBox.setChecked(debugs);
        debugsCheckBox.setOnCheckedChangeListener(
            (buttonView, isChecked) ->
            {
                ShowDebugs(isChecked);
                com.mappy.weather.common.Preferences.SetBool(this, Preferences.KEY_DEBUG, isChecked);
            });
        ShowDebugs(debugsCheckBox.isChecked());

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
    String mInvalidStatusString;
    ArrayList<LocationData> mLocations;

    static class Row
    {
        enum Type
        {
            Top,
            Mid,
            Bot;
        };
        Type mType;
        Forecast.Record mRecord;
    };

    Forecast.Day[] mDays;
    ArrayList<Row> mRecords;
    WeatherRecordAdapter mWeatherAdapter;
    Cache mCache;

    void ScrollToNow()
    {
        Date alignedDate = GetAlignedDate();
        int selectedRow = -1;

        for (int i = 0; i < mRecords.size(); ++i)
        {
            Row row = mRecords.get(i);

            if (row.mRecord != null && row.mRecord.mDate.equals(alignedDate))
                selectedRow = i;
        }

        if (selectedRow == -1)
            Toast.makeText(this, getString(R.string.weather_act_invalid_now), Toast.LENGTH_SHORT).show();
        else
        {
            RecyclerView listView = findViewById(R.id.weather_cfg_list);

            // technically, this just gets the item on-screen,
            // not specifically at the top
            listView.getLayoutManager().scrollToPosition(selectedRow);
        }
    }

    void Main_WidgetStatusChanged(WorkInfo.State state)
    {
        TextView textView = findViewById(R.id.widget_cfg_widget_status);
        textView.setText( (state != null) ? state.toString() : mInvalidStatusString);
    }

    void WidgetForce()
    {
        if (mWidgetId != -1)
            WeatherWidget.HourlyWorker_Now(this);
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

            text = format.format(date) + " " + this.getString(R.string.weather_act_approx_suffix);
        }
        textView.setText(text);
    }

    void ShowDebugs(boolean showDebugs)
    {
        LinearLayout layout = findViewById(R.id.weather_cfg_debug_group);
        layout.setVisibility(showDebugs ? View.VISIBLE : View.GONE);
    }

    // relay to RefreshCache
    // this does what ForceFetch() does, and more.
    // specifically
    // - clear/recreate Cache's HashMap entries
    // - explicitly reset the widget
    void LoadCacheClicked()
    {
        if (mWidgetId == -1)
            FLogger.Log(TAG, "mWidgetId == -1");
        else
        {
            RefreshCache(RefreshCacheAction.Full);
        }
    }

    // just instructs the current Cache to recreate its Worker and refresh.
    // the only feedback the widget will get is the completed callback)
    void ForceFetch()
    {
        if (mWidgetId != -1)
        {
            mCache.RefreshWorker();

            // DEBUG: call a second time so we trigger queue behaviour
            //mCache.RefreshWorker();
        }
    }

    void ForceRequeue()
    {
        if (mWidgetId != -1)
            mCache.RequeueWorker();
    }

    void CancelWorker()
    {
        if (mWidgetId != -1)
            mCache.CancelWorker();
    }

    void Main_CacheCompleted(WorkInfo.State state, Cache.OwnerData o)
    {
        CompletedOnMainThread();
    }

    void Main_CacheStatusChanged(WorkInfo.State state)
    {
        TextView textView = findViewById(R.id.widget_cfg_download_status);
        textView.setText((state != null) ? state.toString() : mInvalidStatusString);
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

    // column management
    static Forecast.Element[] mDefaultColumns =
    {
        Forecast.Record.ELEMENT_DATE,
        Forecast.Record.ELEMENT_RAIN_CHANCE,
        Forecast.Record.ELEMENT_RAIN_MM,
        Forecast.Record.ELEMENT_CODE_AND_NIGHT,
        Forecast.Record.ELEMENT_TEMP_ACTUAL,
        Forecast.Record.ELEMENT_WIND_SPEED,
    };
    Forecast.Element[] mEnabledColumns;
    void LoadEnabledColumns()
    {
        ArrayList<Forecast.Element> enabledElements = new ArrayList<>();

        Forecast.Element[] allElements = Forecast.Record.GetElements();
        for(String columnName : Preferences.GetColumns(this))
        {
            for(Forecast.Element element : allElements)
                if (element.mName.equals(columnName))
                    enabledElements.add(element);
        }

        if (enabledElements.size() > 0)
        {
            mEnabledColumns = new Forecast.Element[enabledElements.size()];
            enabledElements.toArray(mEnabledColumns);
        }
        else
        {
            mEnabledColumns = mDefaultColumns.clone();
        }
    }
    boolean IsColumnEnabled(Forecast.Element searchElement)
    {
        for(Forecast.Element testElement : mEnabledColumns)
            if (testElement == searchElement)
                return true;
        return false;
    }
    void SetMenuItemIcon(MenuItem item, boolean checked)
    {
        item.setIcon(
            checked ?
            R.mipmap.ic_menu_check_on :
            R.mipmap.ic_menu_check_off);
    }
    void SetColumnEnabled(Forecast.Element changeElement, boolean enable)
    {
        ArrayList<Forecast.Element> newColumns = new ArrayList<>();

        for(Forecast.Element iterElement : Forecast.Record.GetElements())
        {
            boolean enabled = IsColumnEnabled(iterElement);

            if (iterElement == changeElement)
                enabled = enable;

            if (enabled)
                newColumns.add(iterElement);
        }

        mEnabledColumns = new Forecast.Element[newColumns.size()];
        newColumns.toArray(mEnabledColumns);

        ArrayList<String> enabledColumnNames = new ArrayList<>();
        for(Forecast.Element element : mEnabledColumns)
            enabledColumnNames.add(element.mName);
        Preferences.SetColumns(this, enabledColumnNames); // this is quite slow :(
    }



    public void setColumnHeaders(LinearLayout linearLayout, Forecast.FormattingData formattingData)
    {
        RecyclerView recyclerView = linearLayout.findViewById(R.id.weatherrow_elements);

        MyLinearLayoutManager linearLayoutManager = new MyLinearLayoutManager(recyclerView.getContext(), recyclerView);
        linearLayoutManager.setOrientation(LinearLayoutManager.HORIZONTAL);
        linearLayoutManager.SetNumColumns(mEnabledColumns.length);
        recyclerView.setLayoutManager(linearLayoutManager);
        //recyclerView.setHasFixedSize(true);

        WeatherElementAdapter weatherElementAdapter = new WeatherElementAdapter(mEnabledColumns, formattingData, true);
        recyclerView.setAdapter(weatherElementAdapter);
    }
}
