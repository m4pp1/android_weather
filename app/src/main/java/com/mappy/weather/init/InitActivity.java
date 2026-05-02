// bootstrap/launcher activity
package com.mappy.weather.init;

import android.Manifest;
import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import com.mappy.weather.common.Resurrector;
import com.mappy.weather.widget.WeatherWidget; // bad
import com.mappy.weather.common.PermissionsRequiringActivity;

// thanks: https://developer.android.com/develop/ui/views/appwidgets/configuration#java
public class InitActivity
    extends PermissionsRequiringActivity
    implements PermissionsRequiringActivity.Callback
{
    private static final String TAG = "ConfigureActivity";

    private int mWidgetId;

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);

        //setContentView(R.layout.calendar_widget_config);

        FetchWidgetId();
        SetDefaultResult();

        String[] configurePermissions =
        {
            //Manifest.permission.READ_CALENDAR,
            Manifest.permission.INTERNET,
        };
        StartRequestingPermissions(configurePermissions, this);
    }

    private void FetchWidgetId()
    {
        Intent intent = getIntent();
        Bundle extras = intent.getExtras();
        mWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
        if (extras != null)
        {
            mWidgetId = extras.getInt(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID);
        }
    }

    private void SetDefaultResult()
    {
        Intent intent = new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, mWidgetId);
        setResult(Activity.RESULT_CANCELED, intent);
    }

    // PermissionsRequiringActivity.Callback
    public void OnResult(String[] permissions, boolean success)
    {
        // probably you would normally want this true,
        // but i'm fine keeping the widget if permissions fail
        // as we handle this
        final boolean cancelOnNoPermissions = false;

        if (cancelOnNoPermissions && success == false)
        {
            // do nothing
            // the result set in SetDefaultResult() will remain
        }
        else
        {
            UpdateWidget();
            Succeed();
        }

        finish();
    }

    private void UpdateWidget()
    {
        if (mWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID)
        {
            // launched via Activity
            // - from the user launching the app (either manually from the launcher,
            //   or via the debugger - a launcher activity is set is set in the manifest).
            // - previous comment said:
            //   first run, when activity is launched, but user hasn't created a widget
            // ideally
            // - it would be good to launch weather.activity.Configure
            //   with a zero widget id and hope everything behaves and doesn't
            //   cause any confusing hash behaviour in that case
            // for now
            // - from a debugger launch its desirable to do what the previous activity
            //   (CalendarActivity) used to do: force a repaint of all widgets
            //   as otherwise they show garbage
            Resurrector.ResurrectWidgets(this);

            return;
        }

        // (we have a handle, so..) launched from widget configure
        // deviate from the sample
        Context context = getApplicationContext();
        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);

        AppWidgetProviderInfo info = appWidgetManager.getAppWidgetInfo(mWidgetId);
        if (info.initialLayout == WeatherWidget.Layout)
            WeatherWidget.updateAppWidget(context, appWidgetManager, mWidgetId, false);
        else
            Log.d(TAG, "unrecognised layout type");
    }

    private void Succeed()
    {
        Intent resultValue = new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, mWidgetId);
        setResult(RESULT_OK, resultValue);
    }
}
