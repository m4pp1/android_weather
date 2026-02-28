// weather icon lookup from resources
package com.mappy.weather.util.icons;

import android.util.Log;

import com.mappy.weather.R;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public class WeatherIcons
{
    private static final String TAG = "Weather.Icons";

    static public class Key
    {
        public int     mCode;
        public boolean mNight;

        public Key(int code, boolean night)
        {
            mCode = code;
            mNight = night;
        }

        @Override
        public boolean equals(Object other)
        {
            if (getClass() != other.getClass())
                return false;

            Key otherKey = (Key)other;
            return
                mCode  == otherKey.mCode &&
                mNight == otherKey.mNight;
        }

        @Override
        public int hashCode()
        {
            return Objects.hash(mCode, mNight);
        }
    }

    static public class Condition
    {
        public int mResource;
    };

    public static HashMap<Key, Condition> Conditions = Load();

    static HashMap<Key, Condition> Load()
    {
        long start = System.currentTimeMillis();

        HashMap<Key, Condition> conditions = SVG.DownloadWeatherIcons();

        long time = System.currentTimeMillis() - start;
        Log.d(TAG, "Downloaded icons in " + Long.toString(time) + "ms");

        return conditions;
    }

    // mappings from filenames observed in descriptions.json
    // to cc0 icons from https://github.com/amedia/meteo-icons
    // performed by hand
    static class SVG
    {
        enum Icon
        {
            Clear,
            PartlyCloudy,
            FullyCloud,
            Showers,
            Rain,
            Thunder,
            Frost,
            Fog,
        };

        static int[] mDayIcons =
        {
            R.drawable.weather_d_01, // Clear
            R.drawable.weather_d_03, // PartlyCloudy
            R.drawable.weather_d_04, // FullyCloud
            R.drawable.weather_d_09, // drizzle
            R.drawable.weather_d_10, // Showers
            R.drawable.weather_d_11, // Rain
            R.drawable.weather_d_49, // Frost
            R.drawable.weather_d_15, // Fog
        };

        static int[] mNightIcons =
        {
            R.drawable.weather_n_01, // Clear
            R.drawable.weather_n_03, // PartlyCloudy
            R.drawable.weather_n_04, // FullyCloud
            R.drawable.weather_n_09, // drizzle
            R.drawable.weather_n_10, // Showers
            R.drawable.weather_n_11, // Rain
            R.drawable.weather_n_49, // Frost
            R.drawable.weather_n_15, // Fog
        };

        public static HashMap<Key, Condition> DownloadWeatherIcons()
        {
            HashMap<Key, Condition> conditions = new HashMap<>();

            HashMap<Integer, Icon> wmoToOpenMeteoIcon = BuildWMOToOpenMeteoIcon();
            for(Map.Entry<Integer, Icon> entry : wmoToOpenMeteoIcon.entrySet())
            {
                int code = entry.getKey();
                Icon icon = entry.getValue();

                Condition nightCondition = new Condition();
                nightCondition.mResource = mNightIcons[icon.ordinal()];

                Condition dayCondition = new Condition();
                dayCondition.mResource = mDayIcons[icon.ordinal()];

                conditions.put(new Key(code, false), dayCondition);
                conditions.put(new Key(code, true ), nightCondition);
            }

            return conditions;
        };

        static HashMap<Integer, Icon> BuildWMOToOpenMeteoIcon()
        {
            HashMap<Integer, Icon> map = new HashMap<>();

            map.put( 0, Icon.Clear); // Sunny
            map.put( 1, Icon.Clear); // Mainly Sunny
            map.put( 2, Icon.PartlyCloudy); // Partly Cloudy
            map.put( 3, Icon.FullyCloud); // Cloudy
            map.put(45, Icon.Fog); // Foggy
            map.put(48, Icon.Fog); // Rime Fog
            map.put(51, Icon.Showers); // Light Drizzle
            map.put(53, Icon.Showers); // Drizzle
            map.put(55, Icon.Showers); // Heavy Drizzle
            map.put(56, Icon.Showers); // Light Freezing Drizzle
            map.put(57, Icon.Showers); // Freezing Drizzle
            map.put(61, Icon.Rain); // Light Rain
            map.put(63, Icon.Rain); // Rain
            map.put(65, Icon.Rain); // Heavy Rain
            map.put(66, Icon.Rain); // Light Freezing Rain
            map.put(67, Icon.Rain); // Freezing Rain
            map.put(71, Icon.Frost); // Light Snow
            map.put(73, Icon.Frost); // Snow
            map.put(75, Icon.Frost); // Heavy Snow
            map.put(77, Icon.Frost); // Snow Grains
            map.put(80, Icon.Showers); // Light Showers
            map.put(81, Icon.Showers); // Showers
            map.put(82, Icon.Showers); // Heavy Showers
            map.put(85, Icon.Frost); // Light Snow Showers
            map.put(86, Icon.Frost); // Snow Showers
            map.put(95, Icon.Thunder); // Thunderstorm
            map.put(96, Icon.Thunder); // Light Thunderstorms With Hail

            return map;
        }
    }
}
