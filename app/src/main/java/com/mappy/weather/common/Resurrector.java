package com.mappy.weather.common;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Debug;

import com.mappy.weather.weather.forecast.Cache;
import com.mappy.weather.weather.widget.WeatherWidget;

public class Resurrector
{
    static public void ResurrectWidgets(Context context)
    {
        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);

        ResurrectWeather(context, appWidgetManager);
    }

    static void ResurrectWeather(Context context, AppWidgetManager appWidgetManager)
    {
        int[] ids = appWidgetManager.getAppWidgetIds(new ComponentName(context, WeatherWidget.class));
        for(int id : ids)
        {
            // given we're in the resurrector, if the debugger is attached, this is very likely a debugger load
            // so it's probably helpful to restart our WorkManager Workers
            if (Debug.isDebuggerConnected())
                Cache.DebugQueueWidgetReplace(id);

            WeatherWidget.updateAppWidget(context, appWidgetManager, id);
        }
    }
}
