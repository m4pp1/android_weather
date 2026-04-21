package com.mappy.weather.util;

import android.annotation.SuppressLint;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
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
import com.mappy.loglib.FLogger;
import com.mappy.weather.common.Preferences;
import com.mappy.weather.util.forecast.Cache;
import com.mappy.weather.util.forecast.Query;
import com.mappy.weather.util.forecast.Record;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

public abstract class OnTheHourWorker implements LifecycleOwner, AutoCloseable
{
    private static final boolean DebugPreventAllForceRefresh = false; // useful in some debug cases
    public static final boolean DebugFrequentUpdates = false;
    private static final boolean DebugDontCreateWorkerIfNoneFound = false;
    public static final boolean DebugArtificialWaitInWorker = true; // slower = easier to watch status

    final protected Context mContext;
    final String mTAG;

    public OnTheHourWorker(Context context, boolean createWorker, String tag)
    {
        mContext = context;
        mTAG = tag;

        CreateLifecycle();
        //CreateWorker(createWorker, false, false); << can'd do this yet
    }

    @Override
    public void close()
    {
        DestroyLifecycle();
    }

    //
    // we can probably inline these methods now
    //

    private LifecycleRegistry mLifecycleRegistry;

    void CreateLifecycle()
    {
        Log.d(mTAG, "CreateLifecycle()");

        mLifecycleRegistry = new LifecycleRegistry(this);
        mLifecycleRegistry.setCurrentState(Lifecycle.State.STARTED);
    }

    void DestroyLifecycle()
    {
        Log.d(mTAG, "DestroyLifecycle()");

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
    // interface for derived classes
    //

    abstract protected boolean PreventAllForceRefresh(boolean forceRefresh);
    abstract protected void BuildInputData(Data.Builder builder, boolean forceRefresh, String tag);
    abstract protected Class<? extends PotentiallyExpeditedWorker> GetWorkerClass();
    abstract protected void MainThread_StatusChanged(WorkInfo.State state);
    abstract protected void MainThread_ProcessResult(Data output, WorkInfo.State state);
    abstract protected String GetWorkerTag();

    //
    // Worker
    // - manually re-queueing oneshot timers prevents incremental slip
    //   as suggested in https://youtu.be/n9r5OCb7Qb8?t=1463
    // - its simpler to get the data out, though using 'progress' and a delay with 'periodic' works
    //   https://stackoverflow.com/questions/51476480/workstatus-observer-always-in-enqueued-state/76920949#76920949
    //
    public abstract static class PotentiallyExpeditedWorker extends Worker
    {
        public static final String KEY_IS_EXPEDITED = "IsExpedited";

        public PotentiallyExpeditedWorker(@NonNull Context context, @NonNull WorkerParameters workerParams)
        {
            super(context, workerParams);

            Data inputData = getInputData();
            if (inputData.getBoolean(KEY_IS_EXPEDITED, false))
                mIsExpedited = true;
        }

        boolean mIsExpedited = false;

        // https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running
        // - bulk of the implementation from here
        // - i'm not going to bother adding a cancel action, as the work is trivial
        //   and also my current cancel behaviour is 'cancel forever' as i only use it in a debug button
        // https://stackoverflow.com/questions/69627330/expedited-workrequests-require-a-listenableworker-to-provide-an-implementation-f
        // - creating the notification channel
        abstract protected ForegroundInfo createNotification();

        // requirement for expedited
        // source: https://stackoverflow.com/questions/69627330/expedited-workrequests-require-a-listenableworker-to-provide-an-implementation-f
        @NonNull
        @Override
        @SuppressLint("RestrictedApi")
        public ListenableFuture<ForegroundInfo> getForegroundInfoAsync()
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S || !mIsExpedited)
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
    }

