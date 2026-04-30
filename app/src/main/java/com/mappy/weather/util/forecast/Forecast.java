// *our* disk/memory representation of an individual one-hour forecast record
package com.mappy.weather.util.forecast;

import android.content.Context;

import androidx.annotation.Keep;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mappy.loglib.FLogger;
import com.mappy.weather.common.Preferences;

import org.json.JSONException;

import java.io.Serializable;
import java.lang.reflect.Type;
import java.util.Date;

@Keep
public class Forecast implements Serializable
{
    private static final String TAG = "Weather.Forecast";

    //
    // bulk of data will be Record[] type
    // - it's not really helpful to group these by Day
    //

    @Keep
    public static class Record implements Serializable
    {
        private static final String TAG = "Weather.Forecast.Record";

        //
        // element interface, until we deal with reflection and pairing { mWMOCode, mIsDay }
        //

        static public class Element
        {
            public Element(Type type, String name, String text)
            {
                mType = type;
                mName = name;
                mText = text;
            }

            public enum Type
            {
                Date,
                IntPercent,
                DoubleTemp,
                DoubleSpeed,
                DoubleMM,
                CodeAndNight,
                DoublePollen,
                IntUVIndex,
            }

            ;
            public Type mType;
            public String mName;
            public String mText; // TODO: localise
        }

        //
        // data
        // when adding new fields, just make sure they are initialized (eg. int mCloudCover=100)
        // and gson should still be able to load them
        //

        public Date mDate;
        public int mRainChance;
        public double mRainMM;
        public double mTempActual;
        public double mTempFeelsLike;
        public double mWindSpeed;
        public int mWMOCode;
        public int mCloudCover;
        public boolean mIsDay;
        public double mMaxPollen = -1;
        public int mUVIndex = -1;

        static public final Element ELEMENT_DATE = new Element(Element.Type.Date, "Date", "Time");
        static public final Element ELEMENT_RAIN_CHANCE = new Element(Element.Type.IntPercent, "RainChance", "Rain\n%");
        static public final Element ELEMENT_RAIN_MM = new Element(Element.Type.DoubleMM, "RainMM", "Rain\nmm");
        static public final Element ELEMENT_TEMP_ACTUAL = new Element(Element.Type.DoubleTemp, "TempActual", "Temp\n°C"); // C/F localise elsewhere
        static public final Element ELEMENT_TEMP_FEELS_LIKE = new Element(Element.Type.DoubleTemp, "TempFeelsLike", "Feels\n°C");
        static public final Element ELEMENT_WIND_SPEED = new Element(Element.Type.DoubleSpeed, "WindSpeed", "Wind\nkm/h");
        static public final Element ELEMENT_CODE_AND_NIGHT = new Element(Element.Type.CodeAndNight, "CodeAndNight", "Code");
        static public final Element ELEMENT_CLOUD_COVER = new Element(Element.Type.IntPercent, "CloudCover", "Cloud\n%");

        static public final Element ELEMENT_MAX_POLLEN = new Element(Element.Type.DoublePollen, "MaxPollen", "Max\npollen");
        static public final Element ELEMENT_UV_INDEX = new Element(Element.Type.IntUVIndex, "UVIndex", "UV\nindex");

        // order here is as we will see columns in ui
        static final Element[] mElements = new Element[]
                {
                        ELEMENT_DATE,
                        ELEMENT_RAIN_CHANCE,
                        ELEMENT_RAIN_MM,
                        ELEMENT_CODE_AND_NIGHT,
                        ELEMENT_TEMP_ACTUAL,
                        ELEMENT_TEMP_FEELS_LIKE,
                        ELEMENT_WIND_SPEED,
                        ELEMENT_CLOUD_COVER,
                        ELEMENT_MAX_POLLEN,
                        ELEMENT_UV_INDEX,
                };

        static public Element[] GetElements()
        {
            return mElements;
        }

        public Date GetDate(Element element)
        {
            if (element == ELEMENT_DATE)
                return mDate;
            else
                throw new IllegalArgumentException();
        }

        public int GetElementInt(Element element)
        {
            if (element == ELEMENT_RAIN_CHANCE)
                return mRainChance;
            else if (element == ELEMENT_CLOUD_COVER)
                return mCloudCover;
            else if (element == ELEMENT_UV_INDEX)
                return mUVIndex;
            else
                throw new IllegalArgumentException();
        }

        public double GetElementDouble(Element element)
        {
            if (element == ELEMENT_RAIN_MM)
                return mRainMM;
            else if (element == ELEMENT_TEMP_ACTUAL)
                return mTempActual;
            else if (element == ELEMENT_TEMP_FEELS_LIKE)
                return mTempFeelsLike;
            else if (element == ELEMENT_WIND_SPEED)
                return mWindSpeed;
            else if (element ==  ELEMENT_MAX_POLLEN)
                return mMaxPollen;
            else
                throw new IllegalArgumentException();
        }

        public static class CodeAndNight
        {
            public CodeAndNight(int wmoCode, boolean isNight)
            {
                mWMOCode = wmoCode;
                mIsNight = isNight;
            }

            public int mWMOCode;
            public boolean mIsNight;
        }

        ;

        public CodeAndNight GetElementCodeAndNight(Element element)
        {
            if (element == ELEMENT_CODE_AND_NIGHT)
                return new CodeAndNight(mWMOCode, !mIsDay);
            else
                throw new IllegalArgumentException();
        }
    }

    //
    // per-Day data type
    //

    @Keep
    public static class Day implements Serializable
    {
        public Date mDate;
        public Date mSunrise;
        public Date mSunset;
    }

    //
    // members
    //

    public Record[] mRecords;
    public Day[] mDays;

    //
    // this needs dumping anywhere common, here will do
    //

    public static class FormattingData
    {
        public FormattingData(Context context)
        {
            mUnit = Preferences.GetInt(context, Preferences.KEY_TEMPERATURE_UNIT, Preferences.DefaultTemperatureUnit);
            mShortActivityData = Preferences.GetBool(context, Preferences.KEY_SHORT_ACTIVITY_DATA, Preferences.DefaultShortActivityData);
        }

        public double LocaliseTemperature(double tempC)
        {
            if (mUnit == Preferences.Temperature_Fahrenheit)
                return (tempC * 9.0/5.0) + 32.0;
            else
                return tempC;
        }

        public boolean UnitRemoveFractional()
        {
            return mUnit == Preferences.Temperature_Fahrenheit;
        }

        public String GetTemperatureSuffix()
        {
            if (mUnit == Preferences.Temperature_Fahrenheit)
                return "F";
            else
                return "C";
        }

        private final int mUnit;
        public boolean mShortActivityData;
    }

    //
    // serialization to array
    //

    private static Type getCacheType()
    {
        return new TypeToken<Forecast>() {}.getType();
    }

    public static Forecast ReadArrayFromString(String jsonString)
    {
        try
        {
            Forecast forecast = new Gson().fromJson(jsonString, getCacheType());
            return forecast;
        }
        catch (Exception e)
        {
            FLogger.Log(TAG, "Exception decoding json: " + e);
            return null;
        }
    }

    public static String WriteArrayToString(Forecast forecast) throws JSONException
    {
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        String cacheJson = gson.toJson(forecast, getCacheType());
        //throw new JSONException("toys out of pram");
        return cacheJson;
    }
}
