package com.mappy.weather.common;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import com.mappy.loglib.FLogger;

public class Download
{
    private static final String TAG = "Common.Download";

    static public class Header
    {
        String key;
        String value;
    }

    static public String Download(String path, Header[] headers)
    {
        try
        {
            URL url = new URL(path);
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();

            if (headers != null)
            {
                for(Header header : headers)
                {
                    connection.setRequestProperty(header.key, header.value);
                }
            }

            InputStream stream = connection.getInputStream();
            InputStreamReader streamReader = new InputStreamReader(stream, StandardCharsets.UTF_8);
            BufferedReader bufferedReader = new BufferedReader(streamReader);

            StringBuilder builder = new StringBuilder();
            char[] buffer = new char[1024];
            for (int numRead = 0; (numRead = bufferedReader.read(buffer, 0, buffer.length)) > 0; )
                builder.append(buffer, 0, numRead);

            String result = builder.toString();
            stream.close();

            return result;
        }
        catch(Exception e)
        {
            FLogger.Log(TAG, "Download() failed: " + e.getMessage());
        }

        return null;
    }
}
