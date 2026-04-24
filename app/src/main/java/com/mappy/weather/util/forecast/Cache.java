// Configure activity and widget (during creation) pull from a shared cache mapped by widget id
// - the cache is an in-memory container of the data,
//   which can also be stored on disk in util.location.LocationData
// - use a [job system] worker to ensure we update the widget on the hour
//   and optionally update our weather data if it is stale
package com.mappy.weather.util.forecast;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.work.Data;
import androidx.work.ForegroundInfo;
import androidx.work.ListenableWorker;
import androidx.work.WorkInfo;
import androidx.work.WorkerParameters;

import com.mappy.weather.R;
import com.mappy.loglib.FLogger;
import com.mappy.weather.common.Preferences;
import com.mappy.weather.util.OnTheHourWorker;
import com.mappy.weather.util.location.LocationData;

import org.json.JSONException;

import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

// Cache is designed to ideally stay in memory, but worst case can be fetched from disk
public class Cache extends OnTheHourWorker
{
    private static final String TAG = "Weather.Forecast.Cache";

    //
    // singleton access
    //

    static HashMap<Integer, Cache> mHashMap = new HashMap<>();
    static List<Integer> mDebugWidgetsRequiringWorkReplace = new ArrayList<>();

    public static void DebugQueueWidgetReplace(int widgetId)
    {
        mDebugWidgetsRequiringWorkReplace.add(widgetId);
    }

    public static Cache Get(Context context, int widgetId, boolean createWorker)
    {
        if (!mHashMap.containsKey(widgetId))
        {
            Cache cache = new Cache(context, widgetId, createWorker);
            mHashMap.put(widgetId, cache);
        }

        return mHashMap.get(widgetId);
    }

    // widget id likely has a new location, so should create a Cache for that location
    public static void Invalidate(Context context, int widgetId)
    {
        Cache cache = mHashMap.get(widgetId);
        cache.close();

        mHashMap.remove(widgetId);
    }

    public static void InvalidateCacheGUID(Context context, String guid)
    {
        ArrayList<Integer> killWidgetIds = new ArrayList<>();
        for(Map.Entry<Integer,Cache> entry : mHashMap.entrySet())
        {
            int widgetId = entry.getKey();
            Cache cache = entry.getValue();
            if (cache.mLocation.mGUID.equals(guid))
            {
                killWidgetIds.add(widgetId);
            }
        }

        for(int widgetId : killWidgetIds)
            Invalidate(context, widgetId);
    }

    //
    // members
    //

    int mWidgetId;
    LocationData mLocation;
    String mCacheFilename;
    Record[] mRecords;

    //
    // main lifetime stuff
    //

    Cache(Context context, int widgetId, boolean createWorker)
    {
        super(context, createWorker, TAG);

        FLogger.Log(TAG, "ctor(widgetId=" + widgetId + ", createWorker=" + createWorker +")");

        mWidgetId = widgetId;

        mLocation = LocationData.Get(context, widgetId);

        mCacheFilename = context.getCacheDir() + "/" + "ForecastCache_" + mLocation.mName + ".txt";

        LoadCache();

        CreateWorker(createWorker, false, false);
    }

    @Override
    public void close()
    {
        FLogger.Log(TAG, "close()");

        super.close();
    }

    //
    // external monitoring
    //

    List<Callback> mRegisteredCallbacks = new ArrayList<>();

    public interface Callback
    {
       // receiving updated forecasts
        void ForecastComplete(Context context, int handle, Record[] records);

        // intended for debugging
        void StatusChanged(Context context, int handle, WorkInfo.State newState);
    };

    public void Register(Callback callback)
    {
        if (!mRegisteredCallbacks.contains(callback))
            mRegisteredCallbacks.add(callback);
        // TODO: something about a first call maybe?
    }

    public void Unregister(Callback callback)
    {
        mRegisteredCallbacks.remove(callback);
    }

    //
    // main public interface
    //

    public String GetLocationDescription()
    {
        return mLocation.GetDescription();
    }

    public String GetLocationName()
    {
        return mLocation.mName;
    }

    // Widget refresh: return whatever we have cached, and optionally requeue
    public Record[] GetCachedRecords()
    {
        return mRecords;
    }

