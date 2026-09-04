// (currently) OpenMeteo query logic
package com.mappy.weather.util.forecast;

import static android.content.Context.POWER_SERVICE;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.PowerManager;

import com.mappy.loglib.FLogger;
import com.mappy.weather.common.Preferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;

// not externally visible, used by Cache
class Query
{
    private static final String TAG = "Weather.Forecast.Query";

    //
    // public interface
    //

    // download the forecast to a temporary file, we'll do this on the worker thread
    static public Forecast DownloadForecast(Context context, float lat, float lon)
    {
        int numDays = Preferences.GetInt(context, Preferences.KEY_NUM_DAYS, Preferences.DefaultNumDays);
        numDays++; // add an extra day to straddle midnight

        Forecast forecast = new Forecast();
        if (!FillDailyForecast(context, lat, lon, numDays, forecast))
            return null;

        forecast.mRecords = BuildHourlyForecastRecords(context, lat, lon, numDays);
        if (forecast.mRecords == null)
            return null;

        MergeHourlyAirQualityForecastRecords(context, lat, lon, numDays, forecast.mRecords);

        return forecast;
    }

    //
    //
    //

    static final String MainUrlPath = "https://api.open-meteo.com/v1/forecast";

    //
    // private interface: daily
    //

    static boolean FillDailyForecast(Context context, float lat, float lon, int numDays, Forecast forecast)
    {
        String params = BuildDailyQueryParams(lat, lon, numDays);
        String jsonString = DownloadForecastToString(context, MainUrlPath, params);

        if (jsonString != null)
        {
            try
            {
                JSONObject root = new JSONObject(jsonString);
                JSONObject daily = root.getJSONObject("daily");
                if (daily != null)
                {
                    JSONArray timeArray = daily.getJSONArray("time");
                    JSONArray sunriseArray = daily.getJSONArray("sunrise");
                    JSONArray sunsetArray = daily.getJSONArray("sunset");

                    if (timeArray.length() == sunriseArray.length() && timeArray.length() == sunsetArray.length())
                    {
                        int numRecords = timeArray.length();
                        forecast.mDays = new Forecast.Day[numRecords];

                        for (int i = 0; i < numRecords; ++i)
                        {
                            Forecast.Day day = new Forecast.Day();

                            day.mDate = SimplerTimeStringToDate(timeArray.getString(i));
                            day.mSunrise = TimeStringToDate(sunriseArray.getString(i));
                            day.mSunset = TimeStringToDate(sunsetArray.getString(i));

                            forecast.mDays[i] = day;
                        }

                        return true;
                    }
                }
            }
            catch (Exception e)
            {
                FLogger.Log(TAG, "FillDailyForecast: " + e);
            }
        }

        return false;
    }

    static String BuildDailyQueryParams(float lat, float lon, int numDays)
    {
        //https://api.open-meteo.com/v1/forecast?latitude=52.52&longitude=13.41&daily=sunrise,sunset&past_days=0&forecast_days=7

        String params = "";
        params += "latitude=" + Float.toString(lat);
        params += "&longitude=" + Float.toString(lon);
        params += "&forecast_days=" + Integer.toString(numDays);
        params += "&daily=" + "sunrise,sunset";

        return params;
    }

    static Date SimplerTimeStringToDate(String time)
    {
        Date date = null;

        try
        {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd");
            date = format.parse(time);
        }
        catch(Exception e)
        {
            e.printStackTrace();
        }

        return date;
    }

    //
    // private interface: hourly weather
    //

    static Forecast.Record[] BuildHourlyForecastRecords(Context context, float lat, float lon, int numDays)
    {
        String params = BuildHourlyQueryParams(lat, lon, numDays);
        String json = DownloadForecastToString(context, MainUrlPath, params);

        if (json != null)
            return BuildForecastRecordsFromJson(json);
        else
            return null;
    }

    // OpenMeteo statistics

    static final boolean IsDayFromForecast = true;

    enum Stat
    {
        Time,
        TempActual,
        TempFeelsLike,
        RainMM,
        RainChance,
        WindSpeed,
        WMOCode,
        CloudCover,
        IsDay,

