// widget behaviour
package com.mappy.weather.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.StrictMode;
import android.widget.RemoteViews;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.WorkInfo;
import androidx.work.WorkerParameters;

import com.mappy.weather.R;
import com.mappy.loglib.FLogger;
import com.mappy.weather.activity.WeatherActivity;
import com.mappy.weather.common.Preferences;
import com.mappy.weather.util.WorkHelper;
import com.mappy.weather.util.forecast.Cache;
import com.mappy.weather.util.forecast.Forecast;
import com.mappy.weather.util.icons.WeatherIcons;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;

public class WeatherWidget
    extends AppWidgetProvider
{
    private static final String TAG = "Weather.Widget";

    public static final int Layout = R.layout.widget_hours;

    static void PopulateWidget(Context context, AppWidgetManager appWidgetManager, int id, Cache cache)
    {
        FLogger.Log(TAG, "PopulateWidget");

        int MaxHours = Preferences.GetInt(context, Preferences.KEY_NUM_HOURS_ON_WIDGET, Preferences.DefaultNumHoursOnWidget);
        RemoteViews[] hourViews = new RemoteViews[MaxHours];

        String packageName = context.getPackageName();
        RemoteViews mainView;
        mainView = new RemoteViews(packageName, R.layout.widget);
        mainView.removeAllViews(R.id.widget_layout); // afaics this prevents duplicate adds

        int parentId = R.id.widget_layout;
        for(int i = 0; i < MaxHours; ++i)
        {
            RemoteViews hourView = new RemoteViews(packageName, R.layout.widget_hour);
            mainView.addView(parentId, hourView);
            hourViews[i] = hourView;
        }

        // SetClickIntent()
        Intent intent = new Intent(context, WeatherActivity.class);
        intent.putExtra(WeatherActivity.EXTRA_WIDGET_ID, id);
        PendingIntent pendingIntent = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        mainView.setOnClickPendingIntent(R.id.widget_layout, pendingIntent);

        // apparently extreme evil
        StrictMode.ThreadPolicy policy = new StrictMode
                .ThreadPolicy.Builder().permitAll().build();
        StrictMode.setThreadPolicy(policy);

        // catch "A resource failed to call end"
        StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .penaltyLog()
                .build());

        // synchronously last good data
        Forecast forecast = cache.GetCachedForecast();
        FLogger.Log(TAG, "Got " + (forecast != null ? "valid" : "null") + " forecast");

        // fetch icons
        HashMap<WeatherIcons.Key, WeatherIcons.Condition> conditions = WeatherIcons.Conditions;
        FLogger.Log(TAG, "Got icons");

        // update ui
        Calendar calendarNow = Calendar.getInstance();
        calendarNow.set(Calendar.MINUTE, 0);
        calendarNow.set(Calendar.SECOND, 0);
        calendarNow.set(Calendar.MILLISECOND, 0);

        boolean gotData = (forecast != null && conditions != null);
        if (!gotData)
        {
            FLogger.Log(TAG, "Error: mRecords:" + (forecast != null) + " conditions:" + (conditions != null));
        }

        SimpleDateFormat shortDateFormat = new SimpleDateFormat("HH:mm");
        Forecast.FormattingData formattingData = new Forecast.FormattingData(context);
        String temperatureSuffix = formattingData.GetTemperatureSuffix();
        int numValidRecords = 0;
        for(int hourIndex = 0; hourIndex < MaxHours; ++hourIndex)
        {
            RemoteViews view = hourViews[hourIndex];

            Date dateNow = new Date();
            dateNow.setTime(calendarNow.getTimeInMillis());
            String shortTime = shortDateFormat.format(dateNow);
            view.setTextViewText(R.id.rep_time, shortTime);

            Forecast.Record record = gotData ? GetRecordForDate(dateNow, forecast.mRecords) : null;
            int icon = android.R.drawable.ic_delete;
            if (record != null)
            {
                view.setTextViewText(R.id.rep_rain, record.mRainChance + "%");
                view.setTextViewText(R.id.rep_temp, Math.round(formattingData.LocaliseTemperature(record.mTempActual)) + temperatureSuffix);

                boolean day = record.mIsDay;

                WeatherIcons.Key key = new WeatherIcons.Key(record.mWMOCode, !day);
                WeatherIcons.Condition condition = conditions.get(key);
                if (condition != null)
                    icon = condition.mResource;
                numValidRecords++;
            }
            else
            {
                view.setTextViewText(R.id.rep_rain, "0%");
                view.setTextViewText(R.id.rep_temp, "0C");
            }

            view.setImageViewResource(R.id.rep_icon_svg, icon);

            calendarNow.add(Calendar.HOUR_OF_DAY, 1);
        }

        FLogger.Log(TAG, "Trigger Android update (" + numValidRecords + " valid records)");
        appWidgetManager.updateAppWidget(id, mainView);

        /*
         * disabling: this is causing endless loops when
         * - time/date is wrong
         * - no data connection
         * the Cache ctor already causes a refresh when there is no timer set
         * so i'm going to see how reliable that alone is.
         * it's possible there are still cases we need to catch,
         * if so, we need to find a less aggressive approach
         *
        // when all work is done, check if we need to force a refresh
        // (which will call us again when its done)
        if (cache.NeedsForecast())
            cache.RefreshWorker();
         */
    }

    static Forecast.Record GetRecordForDate(Date date, Forecast.Record[] records)
    {
        for(Forecast.Record record : records)
            if (record.mDate.equals(date))
                return record;

        return null;
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds)
    {
        // There may be multiple widgets active, so update all of them
        for (int appWidgetId : appWidgetIds)
        {
            AppWidgetProviderInfo info = appWidgetManager.getAppWidgetInfo(appWidgetId);
            if (info.initialLayout == Layout)
            {
                FLogger.Log(TAG, "WeatherWidget.onUpdate " + Integer.toString(appWidgetId));
                updateAppWidget(context, appWidgetManager, appWidgetId, false);
            }
        }

        HourlyWorker_Queue(context);
    }

    // single static callback
    static class CacheChangedHandler implements Cache.Callback
    {
        @Override
        public void ForecastComplete(Context context, int handle, Forecast forecast)
        {
            if (forecast != null) // no point updating if there is no data
            {
                // trigger an update on the widget,
                // which will cause it to recreate its repaint the widget (and add the cache in the process)
                AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
                updateAppWidget(context, appWidgetManager, handle, false);
            }

            HourlyWorker_Queue(context);
        }

        @Override
        public void StatusChanged(Context context, int handle, /*WorkInfo.State*/String newState)
        {
        }
    }
    static CacheChangedHandler mHandler = new CacheChangedHandler();

    public static void updateAppWidget(Context context, AppWidgetManager appWidgetManager, int appWidgetId, boolean forceRefresh)
    {
        FLogger.Init(context); // TODO: move me to some common activity
        FLogger.Log(TAG, "weather updateAppWidget");

        // ensure a cache is created for this appWidgetId
        WorkHelper.Params params = new WorkHelper.Params();
        params.mCreateWorker = true;
        params.mForceRefresh = forceRefresh;
        Cache cache = Cache.Get(context, appWidgetId, params);

        // hook us up as a callback
        cache.Register(mHandler);

        // start the widget update process
        PopulateWidget(context, appWidgetManager, appWidgetId, cache);

        // it would be simpler to call SetupHourlyWorker() here,
        // but several places call it multiple times in succession, so let's not
    }

    @Override
    public void onEnabled(Context context)
    {
        FLogger.Log(TAG, "onEnabled");
    }

    @Override
    public void onDisabled(Context context)
    {
        FLogger.Log(TAG, "onDisabled");
    }

    @Override
    public void onDeleted(Context context, int[] appWidgetIds)
    {
        FLogger.Log(TAG, "onDeleted");

        for(int appWidgetId : appWidgetIds)
            Cache.Invalidate(context, appWidgetId);
    }

    @Override
    public void onReceive(Context context, Intent intent)
    {
        FLogger.Init(context); // TODO: move me to some common activity

        super.onReceive(context, intent);

        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
        int[] widgetIds = appWidgetManager.getAppWidgetIds(new ComponentName(context, WeatherWidget.class));
        String action = intent.getAction();
        boolean update = false;

        switch(action)
        {
            case Intent.ACTION_DATE_CHANGED:
            case Intent.ACTION_TIME_CHANGED:
            case Intent.ACTION_TIMEZONE_CHANGED:
            case Intent.ACTION_BOOT_COMPLETED: // Alarm.set() call is in widget update
                update = true;
                break;
        }

        if (update)
        {
            for(int widgetId : widgetIds)
            {
                FLogger.Log(TAG, "onReceive " + action + " for id " + widgetId);
                updateAppWidget(context, appWidgetManager, widgetId, false);
            }

            HourlyWorker_Queue(context);
        }
    }

    // called from LocationSelect when the Location for a widget has been selected
    public static void RecreateCacheForWidgetId(Context context, int appWidgetId, boolean bFull)
    {
        FLogger.Log(TAG, "RecreateCacheForWidgetId " + appWidgetId);

        // remove old Cache for widget, since it likely points at the wrong data anyway
        // this will also call Cache.close() which effectively kills the Observer
        Cache.Invalidate(context, appWidgetId);

        // use a debug mechanism to cause the next Worker setup to be 'REPLACE',
        // which will cause it to be run immediately (fetching data)
        boolean forceRefresh = bFull;

        // trigger an update on the widget,
        // which will cause it to recreate its repaint the widget (and add the cache in the process)
        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
        updateAppWidget(context, appWidgetManager, appWidgetId, forceRefresh);

        HourlyWorker_Queue(context);
    }

    //
    //
    //

    public interface HourlyWorker_Listener
    {
        void HourlyWorker_OnStatusChanged(String status);
    }

    static class OnTheHourWorkHelper extends WorkHelper
    {
        static final String TAG = "WidgetUpdate";

        ArrayList<HourlyWorker_Listener> mListeners = new ArrayList<>();
        String mCurrentStatus;

        public OnTheHourWorkHelper(Context context)
        {
            super(context, TAG);
            mCurrentStatus = context.getString(R.string.weather_act_debug_status_label);
        }

        public void Queue()
        {
            Params params = new Params();
            params.mCreateWorker = true;
            params.mForceReplace = true; // next time can only be specified as 'ms' relative to now, so we need this
            StartCreateWorker(params, false);
        }

        public void Now()
        {
            Params params = new Params();
            params.mCreateWorker = true;
            params.mForceRefresh = true;
            StartCreateWorker(params, false);
        }

        public void AddListener(HourlyWorker_Listener listener)
        {
            mListeners.add(listener);

            // bit odd, but quite useful for WeatherActivity: follow Observer design
            listener.HourlyWorker_OnStatusChanged(mCurrentStatus);
        }

        public void RemoveListener(HourlyWorker_Listener listener)
        {
            mListeners.remove(listener);
        }

        @Override protected String GetWorkerTag() { return "widget_update"; }
        @Override protected void BuildInputData(Data.Builder builder, boolean forceRefresh, String tag) {}
        @Override
        protected Class<? extends PotentiallyExpeditedWorker> GetWorkerClass() { return Worker.class; }

        @Override protected Calendar GetNextTime()
        {
            Calendar nextTime = Calendar.getInstance();
            nextTime.add(Calendar.HOUR_OF_DAY, 1);
            nextTime.set(Calendar.MINUTE, 0);
            nextTime.set(Calendar.SECOND, 0);
            nextTime.set(Calendar.MILLISECOND, 0);
            return nextTime;
        }

        @Override protected void MainThread_StatusChanged(WorkInfo.State state)
        {
            mCurrentStatus = state.toString();

            FLogger.Log(TAG, "Status: " + mCurrentStatus);
            for(HourlyWorker_Listener listener : mListeners)
                listener.HourlyWorker_OnStatusChanged(mCurrentStatus);
        }

        @Override protected void Worker_ProcessResult(Data output, WorkInfo.State state)
        {
            // defer the work to the main thread
            // tbh mainly because: without this we'll set the status to ENQUEUED before it has sent SUCCEEDED
            // ie. the 'SUCCEEDED' is also deferred, so match that
            Handler handler = new Handler(Looper.getMainLooper());
            handler.post(() ->
            {
                AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(mContext);
                int[] widgetIds = appWidgetManager.getAppWidgetIds(new ComponentName(mContext, WeatherWidget.class));
                for (int widgetId : widgetIds)
                    updateAppWidget(mContext, appWidgetManager, widgetId, false); // note: will recreate us

                HourlyWorker_Queue(mContext);
            });
        }

        @Override protected void CreateWorkerComplete() {}

        public static class Worker extends PotentiallyExpeditedWorker
        {
            public Worker(@NonNull Context context, @NonNull WorkerParameters workerParams)
            {
                super(context, workerParams);
            }

            @NonNull @Override public Result doWork()
            {
                return Result.success();
            }

            // implementing, but afaics as this is never expedited, we never need it
            @Override protected NotificationDetails GetNotificationDetails(Context context)
            {
                NotificationDetails details = new NotificationDetails();
                details.mChannelID = "weather.update_widget";
                details.mChannelName = "Weather: update widget";
                details.mText = context.getString(R.string.widget_refresh);
                return details;
            }
        }
    }

    static OnTheHourWorkHelper mOnTheHourWorkerHelper = null;

    static OnTheHourWorkHelper HourlyWorker_Get(Context context)
    {
        if (mOnTheHourWorkerHelper == null)
            mOnTheHourWorkerHelper = new OnTheHourWorkHelper(context);

        return mOnTheHourWorkerHelper;
    }

    static void HourlyWorker_Queue(Context context)
    {
        HourlyWorker_Get(context).Queue();
    }

    static public void HourlyWorker_Now(Context context)
    {
        HourlyWorker_Get(context).Now();
    }

    static public void HourlyWorker_Register(Context context, HourlyWorker_Listener listener)
    {
        HourlyWorker_Get(context).AddListener(listener);
    }

    static public void HourlyWorker_Unregister(Context context, HourlyWorker_Listener listener)
    {
        HourlyWorker_Get(context).RemoveListener(listener);
    }
}
