package com.mappy.weather.common;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import com.mappy.weather.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class Preferences
{
    private static final String TAG = "Common.Preferences";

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

    static public float GetFloat(Context context, String key, float defaultValue)
    {
        return Get(context).getFloat(key, defaultValue);
    }
    static public void SetFloat(Context context, String key, float newValue)
    {
        SharedPreferences.Editor editor = Preferences.Get(context).edit();
        editor.putFloat(key, newValue);
        editor.apply();
    }

    static public void Remove(Context context, String key)
    {
        SharedPreferences.Editor editor = Preferences.Get(context).edit();
        editor.remove(key);
        editor.apply();
    }

    // i always try to avoid putting these here and they sneak back in because
    // you need to store the default somewhere,
    // so just lean into it and add them all here

    public final static String KEY_NUM_DAYS = "numDays";
    public final static int DefaultNumDays = 2;

    public final static String KEY_FETCH_FREQUENCY_HOURS = "fetchFrequencyHours";
    public final static int DefaultFetchFrequencyHours = 4;

    public final static String KEY_LOCATIONS = "Locations";
    public final static String KEY_WIDGET_ID_TO_LOCATION_MAP = "WidgetToLocation";

    public final static String KEY_BOTTOM_EXPANDED = "BottomExpanded";

    // annoyingly we can't use putStringSet() as it stores as a HashSet<>, ie. unordered set
    private static final String KEY_COLUMNS = "COLUMNS";
    static public List<String> GetColumns(Context context)
    {
        List<String> columns = new ArrayList<>();
        try
        {
            String value = Get(context).getString(Preferences.KEY_COLUMNS, "");
            if (!value.isEmpty())
                columns = Arrays.asList(value.split(","));
        }
        catch(Exception e)
        {
            Log.d(TAG, "Exception reading " + Preferences.KEY_COLUMNS + ": " + e.toString());
        }
        return columns;
    }
    static public void SetColumns(Context context, List<String> columns)
    {
        SharedPreferences.Editor editor = Preferences.Get(context).edit();
        editor.remove(Preferences.KEY_COLUMNS);
        String value = String.join(",", columns);
        editor.putString(Preferences.KEY_COLUMNS, value);
        editor.apply();
    }

    public final static String KEY_NUM_HOURS_ON_WIDGET = "numHoursOnWidget";
    public final static int DefaultNumHoursOnWidget = 8;

    public final static String KEY_SHORT_ACTIVITY_DATA = "ShortActivityData";
    public final static boolean DefaultShortActivityData = false;

    // these exist in 'androidx.core:core:1.12.0', but it would increase our minimum sdk to 34
    // https://developer.android.com/reference/androidx/core/text/util/LocalePreferences
    // https://developer.android.com/reference/androidx/core/text/util/LocalePreferences.TemperatureUnit
    public final static String KEY_TEMPERATURE_UNIT = "TemperatureUnit";
    public final static int Temperature_Celsius = 0;
    public final static int Temperature_Fahrenheit = 1;
    public final static int DefaultTemperatureUnit = Temperature_Celsius;

    public final static String KEY_ENABLE_RANGES = "EnableRanges";
    public final static boolean DefaultEnableRanges = false; // experimental

    public final static String KEY_ELEMENT_PREFIX = "ElementRange";
    public final static String KEY_ELEMENT_SUFFIX_MIN = "Min";
    public final static String KEY_ELEMENT_SUFFIX_MAX = "Max";
    public final static String KEY_ELEMENT_SUFFIX_ENABLED = "Enabled";

    public final static String KEY_WIDGET_ELEMENT_TOP = "WidgetElementTop";
    public final static String KEY_WIDGET_ELEMENT_BOT = "WidgetElementBot";
    public final static String KEY_WIDGET_ELEMENT_MID_PROGRESS = "WidgetElementMidProgress";

    //
    public final static String KEY_BOTTOM_VIEW = "BottomView";

    // placement if this method is clumsy, but it's somewhere global
    // we also absolutely can support coloured progress bars, but afaics we'd have to switch to bitmaps, per my Calendar widget
    public static boolean CanWidgetUseColouredProgressBars()
    {
        return (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S);
    }
}
