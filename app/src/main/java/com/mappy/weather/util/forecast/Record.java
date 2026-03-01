// *our* disk/memory representation of an individual one-hour forecast record
package com.mappy.weather.util.forecast;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;

public class Record
{
    private static final String TAG = "Weather.Forecast.Record";

    public Date mDate;
    public int mRainChance;
    public double mRainMM;
    public double mTempActual;
    public double mTempFeelsLike;
    public double mWindSpeed;
    public int mWMOCode;

    // very deliberately don't handle exceptions here
    public static Record[] ReadArray(JSONArray jsonArray) throws JSONException
    {
        int numRecords = jsonArray.length();
        Record[] records = new Record[numRecords];

        for(int i = 0; i < numRecords; ++i)
        {
            JSONObject object = jsonArray.getJSONObject(i); // throws
            Record record = new Record();
            if (record.Read(object))
                records[i] = record;
        }

        return records;
    }

    public static void WriteArray(Record[] records, JSONArray jsonArray)
    {
        for(Record record : records)
        {
            JSONObject jsonRecord = new JSONObject();
            record.Write(jsonRecord);

            jsonArray.put(jsonRecord);
        }
    }

    public boolean IsDay()
    {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(mDate.getTime());
        int hour = calendar.get(Calendar.HOUR_OF_DAY);
        return (hour >= 8 && hour < 20);
    }

    private boolean Read(JSONObject jsonObject)
    {
        try
        {
            String time = jsonObject.getString("time");
            mDate = GetDateFormat().parse(time);

            mRainChance     = jsonObject.getInt("rainChance");
            mRainMM         = jsonObject.getDouble("rainMM");
            mTempActual     = jsonObject.getDouble("tempActual");
            mTempFeelsLike  = jsonObject.getDouble("tempFeelsLike");
            mWindSpeed      = jsonObject.getDouble("windSpeed");
            mWMOCode        = jsonObject.getInt("wmoCode");

            return true;
        }
        catch (Exception e)
        {
            Log.d(TAG, "Read: " + e);
        }

        return false;
    }

    private void Write(JSONObject jsonObject)
    {
        try
        {
            Date date = new Date();
            date.setTime(mDate.getTime());

            String time = GetDateFormat().format(date);

            jsonObject.put("time", time);
            jsonObject.put("rainChance",    mRainChance);
            jsonObject.put("rainMM",        mRainMM);
            jsonObject.put("tempActual",    mTempActual);
            jsonObject.put("tempFeelsLike", mTempFeelsLike);
            jsonObject.put("windSpeed",     mWindSpeed);
            jsonObject.put("wmoCode",       mWMOCode);
        }
        catch (JSONException e)
        {
            Log.d(TAG, "Write: " + e);
        }
    }

    private SimpleDateFormat GetDateFormat()
    {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm");
    }
}