    public Date GetLastFetchTime()
    {
        File file = new File(mCacheFilename);
        if (!file.exists())
            return null;

        Date date = new Date();
        date.setTime(file.lastModified());
        return date;
    }

    public boolean NeedsForecast()
    {
        String status = "";

        if (mRecords == null)
            status = "null records";
        else if (AreRecordsStale())
            status = "stale records";
        else
            return false;

        FLogger.Log(TAG, "NeedsForecast() returned true: " + status);
        return true;
    }

    // gentler version of Invalidate() which just resets the worker (and triggers an update)
    public void RefreshWorker()
    {
        CreateWorker(true, true, false);
    }

    //
    // remaining private interface
    //

    void LoadCache()
    {
        File file = new File(mCacheFilename);
        if (file.exists())
        {
            try
            {
                FileInputStream inputStream = new FileInputStream(file);
                int size = inputStream.available();
                byte[] buffer = new byte[size];
                inputStream.read(buffer);
                inputStream.close();

                String jsonString = new String(buffer, StandardCharsets.UTF_8);
                mRecords = Record.ReadArrayFromString(jsonString);

                if (mRecords != null)
                    FLogger.Log(TAG, "LoadCache: read " + mRecords.length + " records");
                else
                    FLogger.Log(TAG, "LoadCache: read NULL records");
            }
            catch(Exception e)
            {
                FLogger.Log(TAG, "LoadCache: exception " + e);
            }
        }
        else
        {
            FLogger.Log(TAG, "LoadCache: none found");
        }
    }

    void SaveCache(String json)
    {
        File file = new File(mCacheFilename);
        try
        {
            if (!file.exists())
            {
                //noinspection ResultOfMethodCallIgnored
                file.createNewFile();
            }

            BufferedWriter buf = new BufferedWriter(new FileWriter(file, false));
            buf.append(json);
            buf.close();
        }
        catch (IOException e)
        {
            FLogger.Log(TAG, "SaveCache: exception " + e);
        }
    }

    boolean AreRecordsStale()
    {
        if (mRecords != null && mRecords.length >= 1)
        {
            Calendar now = Calendar.getInstance();
            int fetchHours = Preferences.GetInt(mContext, Preferences.KEY_FETCH_FREQUENCY_HOURS, Preferences.DefaultFetchFrequencyHours);
            now.add(Calendar.HOUR_OF_DAY, fetchHours);

            Date nowDate = new Date();
            nowDate.setTime(now.getTimeInMillis());

            Date lastRecord = mRecords[mRecords.length - 1].mDate;
            if (nowDate.before(lastRecord))
            {
                return false;
            }
        }

        return true;
    }


    //
    // private helpers for Worker and its MainThread_ProcessResult()
    // https://stackoverflow.com/a/62009097
    //

    static void Compress(String json, Data.Builder builder)
    {
        ByteArrayOutputStream byteStream = new ByteArrayOutputStream();
        String compressedJson = null;
        try
        {
            GZIPOutputStream zipStream = new GZIPOutputStream(byteStream);
            zipStream.write(json.getBytes(StandardCharsets.UTF_8));
            zipStream.close();
            byte[] byteArray = byteStream.toByteArray();
            compressedJson = Base64.encodeToString(byteArray, Base64.DEFAULT);
        }
        catch (IOException e)
        {
            throw new RuntimeException(e); // FIXME: non-fatal
        }

        builder.putString(RefreshWorker.KEY_OUT_BASE64_JSON, compressedJson); // may be null
    }

    static String Decompress(Data output)
    {
        String uncompressedJson = null;

        // decompress json
        try
        {
            String base64Json = output.getString(RefreshWorker.KEY_OUT_BASE64_JSON);
            byte[] decoded = Base64.decode(base64Json, Base64.DEFAULT);

            ByteArrayInputStream byteInputStream = new ByteArrayInputStream(decoded);
            GZIPInputStream gzipInputStream = new GZIPInputStream(byteInputStream);

            // write to decompressed output stream
            ByteArrayOutputStream byteOutputStream = new ByteArrayOutputStream();
            {
                final int smolSize = 256;
                byte[] smol = new byte[smolSize];
                int numRead;
                while ((numRead = gzipInputStream.read(smol, 0, smolSize)) >= 0)
                    byteOutputStream.write(smol, 0, numRead);
            }

            // produce a string from the decompressed output
            byte[] decompressedBytes = byteOutputStream.toByteArray();
            uncompressedJson = new String(decompressedBytes, StandardCharsets.UTF_8);
        }
        catch (IOException e)
        {
            throw new RuntimeException(e); // FIXME: non-fatal
        }

        return uncompressedJson;
    }

