// Configure activity and widget (during creation) pull from a shared cache mapped by widget id
// - the cache is an in-memory container of the data,
//   which can also be stored on disk in util.location.LocationData
// - use a [job system] worker to ensure we update the widget on the hour
//   and optionally update our weather data if it is stale
package com.mappy.weather.util.forecast;

import android.content.Context;
import android.util.Base64;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.ListenableWorker;
import androidx.work.WorkInfo;
import androidx.work.WorkerParameters;

import com.mappy.weather.R;
import com.mappy.loglib.FLogger;
import com.mappy.weather.common.Preferences;
import com.mappy.weather.util.WorkHelper;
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
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

// Cache is designed to ideally stay in memory, but worst case can be fetched from disk
public class Cache implements AutoCloseable, WorkHelper.StatusChanged, WorkHelper.Completed<Cache.OwnerData>
{
    private static final String TAG = "Weather.Forecast.Cache";

    private static final boolean DebugFrequentUpdates = false;
    private static final boolean DebugArtificialWaitInWorker = true; // slower = easier to watch status

    //
    // singleton access
    //

    static HashMap<Integer, Cache> mHashMap = new HashMap<>();

    public static Cache Get(Context context, int widgetId, WorkHelper.Params params)
    {
        if (!mHashMap.containsKey(widgetId))
        {
            Cache cache = new Cache(context, widgetId, params);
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

    Context mContext;
    int mWidgetId;
    LocationData mLocation;
    String mCacheFilename;
    Forecast mForecast;
    FetchDataHelper mFetchDataHelper;
    String mWorkerState;

    //
    // main lifetime stuff
    //

    Cache(Context context, int widgetId, WorkHelper.Params params)
    {
        mContext = context; //super(context, TAG);

        FLogger.Log(TAG, "ctor(widgetId=" + widgetId + ", createWorker=" + params.mCreateWorker + ")");

        mWidgetId = widgetId;

        mLocation = LocationData.Get(context, widgetId);

        mCacheFilename = context.getCacheDir() + "/" + "ForecastCache_" + mLocation.mName + ".txt";

        LoadCache();

        mFetchDataHelper = new FetchDataHelper(context, TAG, mWidgetId, mLocation, mCacheFilename);
        mFetchDataHelper.AddStatusChangedCallback(widgetId, this);
        mFetchDataHelper.AddCompletedCallback(widgetId, this);
        mFetchDataHelper.QueueCreate(params);
    }

    @Override
    public void close()
    {
        FLogger.Log(TAG, "close()");

        mFetchDataHelper.RemoveStatusChangedCallback(mWidgetId, this);
        mFetchDataHelper.RemoveCompletedCallback(mWidgetId, this);
        mFetchDataHelper.close();
    }

    //
    // external monitoring
    //

    public void AddStatusChangedCallback(WorkHelper.StatusChanged callback)
    {
        mFetchDataHelper.AddStatusChangedCallback(mWidgetId, callback);
        // TODO: something about a first call maybe?
    }

    public void RemoveStatusChangedCallback(WorkHelper.StatusChanged callback)
    {
        mFetchDataHelper.RemoveStatusChangedCallback(mWidgetId, callback);
    }

    public void AddCompletedCallback(WorkHelper.Completed<Cache.OwnerData> callback)
    {
        mFetchDataHelper.AddCompletedCallback(mWidgetId, callback);
    }

    public void RemoveCompletedCallback(WorkHelper.Completed<Cache.OwnerData> callback)
    {
        mFetchDataHelper.RemoveCompletedCallback(mWidgetId, callback);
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
    public Forecast GetCachedForecast()
    {
        return mForecast;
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

        if (mForecast == null)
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
        WorkHelper.Params params = new WorkHelper.Params();
        params.mCreateWorker = true;
        params.mForceRefresh = true;
        mFetchDataHelper.QueueCreate(params);
    }

    // similar to RefreshWorker, but we we don't want to refresh now, only to requeue
    public void RequeueWorker()
    {
        WorkHelper.Params params = new WorkHelper.Params();
        params.mCreateWorker = true;
        params.mForceReplace = true;
        mFetchDataHelper.QueueCreate(params);
    }

    public void CancelWorker()
    {
        mFetchDataHelper.CancelWorker();
    }

    // this is clunky, but simplifies WeatherActivity startup logic
    // as it can't know the state until something happens
    public String GetWorkerState()
    {
        return mWorkerState;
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
                mForecast = Forecast.ReadArrayFromString(jsonString);

                if (mForecast != null)
                    FLogger.Log(TAG, "LoadCache: read " + mForecast.mRecords.length + " records");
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
        if (mForecast != null && mForecast.mRecords.length >= 1)
        {
            Calendar now = Calendar.getInstance();
            int fetchHours = Preferences.GetInt(mContext, Preferences.KEY_FETCH_FREQUENCY_HOURS, Preferences.DefaultFetchFrequencyHours);
            now.add(Calendar.HOUR_OF_DAY, fetchHours);

            Date nowDate = new Date();
            nowDate.setTime(now.getTimeInMillis());

            Date lastRecord = mForecast.mRecords[mForecast.mRecords.length - 1].mDate;
            if (nowDate.before(lastRecord))
            {
                return false;
            }
        }

        return true;
    }

    // WorkHelper.StatusChanged
    @Override public void Main_StatusChanged(int id, WorkInfo.State state)
    {
        mWorkerState = state.toString();
    }

    public static class OwnerData
    {
        public Forecast mForecast;
        public String   mJson;
    }

    // WorkHelper.Main_Completed
    @Override public void Main_Completed(int id, WorkInfo.State state, OwnerData object)
    {
        OwnerData cacheData = (OwnerData)object;

        // if data is valid, update the cache
        // (by doing this on the main thread we avoid having go mutex guard the cache file read/write)
        if (cacheData.mForecast != null)
        {
            mForecast = cacheData.mForecast;
            SaveCache(cacheData.mJson); // we already have json, so write it out instead of encoding 'records' again
        }

        // re-queue (code moved from Worker_CreateOwnerData)
        if (state.equals(WorkInfo.State.CANCELLED))
            FLogger.Log(TAG, "state was CANCELLED, not re-queueing");
        else
        {
            WorkHelper.Params params = new WorkHelper.Params();
            params.mCreateWorker = true;
            mFetchDataHelper.QueueCreate(params);
        }
    }

    //
    //
    //

    static class FetchDataHelper extends WorkHelper<OwnerData>
    {
        final int mWidgetId;
        final LocationData mLocation;
        final String mCacheFilename;

        //
        // construct
        //

        public FetchDataHelper(Context context, String tag, int widgetId, LocationData location, String cacheFilename)
        {
            super(context, tag);

            mWidgetId = widgetId;

            // TODO: strictly, we need to be able to update these when the user changes location
            //       and have the job paramters update. afaics this bug has always existed
            mLocation = location;
            mCacheFilename = cacheFilename;
        }

        //
        // queueing logic
        //

        boolean mBusy = false;
        Queue<Params> mPendingParams = new LinkedList<>();

        // because JobExists() is async, we have to queue CreateWorker() calls
        public void QueueCreate(WorkHelper.Params params)
        {
            if (mBusy == false)
                DoCreate(params);
            else
            {
                // we'll handle this, but tbh it's unusual, so log
                FLogger.Log(GetDebugTag(), "Queued CreateWorker");
                mPendingParams.add(params);
            }
        }

        @Override
        protected void CreateWorkerComplete()
        {
            Params nextParams = mPendingParams.poll();
            if (nextParams != null)
                DoCreate(nextParams);
            else
                mBusy = false;
        }

        void DoCreate(Params params)
        {
            String TAG = GetDebugTag();

            mBusy = true;
            if (params.mForceRefresh)
            {
                // if a refresh has been requested, we definitely need to run now
                FLogger.Log(TAG, "DoCreate: forceRefresh");
                StartCreateWorker(params, false);
            }
            else
            {
                // otherwise, we'll check the last worker status
                AsyncGetWorkerState(
                    (List<WorkInfo> workInfos) ->
                    {
                        String soonReason = null;

                        if (NeedsCacheUpdate())
                            soonReason = "forecast stale or missing";
                        else if (workInfos.isEmpty())
                            soonReason = "no worker exists";
                        else
                            for (WorkInfo workInfo : workInfos)
                                switch(workInfo.getState())
                                {
                                    case FAILED:
                                    case CANCELLED:
                                        soonReason = "previous result not success: " + workInfo.getState().toString();
                                        break;
                                }

                        boolean isSoon = (soonReason != null);
                        FLogger.Log(TAG, "DoCreate: " + (isSoon ? "soon: " + soonReason : "much later"));

                        mNextTimeIsSoon = isSoon; // setup for GetNextTime() - tbh ideally we'd just pass this in
                        StartCreateWorker(params, false);
                    });
            }
        }

        private boolean NeedsCacheUpdate()
        {
            int fetchHours = Preferences.GetInt(mContext, Preferences.KEY_FETCH_FREQUENCY_HOURS, Preferences.DefaultFetchFrequencyHours);

            File cacheFile = new File(mCacheFilename);
            if (!cacheFile.exists())
                return true;

            long lastModified = cacheFile.lastModified();
            long now = Calendar.getInstance().getTimeInMillis();
            long timeSinceLastRead = now - lastModified;

            long oneMinute = 60 * 1000;
            long oneHour = 60 * oneMinute;
            long tooLong = DebugFrequentUpdates ? oneMinute : fetchHours * oneHour;

            return (timeSinceLastRead > tooLong);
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
            catch (Exception e)
            {
                FLogger.Log(TAG, "Execption in Compress: " + e);
            }

            builder.putString(RefreshWorker.KEY_OUT_BASE64_JSON, compressedJson); // may be null
        }

        static String Decompress(Data output)
        {
            String uncompressedJson = null;

            // decompress json
            try
            {
                String base64Json = output.getString(RefreshWorker.KEY_OUT_BASE64_JSON); // definitely produces null on FAILURE, guarded by caller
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

                gzipInputStream.close();
            }
            catch (Exception e)
            {
                FLogger.Log(TAG, "Execption in Decompress: " + e);
            }

            return uncompressedJson;
        }

        //
        // implement OnTheHourWorker classes
        //

        public static class RefreshWorker extends PotentiallyExpeditedWorker
        {
            public static final String KEY_IN_LAT = "Lat";
            public static final String KEY_IN_LON = "Lon";
            public static final String KEY_IN_TAG = "Tag";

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

                return download(inputData, name);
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
                // - write to 'room' (android sqlite wrapper)
                //   or sharedprefs (actaully viable: visible in data/data/X/shared_prefs/BLAH.xml)
                ListenableWorker.Result result;
                Forecast records = Query.DownloadForecast(context, lat, lon);
                boolean success = (records != null);
                if (success)
                {
                    String json = null;
                    try
                    {
                        json = Forecast.WriteArrayToString(records);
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

            @Override protected NotificationDetails GetNotificationDetails(Context context)
            {
                NotificationDetails details = new NotificationDetails();
                details.mChannelID = "weather.download_forecast";
                details.mChannelName = "Weather: download forecast";
                details.mText = context.getString(R.string.expedited_download_text);
                return details;
            }
        }

        //
        // implement OnTheHourWorker methods
        //

        boolean mNextTimeIsSoon;

        @Override
        protected Calendar GetNextTime()
        {
            Calendar nextTime = Calendar.getInstance();

            if (DebugFrequentUpdates)
                nextTime.add(Calendar.SECOND, 20);
            else
            {
                int hourOffset;
                if (mNextTimeIsSoon)
                    hourOffset = 1;
                else
                    hourOffset = Preferences.GetInt(mContext, Preferences.KEY_FETCH_FREQUENCY_HOURS, Preferences.DefaultFetchFrequencyHours);
                nextTime.add(Calendar.HOUR_OF_DAY, hourOffset);

                int minuteOffset = new Random().nextInt(20) - 10;
                nextTime.add(Calendar.MINUTE, minuteOffset);
            }

            return nextTime;
        }

        @Override protected String GetWorkerTag()
        {
            return "weather_refresh_" + mWidgetId;
        }

        // we don't need 'forceRefresh' any more
        @Override protected void BuildInputData(Data.Builder builder, boolean forceRefresh, String tag)
        {
            int numHours = Preferences.GetInt(mContext, Preferences.KEY_FETCH_FREQUENCY_HOURS, Preferences.DefaultFetchFrequencyHours);
            builder.putFloat(RefreshWorker.KEY_IN_LAT, mLocation.mLat);
            builder.putFloat(RefreshWorker.KEY_IN_LON, mLocation.mLon);
            builder.putString(RefreshWorker.KEY_IN_TAG, tag);
        }

        @Override protected Class<? extends PotentiallyExpeditedWorker> GetWorkerClass()
        {
            return RefreshWorker.class;
        }


        protected @Override OwnerData Worker_CreateOwnerData(Data output, WorkInfo.State state)
        {
            FLogger.Log(TAG, "Worker_ProcessResult()");

            // decompress the worker results into json
            String json;
            if (state == WorkInfo.State.SUCCEEDED)
                json = Decompress(output);
            else
                json = null; // FAILED etc is the most likely issue, let's not even try (and we can log in exceptional cases)

            // build records from the json
            Forecast forecast;
            if (json != null)
                forecast = Forecast.ReadArrayFromString(json);
            else
                forecast = null;

            OwnerData ownerData = new OwnerData();
            ownerData.mForecast = forecast;
            ownerData.mJson = json;
            return ownerData;
        }
    }
}
