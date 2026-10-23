// *our* disk/memory representation of an individual one-hour forecast record
package com.mappy.weather.util.forecast;

import android.content.Context;
import android.graphics.Color;

import androidx.annotation.ColorInt;
import androidx.annotation.IdRes;
import androidx.annotation.Keep;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mappy.loglib.FLogger;
import com.mappy.weather.R;
import com.mappy.weather.common.Preferences;

import org.json.JSONException;

import java.io.Serializable;
import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

@Keep
public class Forecast implements Serializable
{
    private static final String TAG = "Weather.Forecast";

    private static final @ColorInt int DefaultBlue = Color.parseColor("#3F51B5");

    //
    // might ultimately want to group all the settings into a single key
    // and change this to implement Serializable, per Record
    //

    static public class ElementRange
    {
        public ElementRange(float min, float max, @ColorInt int colour)
        {
            mDefMin = mMin = min;
            mDefMax = mMax = max;
            mColour = colour;
            mVisible = true;
        }

        public ElementRange(float min, float max)
        {
            this(min, max, DefaultBlue);
        }

        public void ResetToDefaults()
        {
            mMin = mDefMin;
            mMax = mDefMax;
            // debatable, but we'll leave mVisible alone
        }

        public void PreferencesLoad(Context context, String name)
        {
            // if this Element was initialized with a range, allow Preferences to override it.
            // we have a 'reset ranges' option to
            mMin = Preferences.GetFloat(context, GetKeyMin(name), mMin);
            mMax = Preferences.GetFloat(context, GetKeyMax(name), mMax);
            mVisible = Preferences.GetBool(context, GetKeyEnabled(name), true);
        }
        public void PreferencesSave(Context context, String name)
        {
            // save whatever we have
            Preferences.SetFloat(context, GetKeyMin(name), mMin);
            Preferences.SetFloat(context, GetKeyMax(name), mMax);
            Preferences.SetBool(context, GetKeyEnabled(name), mVisible);
        }

        String GetKeyMin(String name) { return Preferences.KEY_ELEMENT_PREFIX + name + Preferences.KEY_ELEMENT_SUFFIX_MIN; }
        String GetKeyMax(String name) { return Preferences.KEY_ELEMENT_PREFIX + name + Preferences.KEY_ELEMENT_SUFFIX_MAX; }
        String GetKeyEnabled(String name) { return Preferences.KEY_ELEMENT_PREFIX + name + Preferences.KEY_ELEMENT_SUFFIX_ENABLED; }