    //
    // implement OnTheHourWorker classes
    //

    public static class RefreshWorker extends PotentiallyExpeditedWorker
    {
        public static final String KEY_IN_CACHE_NAME = "CacheName";
        public static final String KEY_IN_FORCE_UPDATE = "ForceUpdate";
        public static final String KEY_IN_LAT = "Lat";
        public static final String KEY_IN_LON = "Lon";
        public static final String KEY_IN_TAG = "Tag";
        public static final String KEY_IN_REFRESH_HOURS = "RefreshHours";

        public static final String KEY_OUT_BASE64_JSON = "BASE64_JSON";

        public RefreshWorker(@NonNull Context context, @NonNull WorkerParameters workerParams)
        {
            super(context, workerParams);
        }

        @NonNull
        @Override
        public Result doWork()
        {
            Data inputData = getInputData();
            String name = inputData.getString(KEY_IN_TAG);
            FLogger.Log(TAG, "doWork() " + name);

            if (DebugArtificialWaitInWorker)
            {
                try
                {
                    Thread.sleep(1000);
                }
                catch(Exception e)
                {
                    e.printStackTrace();
                }
            }

            if (needsCacheUpdate(inputData))
            {
                return download(inputData, name);
            }

            return Result.success();
        }

        private boolean needsCacheUpdate(Data inputData)
        {
            boolean forceUpdate = inputData.getBoolean(KEY_IN_FORCE_UPDATE, false);

            if (forceUpdate)
                return true;

            String cacheName = inputData.getString(KEY_IN_CACHE_NAME);
            File cacheFile = new File(cacheName);
            if (!cacheFile.exists())
                return true;

            long lastModified = cacheFile.lastModified();
            long now = Calendar.getInstance().getTimeInMillis();
            long timeSinceLastRead = now - lastModified;

            long oneMinute = 60 * 1000;
            long oneHour = 60 * oneMinute;
            long numHours = inputData.getInt(KEY_IN_REFRESH_HOURS, Preferences.DefaultFetchFrequencyHours);
            long tooLong = DebugFrequentUpdates ? oneMinute : numHours * oneHour;

            return (timeSinceLastRead > tooLong);
        }

        private Result download(Data inputData, String name)
        {
            long startTime = System.currentTimeMillis();
            Context context = getApplicationContext();

            // read inputs
            float lat = inputData.getFloat(KEY_IN_LAT, 0);
            float lon = inputData.getFloat(KEY_IN_LON, 0);

            FLogger.Log(TAG, "Download forecast");

            // download and build Record[]s
            // - it's slightly redundant to json encode the records here,
            //   and then decode them out again on the main thread
            // - but we would have had to at least json encode it
            //   to write them to the cache, so it's not horrific
            // - we use Compress()/Decompress() as Worker can only handle 10k of data
            //   so it can guarantee it can persist it
            //   see https://medium.com/@mahmoud.selim.mahmoud/workmanager-pitfall-why-you-should-never-pass-large-data-to-a-worker-192194f0ef63
            // other options available
            // - hashmap write (with locks everywhere) from here: feels dodgy
            // - write to 'room' (android sqlite wrapper) or sharedprefs (no debug vis)
            ListenableWorker.Result result;
            Record[] records = Query.DownloadForecast(context, lat, lon);
            boolean success = (records != null);
            if (success)
            {
                String json = null;
                try
                {
                    json = Record.WriteArrayToString(records);
                }
                catch (JSONException e)
                {
                    throw new RuntimeException(e);
                }

                Data.Builder builder = new Data.Builder();
                Compress(json, builder);

                Data outputData = builder.build();
                result = Result.success(outputData);
            }
            else
                result = Result.failure();

            // log
            long time = System.currentTimeMillis() - startTime;
            FLogger.Log(TAG, "Got forecast in " + Long.toString(time) + "ms" + " " + (success ? "success" : "failure"));

            return result;
        }

