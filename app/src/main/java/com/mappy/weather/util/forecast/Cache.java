// Configure activity and widget (during creation) pull from a shared cache mapped by widget id
// - the cache is an in-memory container of the data,
//   which can also be stored on disk in util.location.LocationData
// - use a [job system] worker to ensure we update the widget on the hour
//   and optionally update our weather data if it is stale
package com.mappy.weather.util.forecast;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.ForegroundInfo;
import androidx.work.ListenableWorker;
import androidx.work.OneTimeWorkRequest;
import androidx.work.OutOfQuotaPolicy;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import androidx.work.impl.utils.futures.SettableFuture;

import com.google.common.util.concurrent.ListenableFuture;
import com.mappy.weather.R;
import com.mappy.weather.common.FLogger;
import com.mappy.weather.util.location.LocationData;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

// Cache is designed to ideally stay in memory, but worst case can be fetched from disk
public class Cache implements LifecycleOwner, AutoCloseable
{
    private static final String TAG = "Weather.Forecast.Cache";
    private static final boolean DebugPreventAllForceRefresh = false; // useful in some debug cases
    private static final boolean DebugFrequentUpdates = false;
    private static final boolean DebugDontCreateWorkerIfNoneFound = false;
    private static final boolean DebugArtificialWaitInWorker = true; // slower = easier to watch status

    //
    // singleton access
    //

    static HashMap<Integer, Cache> mHashMap = new HashMap<Integer, Cache>();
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

    // gentler version of Invalidate() which just resets the worker (and triggers an update)
    public void RefreshWorker()
    {
        CreateWorker(true, true, false);
    }

    Cache(Context context, int widgetId, boolean createWorker)
    {
        FLogger.Log(TAG, "ctor(widgetId=" + widgetId + ", createWorker=" + createWorker +")");

        mContext = context;
        mWidgetId = widgetId;

        mLocation = LocationData.Get(context, widgetId);

        mCacheFilename = context.getCacheDir() + "/" + "ForecastCache_" + mLocation.mName + ".txt";

        LoadCache();

        CreateLifecycle();
        CreateWorker(createWorker, false, false);
    }

    @Override
    public void close()
    {
        FLogger.Log(TAG, "close()");

        DestroyLifecycle();
    }

    //
    // handle management
    //

    List<Callback> mRegisteredCallbacks = new ArrayList<>();

    public interface Callback
    {
        void ForecastComplete(Context context, int handle, Record[] records);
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

    void FireCallbacks(Context context, Record[] records)
    {
        for(Callback callback : mRegisteredCallbacks)
        {
            callback.ForecastComplete(context, mWidgetId, records);
        }
    }

    //
    //
    //

    private LifecycleRegistry mLifecycleRegistry;

    void CreateLifecycle()
    {
        Log.d(TAG, "CreateLifecycle()");

        mLifecycleRegistry = new LifecycleRegistry(this);
        mLifecycleRegistry.setCurrentState(Lifecycle.State.STARTED);
    }

    void DestroyLifecycle()
    {
        Log.d(TAG, "DestroyLifecycle()");

        mLifecycleRegistry.setCurrentState(Lifecycle.State.DESTROYED);
    }

    @NonNull
    @Override
    public Lifecycle getLifecycle()
    {
        //Log.d(TAG, "getLifecycle() returning:" + mLifecycleRegistry.getCurrentState() + " observers:" + mLifecycleRegistry.getObserverCount());
        return mLifecycleRegistry;
    }

    //
    // Worker
    // - manually re-queueing oneshot timers prevents incremental slip
    //   as suggested in https://youtu.be/n9r5OCb7Qb8?t=1463
    // - its simpler to get the data out, though using 'progress' and a delay with 'periodic' works
    //   https://stackoverflow.com/questions/51476480/workstatus-observer-always-in-enqueued-state/76920949#76920949
    //

    public static class RefreshWorker extends Worker
    {
        public static final String KEY_IN_CACHE_NAME = "CacheName";
        public static final String KEY_IN_FORCE_UPDATE = "ForceUpdate";
        public static final String KEY_IN_LAT = "Lat";
        public static final String KEY_IN_LON = "Lon";
        public static final String KEY_IN_TAG = "Tag";

