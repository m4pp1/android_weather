// goal was to abstract as much as possible worker specific code out of Cache
// so that can be focussed on application specifics
// there's still definitely some gunk here
package com.mappy.weather.util;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.ForegroundInfo;
import androidx.work.OneTimeWorkRequest;
import androidx.work.OutOfQuotaPolicy;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import androidx.work.impl.utils.futures.SettableFuture;

import com.google.common.util.concurrent.ListenableFuture;
import com.mappy.loglib.FLogger;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

public abstract class WorkHelper<TCompletionData> implements LifecycleOwner, AutoCloseable
{
    public interface StatusChanged { void Main_StatusChanged(int id, WorkInfo.State state); }
    public interface Completed<TCompletionData> { void Main_Completed(int id, WorkInfo.State state, TCompletionData o); }

    static class CallbackWithID<T>
    {
        public CallbackWithID(int id, T callback)
        {
            mID = id;
            mCallback = callback;
        }

        @Override
        public boolean equals(@Nullable Object obj)
        {
            if (obj == null)
                return false;

            if (obj.getClass() != this.getClass())
                return false;

            CallbackWithID<T> other = (CallbackWithID<T>)obj;
            return mID == other.mID && mCallback == other.mCallback;
        }

        int mID;
        T mCallback;
    }

    final protected Context mContext;
    final String mTAG;
    List< CallbackWithID<StatusChanged> >               mStatusChangedCallbacks = new ArrayList<>();
    List< CallbackWithID<Completed<TCompletionData>> >  mCompletedCallbacks     = new ArrayList<>();

    public WorkHelper(Context context, String tag)
    {
        mContext = context;
        mTAG = tag;

        CreateLifecycle();

        // sadly we can't call CreateWorker() here:
        // java requires that calling your base ctor is the first thing you do in a ctor,
        // so derived class hasn't had a chance to initialize yet
    }

    @Override
    public void close()
    {
        DestroyLifecycle();
    }

    public String GetDebugTag()
    {
        return mTAG;
    }

    public void AddStatusChangedCallback(int id, StatusChanged statusChanged)
    {
        CallbackWithID<StatusChanged> wrappedCallback = new CallbackWithID<StatusChanged>(id, statusChanged);
        if (!mStatusChangedCallbacks.contains(wrappedCallback))
            mStatusChangedCallbacks.add(new CallbackWithID<StatusChanged>(id, statusChanged));
    }

    public void RemoveStatusChangedCallback(int id, StatusChanged statusChanged)
    {
        mStatusChangedCallbacks.remove(new CallbackWithID<StatusChanged>(id, statusChanged));
    }

    public void AddCompletedCallback(int id, Completed<TCompletionData> completed)
    {
        CallbackWithID<Completed<TCompletionData>> wrappedCallback = new CallbackWithID<Completed<TCompletionData>>(id, completed);
        if (!mCompletedCallbacks.contains(wrappedCallback))
            mCompletedCallbacks.add(wrappedCallback);
    }

    public void RemoveCompletedCallback(int id, Completed<TCompletionData> completed)
    {
        mCompletedCallbacks.remove(new CallbackWithID<Completed<TCompletionData>>(id, completed));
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

    abstract protected Calendar GetNextTime();
    abstract protected void BuildInputData(Data.Builder builder, boolean forceRefresh, String tag);
    abstract protected Class<? extends PotentiallyExpeditedWorker> GetWorkerClass();
    abstract protected TCompletionData Worker_CreateOwnerData(Data output, WorkInfo.State state);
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
            mContext = context;

            Data inputData = getInputData();
            if (inputData.getBoolean(KEY_IS_EXPEDITED, false))
                mIsExpedited = true;
        }

        boolean mIsExpedited = false;
        final Context mContext;

        public static class NotificationDetails
        {
            public String mChannelID;
            public String mChannelName;
            public String mText;
        }
        abstract protected NotificationDetails GetNotificationDetails(Context context);

