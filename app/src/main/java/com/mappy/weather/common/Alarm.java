// thanks: https://www.appsrox.com/android/tutorials/dailyvocab/2/
package com.mappy.weather.common;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.mappy.loglib.FLogger;

import com.mappy.weather.R;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;

public class Alarm
{
    private static final String TAG = "Common.Alarm";

    //
    // public (mainly :P)
    //

    public static class Config
    {
        public Config(Class cls, String actionName, int intervalMinutes)
        {
            mClass = cls;
            mActionName = actionName;
            mIntervalMinutes = intervalMinutes;
        }

        public Class mClass;
        public String mActionName;
        public int mIntervalMinutes;
    }

    public static boolean isSet(Context context, Config config)
    {
        PendingIntent testIntent = createIntent(context, config, PendingIntent.FLAG_NO_CREATE);
        return (testIntent != null);
    }

    public static Calendar getNextTime(Context context, Config config)
    {
        SharedPreferences prefs = getPrefs(context);
        String key = getKey(config);
        String value = prefs.getString(key, null);
        if (value != null)
        {
            try
            {
                Date date = getDateFormat().parse(value);
                Calendar nextTime = Calendar.getInstance();
                nextTime.setTimeInMillis(date.getTime());

                if (config.mIntervalMinutes > 0)
                {
                    Calendar now = Calendar.getInstance();
                    //long deltaMS = (long)config.mIntervalMinutes * 60L * 1000L;
                    while(nextTime.before(now))
                    {
                        FLogger.Log(TAG, "add"); // i've got it in my head this can endless loop, log to see
                        nextTime.add(Calendar.MINUTE, config.mIntervalMinutes);
                        //nextTime.setTimeInMillis(nextTime.getTimeInMillis() + deltaMS);
                    }
                }

                return nextTime;
            }
            catch(Exception e)
            {
                e.printStackTrace();
            }
        }

        return null;
    }

    private static void setNextTime(Context context, Config config, Calendar nextTime)
    {
        try {
            Date date = new Date();
            date.setTime(nextTime.getTimeInMillis());

            SharedPreferences prefs = getPrefs(context);
            String key = getKey(config);
            String value = getDateFormat().format(date);

            SharedPreferences.Editor editor = prefs.edit();
            editor.putString(key, value);
            editor.apply(); // async
        }
        catch(Exception e)
        {
            e.printStackTrace();
        }
    }

    public static void set(Context context, Config config, Calendar nextTime, boolean ignoreIfAlreadySet)
    {
        AlarmManager alarmManager = (AlarmManager)context.getSystemService(Context.ALARM_SERVICE);
        long intervalMS = config.mIntervalMinutes * 60L * 1000L;

        if (ignoreIfAlreadySet)
        {
            // beware: if we specify a new interval, we'll also early out here
            if (isSet(context, config))
            {
                FLogger.Log(TAG, "Alarm already exists for " + config.mClass.getName() + " " + config.mActionName);
                return;
            }
        }

        // A quirk of this approach of zeroing things is that we'll set our initial
        // trigger time to be in the past, which Android triggers immediately,
        // so callers may have to handle two updates firing at the same time.
        // The advantage though is that a one hour interval triggers on the hour.
        if (nextTime == null)
        {
            nextTime = Calendar.getInstance();
            nextTime.set(Calendar.MILLISECOND, 0);
            nextTime.set(Calendar.SECOND, 0);
            if (config.mIntervalMinutes >= 60) nextTime.set(Calendar.MINUTE, 0);
            if (config.mIntervalMinutes >= 60 * 24) nextTime.set(Calendar.HOUR, 0);
        }

        PendingIntent pendingIntent = createIntent(context, config, 0);

        alarmManager.cancel(pendingIntent);
        if (config.mIntervalMinutes > 0)
            alarmManager.setInexactRepeating(
                    AlarmManager.RTC,
                    nextTime.getTimeInMillis(),
                    intervalMS,
                    pendingIntent);
        else
            alarmManager.set(AlarmManager.RTC, nextTime.getTimeInMillis(), pendingIntent);

        setNextTime(context, config, nextTime);

        FLogger.Log(TAG, "Setting alarm for " + config.mClass.getName() + " " + config.mActionName + " interval " + Integer.toString(config.mIntervalMinutes));
    }

    public static void cancel(Context context, Config config)
    {
        AlarmManager alarmManager = (AlarmManager)context.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pendingIntent = createIntent(context, config, 0);
        alarmManager.cancel(pendingIntent);
    }

    //
    // private
    //

    static PendingIntent createIntent(Context context, Config config, int flags)
    {
        Intent intent = new Intent(context, config.mClass);
        intent.setAction(config.mActionName);

        return PendingIntent.getBroadcast(context, 0, intent, flags);
    }

    private static SharedPreferences getPrefs(Context context)
    {
        String key = context.getString(R.string.prefs_name);
        return context.getSharedPreferences(key, Context.MODE_PRIVATE);
    }

    private static String getKey(Config config)
    {
        return config.mClass.getName() + "_" + config.mActionName + "_NextAlarm";
    }

    public static SimpleDateFormat getDateFormat()
    {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm");
    }
}