        Num
    };
    static String[] StatName =
    {
        "time",                      // Time. ISO8601
        "temperature_2m",            // TempActual
        "apparent_temperature",      // TempFeelsLike
        "rain",                      // RainMM
        "precipitation_probability", // RainChance (0..100)
        "wind_speed_10m",            // WindSpeed
        "weather_code",              // WMOCode. See bottom of https://open-meteo.com/en/docs
        "cloud_cover",               // CloudCover
        "is_day",                    // IsDay (docs only list this as working on current, but seems ok)
    };

    static String BuildHourlyQueryParams(float latitude, float longitude, int numDays)
    {
        String params = "";
        params += "latitude=" + Float.toString(latitude);
        params += "&longitude=" + Float.toString(longitude);
        params += "&forecast_days=" + Integer.toString(numDays);
        for(int statIndex = 0; statIndex < Stat.Num.ordinal(); ++statIndex)
            if (statIndex != 0) // time is returned regardless
            {
                params += "&hourly="; // it accepts a comma-separated list, but it's simpler to format if we repeat hourly=
                params += StatName[statIndex];
            }

        return params;
    }

    static final boolean mNeedsWakeLock = true;
    static final boolean mDebugDownload = false;
    static String DownloadForecastToString(Context context, String urlPath, String params)
    {
        FLogger.Log(TAG, "- Downloading " + urlPath + "?" + params);

        String result = null;

        // just wrap a wakelock around the download, potentially we can wrap the whole process
        // but this seems to break quite easily (ConnectException, SocketTimeoutException) without wakelocks
        // TODO: potentially we could make this optional, but i hope it should be quick, esp with other timeouts
        PowerManager.WakeLock wakeLock = null;
        if (mNeedsWakeLock)
        {
            if (mDebugDownload) FLogger.Log(TAG, "-- Taking wakelock");

            PowerManager powerManager = (PowerManager)context.getSystemService(POWER_SERVICE);
            wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                    "Forecast::Wakelock");
            wakeLock.acquire(30 * 1000);
        }