        public float mMin, mMax;
        public @ColorInt int mColour;
        public boolean mVisible;
        float mDefMin, mDefMax;
    };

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
            mRange = null;
        }
        public Element(Type type, String name, String text, ElementRange range)
        {
            this(type, name, text);
            mRange = range;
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
        };
        public Type mType;
        public String mName;
        public String mText; // TODO: localise

        public ElementRange mRange;

        public void PreferencesLoad(Context context)
        {
            if (mRange != null)
                mRange.PreferencesLoad(context, mName);
        }
        public void PreferencesSave(Context context)
        {
            if (mRange != null)
                mRange.PreferencesSave(context, mName);
        }
    }

    static public ArrayList<Element> GetConfigElements()
    {
        ArrayList<Element> outElements = new ArrayList<>();
        for (Forecast.Element element : Forecast.Record.GetElements())
            if (element != Forecast.Record.ELEMENT_DATE &&
                    element != Forecast.Record.ELEMENT_CODE_AND_NIGHT)
                outElements.add(element);
        return outElements;
    }

    //
    // for binding elements to parts of a widget
    //

    public enum WidgetPart
    {
        Top,
        Bottom,
        MidProgress,
    };

    public enum WidgetPartType
    {
        Text,
        Progress,
    };

    static public class WidgetPartData
    {
        WidgetPartData(String key, WidgetPartType type, @IdRes int idWidgetRes, @IdRes int idPrefsRes)
        {
            mKey = key;
            mIdWidgetRes = idWidgetRes;
            mIdPrefsRes = idPrefsRes;
            mType = type;
        }

        public final String mKey;
        public final WidgetPartType mType;
        public final @IdRes int mIdWidgetRes;
        public final @IdRes int mIdPrefsRes;
    };
    static public Map<WidgetPart, WidgetPartData> mWidgetPartData = new HashMap<WidgetPart, WidgetPartData>()
    {{
        put(WidgetPart.Top, new WidgetPartData(Preferences.KEY_WIDGET_ELEMENT_TOP, WidgetPartType.Text, R.id.rep_top, R.id.widget_data_top));
        put(WidgetPart.Bottom, new WidgetPartData(Preferences.KEY_WIDGET_ELEMENT_BOT, WidgetPartType.Text, R.id.rep_bot, R.id.widget_data_bot));
        put(WidgetPart.MidProgress, new WidgetPartData(Preferences.KEY_WIDGET_ELEMENT_MID_PROGRESS, WidgetPartType.Progress, R.id.rep_fill_centre, R.id.widget_data_mid_progress));
    }};

    static String GetKeyForWidgetPart(WidgetPart part)
    {
        return mWidgetPartData.get(part).mKey;
    }

    static public WidgetPartType GetWidgetPartType(WidgetPart part)
    {
        return mWidgetPartData.get(part).mType;
    }

    //
    // bulk of data will be Record[] type
    // - it's not really helpful to group these by Day
    //

    @Keep
    public static class Record implements Serializable
    {
        private static final String TAG = "Weather.Forecast.Record";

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

        static public final float TempMin = 9.0f;
        static public final float TempMax = 20.0f;

        static final @ColorInt int COLOR_RAIN = DefaultBlue;
        static final @ColorInt int COLOR_TEMP = Color.CYAN;

        static public final Element ELEMENT_DATE = new Element(Element.Type.Date, "Date", "Time");
        static public final Element ELEMENT_RAIN_CHANCE = new Element(Element.Type.IntPercent, "RainChance", "Rain\n%", new ElementRange(0, 100, COLOR_RAIN));
        static public final Element ELEMENT_RAIN_MM = new Element(Element.Type.DoubleMM, "RainMM", "Rain\nmm", new ElementRange(0.0f, 0.5f, COLOR_RAIN));
        static public final Element ELEMENT_TEMP_ACTUAL = new Element(Element.Type.DoubleTemp, "TempActual", "Temp\n°C", new ElementRange(TempMin, TempMax, COLOR_TEMP)); // C/F localise elsewhere
        static public final Element ELEMENT_TEMP_FEELS_LIKE = new Element(Element.Type.DoubleTemp, "TempFeelsLike", "Feels\n°C", new ElementRange(TempMin, TempMax, COLOR_TEMP)); // low alpha YELLOW looks muddy, red is a bit much
        static public final Element ELEMENT_WIND_SPEED = new Element(Element.Type.DoubleSpeed, "WindSpeed", "Wind\nkm/h", new ElementRange(0, 20, Color.GRAY));
        static public final Element ELEMENT_CODE_AND_NIGHT = new Element(Element.Type.CodeAndNight, "CodeAndNight", "Code");
        static public final Element ELEMENT_CLOUD_COVER = new Element(Element.Type.IntPercent, "CloudCover", "Cloud\n%", new ElementRange(0, 100, Color.GRAY));

        static public final Element ELEMENT_MAX_POLLEN = new Element(Element.Type.DoublePollen, "MaxPollen", "Max\npollen", new ElementRange(0, 50));
        static public final Element ELEMENT_UV_INDEX = new Element(Element.Type.IntUVIndex, "UVIndex", "UV\nindex", new ElementRange(0, 11));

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

        static public void LoadElementRangesFromPreferences(Context context)
        {
            for(Element element : mElements)
                element.PreferencesLoad(context);
        }

        static public void SaveElementRangesToPreferences(Context context)
        {
            for(Element element : mElements)
                element.PreferencesSave(context);
        }

        static public Element[] GetElements()
        {
            return mElements;
        }

        static final String NO_ELEMENT = "None";

        static public Element GetElementForName(Context context, WidgetPart part)
        {
            String key = GetKeyForWidgetPart(part);
            if (key != null)
            {
                Element def = null;
                switch(part)
                {
                    case Top: def = ELEMENT_RAIN_CHANCE; break;
                    case Bottom: def = ELEMENT_TEMP_ACTUAL; break;
                    case MidProgress: def = ELEMENT_RAIN_MM; break;
                }

                if (def != null)
                {
                    String value = Preferences.GetString(context, key, def.mName);
                    if (!value.equals(NO_ELEMENT))
                        for (Element element : mElements)
                            if (element.mName.equals(value))
                                return element;
                }
            }
            return null;
        }

        static public boolean SetElementForName(Context context, WidgetPart part, Element newElement)
        {
            String key = GetKeyForWidgetPart(part);
            if (key == null)
                return false;

            Forecast.Element oldElement = Forecast.Record.GetElementForName(context, part);
            if (newElement == null)
                Preferences.SetString(context, key, Forecast.Record.NO_ELEMENT);
            else
                Preferences.SetString(context, key, newElement.mName);
            return newElement != oldElement; // convenient way of forcing widget update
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
        };

        public CodeAndNight GetElementCodeAndNight(Element element)
        {
            if (element == ELEMENT_CODE_AND_NIGHT)
                return new CodeAndNight(mWMOCode, !mIsDay);
            else
                throw new IllegalArgumentException();
        }
    }

    static public Calendar GetStartOfHour()
    {
        Calendar calendarNow = Calendar.getInstance();
        calendarNow.set(Calendar.MINUTE, 0);
        calendarNow.set(Calendar.SECOND, 0);
        calendarNow.set(Calendar.MILLISECOND, 0);
        return calendarNow;
    }

    static public Record GetSample()
    {
        Calendar dummyCalendar = GetStartOfHour();
        dummyCalendar.set(Calendar.HOUR, 14); // avoid using actual time, hopefully clarifies this isn't live data

        Record dummy = new Record();
        dummy.mDate = new Date(dummyCalendar.getTimeInMillis());
        dummy.mRainChance = 42;
        dummy.mRainMM = 0.3;
        dummy.mTempActual = 18;
        dummy.mTempFeelsLike = 16;
        dummy.mCloudCover = 25;
        dummy.mWindSpeed = 17;
        dummy.mWMOCode = 60;
        dummy.mIsDay = true;
        dummy.mMaxPollen = 4;
        dummy.mUVIndex = 2;
        return dummy;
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

        String FormatDouble(double d, boolean isTemperature, boolean isRainfall)
        {
            boolean isShort;
            if (mShortActivityData)
                isShort = (isRainfall == false);
            else
                isShort = isTemperature && UnitRemoveFractional();

            if (isShort)
                return Long.toString(Math.round(d));
            else
                return String.format("%.1f", d);
        }

        public String FormatRecordText(Context context, Record record, Element element)
        {
            switch(element.mType)
            {
                case Date:
                {
                    Date value = record.GetDate(element);
                    if (mShortActivityData && !mWidgetMode)
                    {
                        String hourSuffixText = context.getString(R.string.weather_short_data_hour_suffix);
                        return (mShortDateFormat.format(value) + hourSuffixText);
                    }
                    else
                        return (mQuiteShortDateFormat.format(value));
                }
                case IntPercent:
                {
                    int value = record.GetElementInt(element);
                    String text = Integer.toString(value);
                    if (mShortActivityData == false || mWidgetMode)
                        text += "%";
                    return (text);
                }
                case DoubleTemp:
                {
                    double value = record.GetElementDouble(element);
                    double localisedValue = LocaliseTemperature(value);
                    String suffix = mWidgetMode ? GetTemperatureSuffix() : "°";
                    return (FormatDouble(localisedValue, true, false) + suffix);
                }
                case DoubleSpeed:
                {
                    double value = record.GetElementDouble(element);
                    return (FormatDouble(value, false, false));
                }
                case DoubleMM:
                {
                    double value = record.GetElementDouble(element);
                    return ((value > 0) ? FormatDouble(value, false, true) : "-");
                }
                case DoublePollen:
                {
                    // https://weather.metoffice.gov.uk/warnings-and-advice/seasonal-advice/health-wellbeing/pollen/pollen-allergies
                    //   Hay fever symptoms usually appear when the pollen count, which is a measure of the number of
                    //   grains of pollen in one cubic metre of air, exceeds 50
                    double value = record.GetElementDouble(element);
                    return ((value >= 0) ? FormatDouble(value, false, false) : "-");
                }
                case IntUVIndex:
                {
                    // open-meto:
                    //   UV index considering clouds and clear sky. See ECMWF UV Index recommendation for more information
                    // wiki:
                    //   https://en.wikipedia.org/wiki/Ultraviolet_index#Index_usage
                    int value = record.GetElementInt(element);
                    return ((value >= 0) ? Integer.toString(value) : "-");
                }
                case CodeAndNight:
                {
                    // invalid: throw or something?
                    break;
                }
            }
            return "";
        }

        public float GetFullness(Record record, Element element)
        {
            float value;
            switch(element.mType)
            {
                case IntPercent:
                case IntUVIndex:
                    value = (float)record.GetElementInt(element);
                    break;
                case DoubleTemp:
                case DoubleSpeed:
                case DoubleMM:
                case DoublePollen:
                    value = (float)record.GetElementDouble(element);
                    break;
                default:
                    return 0;
            }

            float min = element.mRange.mMin;
            float max = element.mRange.mMax;
            return (value - min) / (max - min);
        }

        double LocaliseTemperature(double tempC)
        {
            if (mUnit == Preferences.Temperature_Fahrenheit)
                return (tempC * 9.0/5.0) + 32.0;
            else
                return tempC;
        }

        boolean UnitRemoveFractional()
        {
            return (mUnit == Preferences.Temperature_Fahrenheit) || mWidgetMode;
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
        public boolean mWidgetMode = false;

        static final SimpleDateFormat mQuiteShortDateFormat = new SimpleDateFormat("HH:mm");
        static final SimpleDateFormat mShortDateFormat = new SimpleDateFormat("HH");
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