        public static final String KEY_OUT_FILENAME = "NewData";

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
            long tooLong = DebugFrequentUpdates ? oneMinute : 4 * oneHour;

            return (timeSinceLastRead > tooLong);
        }

        private Result download(Data inputData, String name)
        {
            long startTime = System.currentTimeMillis();

            // read inputs
            float lat = inputData.getFloat(KEY_IN_LAT, 0);
            float lon = inputData.getFloat(KEY_IN_LON, 0);

            FLogger.Log(TAG, "Download forecast");

            // download
            ListenableWorker.Result result;
            String filename = getApplicationContext().getCacheDir() + "/" + name + ".tmp";
            boolean success = Query.DownloadTo(getApplicationContext(), lat, lon, filename);
            if (success)
            {
                Data.Builder builder = new Data.Builder();
                builder.putString(KEY_OUT_FILENAME, filename);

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
    }

    public static class ExpeditedRefreshWorker extends RefreshWorker
    {
        public ExpeditedRefreshWorker(@NonNull Context context, @NonNull WorkerParameters workerParams)
        {
            super(context, workerParams);
        }

        // requirement for expedited
        // source: https://stackoverflow.com/questions/69627330/expedited-workrequests-require-a-listenableworker-to-provide-an-implementation-f
        @NonNull
        @Override
        @SuppressLint("RestrictedApi")
        public ListenableFuture<ForegroundInfo> getForegroundInfoAsync()
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            {
                return super.getForegroundInfoAsync();
            }
            else
            {
                SettableFuture<ForegroundInfo> notificationFuture = SettableFuture.create();

                ForegroundInfo notification = createNotification();
                notificationFuture.set(notification);

                return notificationFuture;
            }
        }

        // https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running
        // - bulk of the implementation from here
        // - i'm not going to bother adding a cancel action, as the work is trivial
        //   and also my current cancel behaviour is 'cancel forever' as i only use it in a debug button
        // https://stackoverflow.com/questions/69627330/expedited-workrequests-require-a-listenableworker-to-provide-an-implementation-f
        // - creating the notification channel
        private ForegroundInfo createNotification()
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

    LiveData<List<WorkInfo>> mSavedWorkerInfo;

    private boolean JobExists()
    {
        /* this always returns null, idk why. as does getWorkInfosByTagLiveData
        LiveData<List<WorkInfo>> listLiveData = workManager.getWorkInfosByTagLiveData(tag);
        List<WorkInfo> workInfos = listLiveData.getValue();
         */

        JobScheduler jobScheduler = (JobScheduler) mContext.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        List<JobInfo> jobInfos = jobScheduler.getAllPendingJobs();
        for(JobInfo jobInfo : jobInfos)
        {
            FLogger.Log(TAG, jobInfo.toString());
            return true; // note this is just: any job scheduled by our task exists. very placeholder as i can't identify them
        }
        return false;
    }

    String GetTag()
    {
        return "widget_" + mWidgetId; // TODO: should be called 'weather_refresh_'
    }

    // createWorker is false in initial call from weather configure activity, for debugging,
    // in that case we just want to observe the current state, otherwise we want a worker
    private void CreateWorker(boolean createWorker, boolean forceRefresh, boolean isRequeue)
    {
        String tag = GetTag();
        FLogger.Log(TAG, "CreateWorker " + tag);

        WorkManager workManager = WorkManager.getInstance(mContext);

        if (createWorker)
        {
            if (DebugPreventAllForceRefresh == false)
            {
                // we were queued by Resurrector, or a manual location change
                if (mDebugWidgetsRequiringWorkReplace.contains(mWidgetId))
                {
                    forceRefresh = true;
                    mDebugWidgetsRequiringWorkReplace.remove(Integer.valueOf(mWidgetId)); // remove value, not index
                }
            }

            // if it's a requeue, there won't be a job anyway, so skip logic
            if (!isRequeue)
            {
                // should occur on first use, ie. there is no scheduled job
                // or when we've manually cancelled the job
                boolean jobExists = JobExists();
                FLogger.Log(TAG, "JobExists:" + jobExists);
                if (!jobExists)
                {
                    if (DebugDontCreateWorkerIfNoneFound)
                        createWorker = false; // useful to confirm job is still cancelled in Configure activity
                    else
                        forceRefresh = true; // if we don't have a job, something has probably gone badly wrong, force refresh
                }
            }
        }

        if (createWorker)
        {
            // when
            long delayMs = 0;
            if (forceRefresh)
            {
                FLogger.Log(TAG, "CreateWorker now");
            }
            else
            {
                Calendar startOfNextHour = Calendar.getInstance();
                if (DebugFrequentUpdates)
                    startOfNextHour.add(Calendar.SECOND, 20);
                else
                {
                    startOfNextHour.add(Calendar.HOUR_OF_DAY, 1);
                    startOfNextHour.set(Calendar.MINUTE, 0);
                    startOfNextHour.set(Calendar.SECOND, 0);
                    startOfNextHour.set(Calendar.MILLISECOND, 0);
                }

                Calendar now = Calendar.getInstance();
                delayMs = startOfNextHour.getTimeInMillis() - now.getTimeInMillis();

                SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm");
                Date nowDate = new Date(now.getTimeInMillis());
                Date startOfNextHourDate = new Date(startOfNextHour.getTimeInMillis());
                FLogger.Log(TAG, "CreateWorker later"
                        + " now:" + dateFormat.format(nowDate)
                        + " next:" + dateFormat.format(startOfNextHourDate));
            }

            // what
            Data.Builder builder = new Data.Builder();
            builder.putString(RefreshWorker.KEY_IN_CACHE_NAME, mCacheFilename);
            builder.putBoolean(RefreshWorker.KEY_IN_FORCE_UPDATE, forceRefresh);
            builder.putFloat(RefreshWorker.KEY_IN_LAT, mLocation.mLat);
            builder.putFloat(RefreshWorker.KEY_IN_LON, mLocation.mLon);
            builder.putString(RefreshWorker.KEY_IN_TAG, tag);

            Class workerClass =
                (delayMs == 0) ?
                Cache.ExpeditedRefreshWorker.class :
                Cache.RefreshWorker.class;

            OneTimeWorkRequest.Builder widgetWorkRequestBuilder =
                new OneTimeWorkRequest.Builder(workerClass)
                    //.setConstraints(new Constraints.Builder().build()) // TODO: some constraints?
                    .setInputData(builder.build())
                    .addTag(tag);

            if (delayMs == 0)
                widgetWorkRequestBuilder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST);
            else
                widgetWorkRequestBuilder.setInitialDelay(delayMs, TimeUnit.MILLISECONDS);

            OneTimeWorkRequest widgetWorkRequest = widgetWorkRequestBuilder.build();

            ExistingWorkPolicy existingPolicy = forceRefresh ? ExistingWorkPolicy.REPLACE : ExistingWorkPolicy.KEEP;
            FLogger.Log(TAG, "CreateWorker with policy " + existingPolicy.toString());

            workManager.enqueueUniqueWork(tag, existingPolicy, widgetWorkRequest);
        }

        if (mSavedWorkerInfo != null)
            mSavedWorkerInfo.removeObservers(this);

        mSavedWorkerInfo = workManager.getWorkInfosByTagLiveData(tag);
        LifecycleOwner lifecycleOwner = this;
        mSavedWorkerInfo.observe(this, new Observer<List<WorkInfo>>()
        {
            @Override
            public void onChanged(List<WorkInfo> workInfos)
            {
                WorkInfo workInfo = null;
                String status = "no data";
                if (workInfos != null && !workInfos.isEmpty())
                {
                    workInfo = workInfos.get(0);
                    status = workInfo.toString();
                }
                FLogger.Log(TAG, "Worker onchanged():" + tag + " status:" + status);

                if (workInfo != null)
                {
                    WorkInfo.State state = workInfo.getState();

                    Handler handler = new Handler(Looper.getMainLooper());
                    handler.post(() ->
                    {
                        for(Callback callback : mRegisteredCallbacks)
                        {
                            callback.StatusChanged(mContext, mWidgetId, state);
                        }
                    });

                    if (state.isFinished())
                    {
                        String filename = workInfo.getOutputData().getString(RefreshWorker.KEY_OUT_FILENAME);
                        LoadResultsAndCallbackOnMainThread(mContext, filename, mWidgetId, state);

                        // self-destruct this observer, while we still can
                        // we don't want these stacking up
                        mSavedWorkerInfo.removeObservers(lifecycleOwner);
                    }
                }
            }
        });

        /* debug query
        // - this never returns anything
        // - if we get mSavedWorkerInfo, same
        WorkInfo.State state = GetWorkerState();
        FLogger.Log(TAG, "Query mSavedWorkerInfo got " + (state != null ? state.toString() : "null"));*/
    }