    //
    //
    //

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
            FLogger.Log(mTAG, jobInfo.toString());
            return true; // note this is just: any job scheduled by our task exists. very placeholder as i can't identify them
        }
        return false;
    }

    // createWorker is false in initial call from weather configure activity, for debugging,
    // in that case we just want to observe the current state, otherwise we want a worker
    protected void CreateWorker(boolean createWorker, boolean forceRefresh, boolean isRequeue)
    {
        String tag = GetWorkerTag();
        FLogger.Log(mTAG, "CreateWorker " + tag);

        WorkManager workManager = WorkManager.getInstance(mContext);

        if (createWorker)
        {
            if (DebugPreventAllForceRefresh == false)
            {
                // we were queued by Resurrector, or a manual location change
                /*
                if (mDebugWidgetsRequiringWorkReplace.contains(mWidgetId))
                {
                    forceRefresh = true;
                    mDebugWidgetsRequiringWorkReplace.remove(Integer.valueOf(mWidgetId)); // remove value, not index
                }*/forceRefresh = PreventAllForceRefresh(forceRefresh);
            }

            // if it's a requeue, there won't be a job anyway, so skip logic
            if (!isRequeue)
            {
                // should occur on first use, ie. there is no scheduled job
                // or when we've manually cancelled the job
                boolean jobExists = JobExists();
                FLogger.Log(mTAG, "JobExists:" + jobExists);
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
                FLogger.Log(mTAG, "CreateWorker now");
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
                FLogger.Log(mTAG, "CreateWorker later"
                        + " now:" + dateFormat.format(nowDate)
                        + " next:" + dateFormat.format(startOfNextHourDate));
            }

            // what
            Data.Builder builder = new Data.Builder();
            /*int numHours = Preferences.GetInt(mContext, Preferences.KEY_FETCH_FREQUENCY_HOURS, Preferences.DefaultFetchFrequencyHours);
            builder.putString(Cache.RefreshWorker.KEY_IN_CACHE_NAME, mCacheFilename);
            builder.putBoolean(Cache.RefreshWorker.KEY_IN_FORCE_UPDATE, forceRefresh);
            builder.putFloat(Cache.RefreshWorker.KEY_IN_LAT, mLocation.mLat);
            builder.putFloat(Cache.RefreshWorker.KEY_IN_LON, mLocation.mLon);
            builder.putString(Cache.RefreshWorker.KEY_IN_TAG, tag);
            builder.putInt(Cache.RefreshWorker.KEY_IN_REFRESH_HOURS, numHours);*/BuildInputData(builder, forceRefresh, tag);

            /*Class<? extends ListenableWorker> workerClass =
                    (delayMs == 0) ?
                            Cache.ExpeditedRefreshWorker.class :
                            Cache.RefreshWorker.class;*/
            builder.putBoolean(PotentiallyExpeditedWorker.KEY_IS_EXPEDITED, (delayMs == 0));
            Class<? extends PotentiallyExpeditedWorker> workerClass = GetWorkerClass();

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
            FLogger.Log(mTAG, "CreateWorker with policy " + existingPolicy.toString());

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
                FLogger.Log(mTAG, "Worker onchanged():" + tag + " status:" + status);

                if (workInfo != null)
                {
                    WorkInfo.State state = workInfo.getState();

                    Handler handler = new Handler(Looper.getMainLooper());
                    handler.post(() ->
                    {
                        /*for(Cache.Callback callback : mRegisteredCallbacks)
                        {
                            callback.StatusChanged(mContext, mWidgetId, state);
                        }*/MainThread_StatusChanged(state);
                    });

                    if (state.isFinished())
                    {
                        /*String filename = workInfo.getOutputData().getString(Cache.RefreshWorker.KEY_OUT_FILENAME);
                        LoadResultsAndCallbackOnMainThread(mContext, filename, mWidgetId, state);*/
                        MainThread_ProcessResult(workInfo.getOutputData(), state); // NOTE: as-is you need to requeue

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

    /*void LoadResultsAndCallbackOnMainThread(Context context, String filename, int widgetId, WorkInfo.State state)
    {
        FLogger.Log(TAG, "LoadResultsAndCallbackOnMainThread()  " + filename);

        // decode results
        Record[] records;
        if (filename != null)
            records = Query.CreateRecordsFromTempFile(context, filename);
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
    }*/

    public void CancelWorker()
    {
        String tag = GetWorkerTag();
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
        String tag = GetWorkerTag();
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
}
