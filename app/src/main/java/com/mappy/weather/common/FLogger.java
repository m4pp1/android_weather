package com.mappy.weather.common;

import android.content.Context;
import android.util.Log;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

public class FLogger
{
    /*static class Instance
    {
        File mFile;
        BufferedWriter mWriter;

        Instance()
        {
            mFile = new File("log.txt");
            try
            {
                mWriter = new BufferedWriter(new FileWriter(mFile, true));
            }
            catch(IOException e)
            {
                e.printStackTrace();
            }
        }

        void Log(String text)
        {
            if (mWriter != null)
            {
                try
                {
                    mWriter.append(text);
                    mWriter.flush();
                }
                catch(IOException e)
                {
                    e.printStackTrace();
                }
            }

            Log.d("LOGGER", text);
        }
    };

    static Instance mInstance;

    static void Log(String text)
    {
        if (mInstance == null)
            mInstance = new Instance();

        mInstance.Log(text);
    }*/

    public interface LogHandler
    {
        void Receive(String message);
    }

    static File mCacheDir;
    static List<LogHandler> mHandlers = new ArrayList<>();

    public static void Init(Context context)
    {
        if (mCacheDir == null)
        {
            mCacheDir = context.getCacheDir();
            Log("LOGGER", "Starting session");
        }
    }

    public static void Register(LogHandler handler)
    {
        mHandlers.add(handler);
    }

    public static void Unregister(LogHandler handler)
    {
        mHandlers.remove(handler);
    }

    public static void Log(String tag, String text)
    {
        Calendar calendarNow = Calendar.getInstance();
        String line = calendarNow.getTime().toString() + " " + tag + ": " + text;

        if (mCacheDir != null)
        {
            File logFile = new File(mCacheDir, "log.txt");
            try
            {
                if (!logFile.exists())
                {
                    logFile.createNewFile();
                }

                //BufferedWriter for performance, true to set append to file flag
                BufferedWriter buf = new BufferedWriter(new FileWriter(logFile, true));
                buf.append(line);
                buf.newLine();
                buf.close();
            }
            catch (IOException e)
            {
                e.printStackTrace();
            }
        }

        for(LogHandler handler : mHandlers)
            handler.Receive(line);

        Log.d(tag, text);
    }
}