        // https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running
        // - bulk of the implementation from here
        // - i'm not going to bother adding a cancel action, as the work is trivial
        //   and also my current cancel behaviour is 'cancel forever' as i only use it in a debug button
        // https://stackoverflow.com/questions/69627330/expedited-workrequests-require-a-listenableworker-to-provide-an-implementation-f
        // - creating the notification channel
        ForegroundInfo createNotification()
        {
            NotificationDetails details = GetNotificationDetails(mContext);
            Context context = getApplicationContext();
            NotificationManager notificationManager = (NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            {
                NotificationChannel channel = new NotificationChannel(details.mChannelID, details.mChannelName, NotificationManager.IMPORTANCE_HIGH);
                notificationManager.createNotificationChannel(channel);
            }

            Notification notification = new NotificationCompat.Builder(context, details.mChannelID)
                    .setContentTitle(details.mText)
                    .setSmallIcon(android.R.drawable.ic_dialog_alert) // this doesn't display anything, but we need to provide something
                    .setOngoing(true)
                    .build();
            return new ForegroundInfo(1337, notification);
        }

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

    protected interface WorkerStateCallback
    {
        void Call(List<WorkInfo> workInfos);
    }

    protected void AsyncGetWorkerState(WorkerStateCallback callback)
    {
        WorkManager workManager = WorkManager.getInstance(mContext);
        String tag = GetWorkerTag();

        // note: listLiveData.getValue() always returns null,
        // to get current status you must observe
        // and will then (confusingly?) be sent the current status
        LiveData<List<WorkInfo>> listLiveData = workManager.getWorkInfosByTagLiveData(tag);
        listLiveData.observe(this, new Observer<List<WorkInfo>>()
        {
            @Override
            public void onChanged(List<WorkInfo> workInfos)
            {
                callback.Call(workInfos);

                listLiveData.removeObserver(this);
            }
        });
    }

    public static class Params
    {
        public boolean mCreateWorker = false;
        public boolean mForceRefresh = false;
        public boolean mForceReplace = false;
    };

    // - some of the later flow requires we check the job exists
    //   before we decide what we're going to do
    // - android doesn't expose a synchronous way of doing this,
    //   if you try to getValue() the LiveData<> you always null
    // - afaics their intended approach is you create an observer,
    //   and when it is ready it will give you an onChanged()
    //   for the *current* value (ie. this is pretty counter-intuitive imo,
    //   because it gives you a changed event for something which
    //   happened in the past - but in the absence of anything sync it kinda makes sense)
    protected void StartCreateWorker(Params params, boolean checkJobExists)
    {
        String tag = GetWorkerTag();
        FLogger.Log(mTAG, "CreateWorker " + tag);

        if (checkJobExists)
        {
            WorkManager workManager = WorkManager.getInstance(mContext);
            LiveData<List<WorkInfo>> listLiveData = workManager.getWorkInfosByTagLiveData(tag);
            WorkHelper<TCompletionData> thisHelper = this;
            listLiveData.observe(this, new Observer<List<WorkInfo>>()
            {
                @Override
                public void onChanged(List<WorkInfo> workInfos)
                {
                    boolean jobMissing = (workInfos == null);
                    if (!jobMissing)
                        for(WorkInfo workInfo : workInfos)
                            if (workInfo.getState().isFinished()) // strictly i only care about CANCELLED, but handle all these
                                jobMissing = true;

                    thisHelper.ActuallyCreateWorker(params, jobMissing);

                    listLiveData.removeObserver(this);
                }
            });
        }
        else
        {
            ActuallyCreateWorker(params, false);
        }
    }

    abstract protected void CreateWorkerComplete();

    void ActuallyCreateWorker(Params params, boolean jobMissing)
    {
        WorkManager workManager = WorkManager.getInstance(mContext);
        String tag = GetWorkerTag();

        if (params.mCreateWorker)
        {
            // should occur on first use, ie. there is no scheduled job
            // or when we've manually cancelled the job
            FLogger.Log(mTAG, "JobMissing:" + jobMissing);
            if (jobMissing)
            {
                params.mForceRefresh = true; // if we don't have a job, something has probably gone badly wrong, force refresh
            }
        }

        if (params.mCreateWorker)
        {
            // when
            long delayMs;
            if (params.mForceRefresh)
            {
                FLogger.Log(mTAG, "CreateWorker now");
                delayMs = 0;
            }
            else
            {
                Calendar nextTime = GetNextTime();
                Calendar now = Calendar.getInstance();
                delayMs = nextTime.getTimeInMillis() - now.getTimeInMillis();

                SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm");
                Date nowDate = new Date(now.getTimeInMillis());
                Date startOfNextHourDate = new Date(nextTime.getTimeInMillis());
                FLogger.Log(mTAG, "CreateWorker later"
                        + " now:" + dateFormat.format(nowDate)
                        + " next:" + dateFormat.format(startOfNextHourDate));
            }

            // what
            Data.Builder builder = new Data.Builder();
            BuildInputData(builder, params.mForceRefresh, tag);
            builder.putBoolean(PotentiallyExpeditedWorker.KEY_IS_EXPEDITED, params.mForceRefresh);

            Class<? extends PotentiallyExpeditedWorker> workerClass = GetWorkerClass();
            OneTimeWorkRequest.Builder widgetWorkRequestBuilder =
                    new OneTimeWorkRequest.Builder(workerClass)
                            //.setConstraints(new Constraints.Builder().build()) // TODO: some constraints?
                            .setInputData(builder.build())
                            .addTag(tag);

            if (params.mForceRefresh)
                widgetWorkRequestBuilder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST);
            else
                widgetWorkRequestBuilder.setInitialDelay(delayMs, TimeUnit.MILLISECONDS);

            OneTimeWorkRequest widgetWorkRequest = widgetWorkRequestBuilder.build();

            ExistingWorkPolicy existingPolicy = (params.mForceRefresh || params.mForceReplace) ? ExistingWorkPolicy.REPLACE : ExistingWorkPolicy.KEEP;
            FLogger.Log(mTAG, "CreateWorker with policy " + existingPolicy.toString());

            workManager.enqueueUniqueWork(tag, existingPolicy, widgetWorkRequest);
        }

        FLogger.Log(mTAG, "Observer stuff");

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
                        for (CallbackWithID<StatusChanged> callback : mStatusChangedCallbacks)
                            callback.mCallback.Main_StatusChanged(callback.mID, state);
                    });

                    if (state.isFinished())
                    {
                        TCompletionData ownerData = Worker_CreateOwnerData(workInfo.getOutputData(), state);
                        handler.post(() ->
                            {
                                // NOTE: as-is *you* need to requeue
                                for (CallbackWithID<Completed<TCompletionData>> callback : mCompletedCallbacks)
                                    callback.mCallback.Main_Completed(callback.mID, state, ownerData);
                            });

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

        FLogger.Log(mTAG, "Queue item completed");
        CreateWorkerComplete();
    }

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
