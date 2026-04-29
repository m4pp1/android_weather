// abstraction to describe a location (not its forecast)
// also static accessors to maintain a list of them
package com.mappy.weather.util.location;

import android.content.Context;

import androidx.annotation.Keep;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.mappy.weather.common.Preferences;

import java.io.Serializable;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.UUID;

@Keep
public class LocationData implements Serializable
{
    public String mGUID;
    public String mName;
    public float mLat;
    public float mLon;

    public LocationData(String name, float lat, float lon, String guid)
    {
        mGUID = (guid != null) ? guid : UUID.randomUUID().toString();
        mName = name;
        mLat = lat;
        mLon = lon;
    }

    public String GetDescription()
    {
        return mName + " (" + GetLatLon() + ")";
    }

    public static String FormatLatLon(float lat, float lon)
    {
        return String.format("%.6f, %.6f", lat, lon);
    }

    public String GetLatLon()
    {
        return FormatLatLon(mLat, mLon);
    }

    static public LocationData Get(Context context, int widgetId)
    {
        Load(context);

        if (mMap.containsKey(widgetId))
        {
            String guid = mMap.get(widgetId);

            for(LocationData location : mLocations)
                if (location.mGUID.equals(guid))
                    return location;
        }

        return MountainView;
    }

    static public ArrayList<LocationData> GetMutableLocations(Context context)
    {
        Load(context);

        return mLocations;
    }

    static public void SaveLocations(Context context)
    {
        Save(context);
    }

    static public void Set(Context context, int widgetId, LocationData location)
    {
        Load(context);
        mMap.put(widgetId, location.mGUID);
        Save(context);
    }

    //
    //
    //

    static ArrayList<LocationData> mLocations = null;
    static HashMap<Integer, String> mMap = null;

    private final static LocationData MountainView = new LocationData("Mountain View", 37.42f, -122.08f, "INVALID");

    static void Load(Context context)
    {
        if (mMap == null || mLocations == null)
        {
            String locationsJson = Preferences.GetString(context, Preferences.KEY_LOCATIONS, "");
            mLocations = new Gson().fromJson(locationsJson, getLocationsType());
            if (mLocations == null)
            {
                mLocations = new ArrayList<>();
                mLocations.add(MountainView);
            }

            String mapJson = Preferences.GetString(context, Preferences.KEY_WIDGET_ID_TO_LOCATION_MAP, "");
            mMap = new Gson().fromJson(mapJson, getMapType());
            if (mMap == null)
            {
                mMap = new HashMap<>();
            }
        }
    }

    static void Save(Context context)
    {
        // possible abstraction fail, it would be nice if these two changes were atomic
        String locationsJson = new Gson().toJson(mLocations, getLocationsType());
        Preferences.SetString(context, Preferences.KEY_LOCATIONS, locationsJson);

        String mapJson = new Gson().toJson(mMap, getMapType());
        Preferences.SetString(context, Preferences.KEY_WIDGET_ID_TO_LOCATION_MAP, mapJson);
    }

    private static Type getLocationsType()
    {
        return new TypeToken<ArrayList<LocationData>>() {}.getType();
    }

    private static Type getMapType()
    {
        return new TypeToken<HashMap<Integer, String>>() {}.getType();
    }
}