        WifiManager wm = (WifiManager)context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        WifiManager.WifiLock wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL , "Forecast::WifiLock");
        wifiLock.acquire();

        try
        {
            if (mDebugDownload) FLogger.Log(TAG, "-- new URL");

            URL url = new URL(urlPath);

            if (mDebugDownload) FLogger.Log(TAG, "-- openConnection");
            HttpURLConnection connection = (HttpURLConnection)url.openConnection();
            connection.setConnectTimeout(15 * 1000);
            connection.setReadTimeout(15 * 1000);

            if (mDebugDownload) FLogger.Log(TAG, "-- POST");
            byte[] out = params.getBytes(StandardCharsets.UTF_8);
            int length = out.length;

            connection.setDoOutput(true);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-type", "application/x-www-form-urlencoded; charset=UTF-8");
            connection.setRequestProperty("Content-Length", String.valueOf(length));
            OutputStream outputStream = connection.getOutputStream();
            outputStream.write(out);
            outputStream.close();

            InputStream errorStream = connection.getErrorStream();
            InputStream inputStream = (errorStream != null) ? errorStream : connection.getInputStream();

            if (mDebugDownload) FLogger.Log(TAG, "-- create readers");
            InputStreamReader inputStreamReader = new InputStreamReader(inputStream, StandardCharsets.UTF_8);

            StringBuilder builder = new StringBuilder();
            char[] buffer = new char[1024];
            for(int numRead = 0; (numRead = inputStreamReader.read(buffer, 0, buffer.length)) > 0; )
                builder.append(buffer, 0, numRead);

            if (mDebugDownload) FLogger.Log(TAG, "-- close");
            inputStream.close();

            String output = builder.toString();
            if (errorStream != null)
            {
                FLogger.Log(TAG, "-- DownloadForecastToString error: " + output);
            }
            else
            {
                if (mDebugDownload) FLogger.Log(TAG, "-- toString");
                result = output;
            }
        }
        catch(Exception e)
        {
            FLogger.Log(TAG, "-- DownloadForecastToString exception: " + e);
        }

        if (mNeedsWakeLock)
        {
            if (wakeLock.isHeld())
            {
                if (mDebugDownload) FLogger.Log(TAG, "-- release");
                wakeLock.release();
            }
            else
            {
                FLogger.Log(TAG, "-- wakelock was already released - likely timed out");
            }
        }

        if (wifiLock.isHeld())
            wifiLock.release();

        return result;
    }

    // convert open-meteo forecast json into our neutral Record[] format
    static Forecast.Record[] BuildForecastRecordsFromJson(String jsonString)
    {
        try
        {
            if (jsonString == null)
            {
                // happens if DownloadForecast() fails
                // simpler to catch this early
                // afaics root and hourly are non-null in this case, and array becomes null
                FLogger.Log(TAG, "BuildRecords: null string");
                return null;
            }

            JSONObject root = new JSONObject(jsonString);
            JSONObject hourly = root.getJSONObject("hourly");
            if (hourly != null)
            {
                // build stats[Stat.Num], each array element holds all the samples for that state,
                // eg. stat[RainMM] is an array holding the rain value for each sample
                JSONArray[] stats = new JSONArray[Stat.Num.ordinal()];
                boolean ok = false;
                int numRecords = 0;
                for(int statIndex = 0; statIndex < Stat.Num.ordinal(); ++statIndex)
                {
                    String statName = StatName[statIndex];
                    JSONArray array = hourly.getJSONArray(statName);

                    if (array == null)
                    {
                        FLogger.Log(TAG, "BuildRecords: empty array at " + statIndex);
                    }
                    else if (statIndex == 0)
                    {
                        ok = true;
                        numRecords = array.length();
                    }
                    else if (array.length() != numRecords)
                    {
                        FLogger.Log(TAG, "BuildRecords: array length discrepancy at " + statIndex);
                        ok = false;
                    }

                    stats[statIndex] = array;
                }

                if (ok)
                {
                    // convert those arrays into Record[] data
                    JSONArray time          = stats[Stat.Time.ordinal()];
                    JSONArray temp          = stats[Stat.TempActual.ordinal()];
                    JSONArray tempFeelsLike = stats[Stat.TempFeelsLike.ordinal()];
                    JSONArray rainChance    = stats[Stat.RainChance.ordinal()];
                    JSONArray rainMM        = stats[Stat.RainMM.ordinal()];
                    JSONArray windSpeed     = stats[Stat.WindSpeed.ordinal()];
                    JSONArray code          = stats[Stat.WMOCode.ordinal()];
                    JSONArray cloudCover    = stats[Stat.CloudCover.ordinal()];
                    JSONArray isDay         = stats[Stat.IsDay.ordinal()];

                    Forecast.Record[] records = new Forecast.Record[numRecords];
                    for(int recordIndex = 0; recordIndex < numRecords; ++recordIndex)
                    {
                        Forecast.Record record = new Forecast.Record();
                        String timeString = time.getString(recordIndex);

                        record.mDate         = TimeStringToDate(timeString);
                        record.mTempActual   = temp.getDouble(recordIndex);
                        record.mTempFeelsLike= tempFeelsLike.getDouble(recordIndex);
                        record.mRainChance   = (rainChance.isNull(recordIndex) ? 0 : rainChance.getInt(recordIndex));
                        record.mRainMM       = rainMM.getDouble(recordIndex);
                        record.mWindSpeed    = windSpeed.getDouble(recordIndex);
                        record.mWMOCode      = code.getInt(recordIndex);
                        record.mCloudCover   = cloudCover.getInt(recordIndex);

                        if (IsDayFromForecast)
                            record.mIsDay = (isDay.getInt(recordIndex) == 1);
                        else
                        {
                            Calendar calendar = Calendar.getInstance();
                            calendar.setTimeInMillis(record.mDate.getTime());
                            int hour = calendar.get(Calendar.HOUR_OF_DAY);
                            record.mIsDay = (hour >= 8 && hour < 20);
                        }

                        records[recordIndex] = record;
                    }

                    return records;
                }
                else
                    FLogger.Log(TAG, "BuildRecords: !ok");
            }
            else
                FLogger.Log(TAG, "BuildRecords: no hourly data");
        }
        catch(/*JSON*/Exception e)
        {
            FLogger.Log(TAG, "BuildRecords: " + e);
        }

        return null;
    }

    static Date TimeStringToDate(String time)
    {
        String isoTime = time;
        isoTime = isoTime.replace('T', ' ');

        Date date = null;

        try
        {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm");
            date = format.parse(isoTime);
        }
        catch(Exception e)
        {
            e.printStackTrace();
        }

        return date;
    }

    //
    // private interface: hourly air quality
    //

    static final String AirQualityUrlPath = "https://air-quality-api.open-meteo.com/v1/air-quality";

    static void MergeHourlyAirQualityForecastRecords(Context context, float lat, float lon, int numDays, Forecast.Record[] records)
    {
        final int MaxAirQualityQueryDays = 7; // api calls will error if you exceed this, and then you get NO DATA
        String params = BuildHourlyAirQualityQueryParams(lat, lon, Math.min(numDays, MaxAirQualityQueryDays));
        String json = DownloadForecastToString(context, AirQualityUrlPath, params);

        if (json != null)
            MergeAirQualityToRecordsFromJson(json, records);
    }

    static final String[] mPollenTypes = {
        "alder_pollen", "birch_pollen", "grass_pollen", "mugwort_pollen", "olive_pollen", "ragweed_pollen"
    };

    static String BuildHourlyAirQualityQueryParams(float latitude, float longitude, int numDays)
    {
        String params = "";
        params += "latitude=" + Float.toString(latitude);
        params += "&longitude=" + Float.toString(longitude);
        params += "&forecast_days=" + Integer.toString(numDays);
        params += "&hourly=";
        for(String type : mPollenTypes)
            params += type + ","; // api is currently tolerant of trailing ,
        params += "uv_index";
        return params;
    }

    static void MergeAirQualityToRecordsFromJson(String jsonString, Forecast.Record[] records)
    {
        try
        {
            JSONObject root = new JSONObject(jsonString);
            JSONObject hourly = root.getJSONObject("hourly");
            if (hourly != null)
            {
                JSONArray timeArray = hourly.getJSONArray("time");

                JSONArray[] pollenArrays = new JSONArray[mPollenTypes.length];
                boolean valid = true;
                for(int i = 0; i < mPollenTypes.length; ++i)
                {
                    JSONArray array = hourly.getJSONArray(mPollenTypes[i]);
                    if (array == null)
                        valid = false;
                    else if (array.length() != timeArray.length())
                        valid = false;
                    else
                        pollenArrays[i] = array;
                }

                JSONArray uvIndexArray = hourly.getJSONArray("uv_index");
                if (uvIndexArray.length() != timeArray.length())
                    valid = false;

                if (valid)
                {
                    // foreach entry
                    for(int r = 0; r < timeArray.length(); ++r)
                    {
                        // find a matching Record
                        Date date = TimeStringToDate(timeArray.getString(r));
                        for(Forecast.Record record : records)
                        {
                            if (record.mDate.equals(date))
                            {
                                // populate pollen data (note .mMaxPollen is initialized in Record, so we Max against that value)
                                // birch pollen seemed to be what peaked most
                                // in the absence of any specialist knowledge, we'll max() these
                                for (JSONArray pollenArray : pollenArrays)
                                {
                                    double val = pollenArray.optDouble(r);
                                    if (Double.isNaN(val))
                                        ; // air quality data forecast doesn't go very ahead
                                    else
                                        record.mMaxPollen = Math.max(record.mMaxPollen, val);
                                }

                                // uv_index
                                int uvIndex = uvIndexArray.optInt(r, -1);
                                if (uvIndex > -1)
                                    record.mUVIndex = uvIndex;
                            }
                        }
                    }
                }
            }
        }
        catch(Exception e)
        {
            FLogger.Log(TAG, "BuildAirRecords: " + e);
        }
    }
}
