package com.mappy.weather.common;

import android.content.Context;
import android.content.SharedPreferences;

import com.mappy.weather.R;

public class Preferences
{
    public static SharedPreferences Get(Context context)
    {
        String key = context.getString(R.string.prefs_name);
        return context.getSharedPreferences(key, Context.MODE_PRIVATE);
    }

    static public boolean GetBool(Context context, String key, boolean defaultValue)
    {
        return Get(context).getBoolean(key, defaultValue);
    }

    static public void SetBool(Context context, String key, boolean newValue)
    {
        SharedPreferences.Editor editor = Preferences.Get(context).edit();
        editor.putBoolean(key, newValue);
        editor.apply();
    }

    static public String GetString(Context context, String key, String defaultValue)
    {
        return Get(context).getString(key, defaultValue);
    }

    static public void SetString(Context context, String key, String newValue)
    {
        SharedPreferences.Editor editor = Preferences.Get(context).edit();
        editor.putString(key, newValue);
        editor.apply();
    }

    static public int GetInt(Context context, String key, int defaultValue)
    {
        return Get(context).getInt(key, defaultValue);
    }

    static public void SetInt(Context context, String key, int newValue)
    {
        SharedPreferences.Editor editor = Preferences.Get(context).edit();
        editor.putInt(key, newValue);
        editor.apply();
    }

    // i always try to avoid putting these here and they sneak back in because
    // you need to store the default somewhere,
    // so just lean into it and add them all here

    public final static String KEY_NUM_DAYS = "numDays";
    public static int DefaultNumDays = 2;

    public final static String KEY_LOCATIONS = "Locations";
    public final static String KEY_WIDGET_ID_TO_LOCATION_MAP = "WidgetToLocation";

    public final static String KEY_DEBUG = "debug";

    public final static String KEY_LAST_COLUMN = "LastColumn";
    public final static int LastColumn_WindSpeed = 0;
    public final static int LastColumn_CloudCover = 1;
    static public int GetLastColumn(Context context)
    {
        return GetInt(context, KEY_LAST_COLUMN, LastColumn_WindSpeed);
    }
}