    void LoadResultsAndCallbackOnMainThread(Context context, String filename, int widgetId, WorkInfo.State state)
    {
        FLogger.Log(TAG, "LoadResultsAndCallbackOnMainThread()  " + filename);

        // decode results
        Record[] records;
        if (filename != null)
            records = Query.LoadRecords(context, filename);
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
                SaveCache();
            }

            // fire all callbacks
            FireCallbacks(context, records);

            // re-queue
            if (state.equals(WorkInfo.State.CANCELLED))
                FLogger.Log(TAG, "state was CANCELLED, not re-queueing");
            else
                CreateWorker(true, false, true);
        });
    }

    public void CancelWorker()
    {
        String tag = GetTag();
        WorkManager.getInstance(mContext).cancelAllWorkByTag(tag);
    }

    public WorkInfo.State GetWorkerState()
    {
        if (mSavedWorkerInfo != null)
        {
            List<WorkInfo> workInfos = mSavedWorkerInfo.getValue();
            if (workInfos != null && !workInfos.isEmpty())
            {
                WorkInfo workInfo = workInfos.get(0);
                return workInfo.getState();
            }
        }

        /* use WorkQuery: https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/manage-work#complex-queries
        WorkManager workManager = WorkManager.getInstance(mContext);
        String tag = GetTag();
        FLogger.Log(TAG, "Query with WorkQuery");
        WorkQuery workQuery = WorkQuery.Builder
                .fromTags(Arrays.asList(tag)
                //.fromTags(Arrays.asList(Cache.RefreshWorker.class.getName()) // doesn't work either
                //.addStates(Arrays.asList(WorkInfo.State.FAILED, WorkInfo.State.CANCELLED))
                //.addUniqueWorkNames(Arrays.asList("preProcess", "sync"))
                .build();
        //ListenableFuture<List<WorkInfo>> workInfos = workManager.getWorkInfos(workQuery);
        LiveData<List<WorkInfo>> liveData = workManager.getWorkInfosLiveData(workQuery);
        List<WorkInfo> workInfos = liveData.getValue();
        if (workInfos != null)
        {
            for(WorkInfo workInfo : workInfos)
            {
                return workInfo.getState();
            }
        }*/

        return null;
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

    //
    // private interface
    //

    Context mContext;
    int mWidgetId;
    LocationData mLocation;
    String mCacheFilename;

    Record[] mRecords;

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
                JSONObject jsonObject = new JSONObject(jsonString);
                JSONArray jsonArray = jsonObject.getJSONArray("cache");
                int numRecords = jsonArray.length();

                if (numRecords > 0)
                {
                    mRecords = new Record[numRecords];
                    for(int i = 0; i < numRecords; ++i)
                    {
                        JSONObject object = jsonArray.getJSONObject(i);
                        Record record = new Record();
                        record.Read(object);
                        mRecords[i] = record;
                    }
                }

                FLogger.Log(TAG, "LoadCache: read " + numRecords + " records");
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

    void SaveCache()
    {
        JSONArray jsonArray = new JSONArray();
        for(Record record : mRecords)
        {
            JSONObject jsonRecord = new JSONObject();
            record.Write(jsonRecord);

            jsonArray.put(jsonRecord);
        }

        String niceString = null;
        try
        {
            JSONObject jsonMain = new JSONObject();
            jsonMain.put("cache", jsonArray);
            niceString = jsonMain.toString(4);
        }
        catch (JSONException e)
        {
            e.printStackTrace();
        }

        File file = new File(mCacheFilename);
        try
        {
            if (!file.exists())
            {
                //noinspection ResultOfMethodCallIgnored
                file.createNewFile();
            }

            BufferedWriter buf = new BufferedWriter(new FileWriter(file, false));
            buf.append(niceString);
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
            now.add(Calendar.HOUR_OF_DAY, 8);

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
}
