// *our* disk/memory representation of an individual one-hour forecast record
package com.mappy.weather.util.forecast;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import org.json.JSONException;

import java.io.Serializable;
import java.lang.reflect.Type;
import java.util.Calendar;
import java.util.Date;

public class Record implements Serializable
{
    private static final String TAG = "Weather.Forecast.Record";

    // when adding new fields, just make sure they are initialized (eg. int mCloudCover=100)
    // and gson should still be able to load them
    public Date   mDate;
    public int    mRainChance;
    public double mRainMM;
    public double mTempActual;
    public double mTempFeelsLike;
    public double mWindSpeed;
    public int    mWMOCode;
    public int    mCloudCover;

    private static Type getCacheType()
    {
        return new TypeToken<Cache>() {}.getType();
    }

    private static class Cache implements Serializable
    {
        public Record[] mRecords;
    };

    public static Record[] ReadArrayFromString(String jsonString)
    {
        Cache array = new Gson().fromJson(jsonString, getCacheType());
        return array.mRecords;
    }

    public static String WriteArrayToString(Record[] records) throws JSONException
    {
        Cache cache = new Cache();
        cache.mRecords = records;

        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        String cacheJson = gson.toJson(cache, getCacheType());
        //throw new JSONException("toys out of pram");
        return cacheJson;
    }

    public boolean IsDay()
    {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(mDate.getTime());
        int hour = calendar.get(Calendar.HOUR_OF_DAY);
        return (hour >= 8 && hour < 20);
    }
}