        // https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running
        // - bulk of the implementation from here
        // - i'm not going to bother adding a cancel action, as the work is trivial
        //   and also my current cancel behaviour is 'cancel forever' as i only use it in a debug button
        // https://stackoverflow.com/questions/69627330/expedited-workrequests-require-a-listenableworker-to-provide-an-implementation-f
        // - creating the notification channel
        @Override
        protected ForegroundInfo createNotification()
        {
            Context context = getApplicationContext();
            NotificationManager notificationManager = (NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);

            String channel_id = "notify.forecast.channel";
            String channel_name = "Notify forecast channel";
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            {
                NotificationChannel channel = new NotificationChannel(channel_id, channel_name, NotificationManager.IMPORTANCE_HIGH);
                notificationManager.createNotificationChannel(channel);
            }

            String text = context.getString(R.string.expedited_download_text);
            Notification notification = new NotificationCompat.Builder(context, channel_id)
                    .setContentTitle(text)
                    .setSmallIcon(android.R.drawable.ic_dialog_alert) // this doesn't display anything, but we need to provide something
                    .setOngoing(true)
                    .build();
            return new ForegroundInfo(1337, notification);
        }
    }

    //
    // implement OnTheHourWorker methods
    //

    @Override protected String GetWorkerTag()
    {
        return "widget_" + mWidgetId; // TODO: should be called 'weather_refresh_'
    }

    @Override protected boolean PreventAllForceRefresh(boolean forceRefresh)
    {
        // we were queued by Resurrector, or a manual location change
        if (mDebugWidgetsRequiringWorkReplace.contains(mWidgetId))
        {
            mDebugWidgetsRequiringWorkReplace.remove(Integer.valueOf(mWidgetId)); // remove value, not index
            forceRefresh = true;
        }

        return forceRefresh;
    }

    @Override protected void BuildInputData(Data.Builder builder, boolean forceRefresh, String tag)
    {
        int numHours = Preferences.GetInt(mContext, Preferences.KEY_FETCH_FREQUENCY_HOURS, Preferences.DefaultFetchFrequencyHours);
        builder.putString(RefreshWorker.KEY_IN_CACHE_NAME, mCacheFilename);
        builder.putBoolean(RefreshWorker.KEY_IN_FORCE_UPDATE, forceRefresh);
        builder.putFloat(RefreshWorker.KEY_IN_LAT, mLocation.mLat);
        builder.putFloat(RefreshWorker.KEY_IN_LON, mLocation.mLon);
        builder.putString(RefreshWorker.KEY_IN_TAG, tag);
        builder.putInt(RefreshWorker.KEY_IN_REFRESH_HOURS, numHours);
    }

    @Override protected Class<? extends PotentiallyExpeditedWorker> GetWorkerClass()
    {
        return RefreshWorker.class;
    }

    @Override protected void MainThread_StatusChanged(WorkInfo.State state)
    {
        for(Callback callback : mRegisteredCallbacks)
        {
            callback.StatusChanged(mContext, mWidgetId, state);
        }
    }

    @Override protected void MainThread_ProcessResult(Data output, WorkInfo.State state)
    {
        FLogger.Log(TAG, "MainThread_ProcessResult()");

        // decompress the worker results into json
        String json = Decompress(output);

        // build records from the json
        Record[] records;
        if (json != null)
            records = Record.ReadArrayFromString(json);
        else
            records = null;

        // on the main thread...
        Handler handler = new Handler(Looper.getMainLooper());
        handler.post(() ->
        {
            // if data is valid, update the cache
            // (by doing this on the main thread we avoid having go mutex guard the cache file read/write)
            if (records != null)
            {
                mRecords = records;
                SaveCache(json); // we already json, so write it out instead of encoding 'records' again
            }

            // fire forecast complete callbacks
            for(Callback callback : mRegisteredCallbacks)
                callback.ForecastComplete(mContext, mWidgetId, records);

            // re-queue
            if (state.equals(WorkInfo.State.CANCELLED))
                FLogger.Log(TAG, "state was CANCELLED, not re-queueing");
            else
                CreateWorker(true, false, true);
        });
    }
}
