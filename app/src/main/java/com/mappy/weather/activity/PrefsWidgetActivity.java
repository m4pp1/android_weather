package com.mappy.weather.activity;

import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.IdRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.mappy.weather.R;
import com.mappy.weather.common.Preferences;
import com.mappy.weather.util.forecast.Forecast;
import com.mappy.weather.widget.WeatherWidget;

import java.util.ArrayList;

public class PrefsWidgetActivity extends AppCompatActivity
{
    public static final String EXTRA_WIDGET_ID = "widgetId";

    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);
        mWidgetId = getIntent().getIntExtra(EXTRA_WIDGET_ID, -1); // TODO: fix unused on live data read or settings write

        setContentView(R.layout.preferences_widget);

        Toolbar toolbar = findViewById(R.id.weather_toolbar);
        toolbar.setTitle(R.string.prefs_heading_widget);
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        mValidElements = Forecast.GetConfigElements();
    }

    // to be brutally honest, the setup order in here is very odd
    @Override
    protected void onResume()
    {
        super.onResume();

        // create the parts, associating each with resource ids we'll use later
        // mPartPreviews[].mElement will be fetched from Preferences as part of this initialization
        mPartPreviews.add(new PartPreview(this, Forecast.WidgetPart.Top, R.id.widget_data_top, R.id.rep_top, PartPreview.Type.Text));
        mPartPreviews.add(new PartPreview(this, Forecast.WidgetPart.Bottom, R.id.widget_data_bot, R.id.rep_bot, PartPreview.Type.Text));
        mPartPreviews.add(new PartPreview(this, Forecast.WidgetPart.MidProgress, R.id.widget_data_mid_progress, R.id.rep_fill_centre, PartPreview.Type.Progress));

        // set mPartPreviews[].mInitialSelection from mPartPreviews[].mElement
        ArrayList<String> elementNames = new ArrayList<>();
        elementNames.add(Forecast.Record.NO_ELEMENT);
        int outIndex = 1;
        for (Forecast.Element element : mValidElements)
        {
            for (PartPreview preview : mPartPreviews)
                if (preview.mElement == element)
                    preview.mInitialSelection = outIndex;

            elementNames.add(element.mName);
            outIndex++;
        }

        // generic adapter (which will therefore be unable to tell which was changed)
        ArrayAdapter<String> spinnerAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, elementNames);
        AdapterView.OnItemSelectedListener anySpinnerListener = new AdapterView.OnItemSelectedListener()
        {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id)
            {
                UpdateWeatherSpinners();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent)
            {
            }
        };

        // setup each part
        for(PartPreview preview : mPartPreviews)
        {
            preview.FindResources(this);

            preview.mSpinner.setAdapter(spinnerAdapter);
            if (preview.mInitialSelection != -1)
                preview.mSpinner.setSelection(preview.mInitialSelection);
            preview.mSpinner.setOnItemSelectedListener(anySpinnerListener);
        }

        UpdateWeatherSpinners();

        // i initially toyed with having our state be transient and owned by PrefsMainActivity.
        // this meant we had to pass it around in a bundle and Gson it (which isn't hard tbf),
        // but the clunk of having to store it up there, then call into here to save and load is weird and messy.
        // it looks like the cool kids don't even have save buttons any more and update state live as each setting is changed,
        // maybe we do that one day and then at least all the state management remains in this class.
        Button saveButton = findViewById(R.id.action_prefs_save);
        saveButton.setOnClickListener(v ->
            {
                Save();
                onBackPressed();
            });
    }

    @Override
    public boolean onSupportNavigateUp()
    {
        onBackPressed();
        return true;
    }

    // from their getSelectedItemPosition
    void UpdateWeatherSpinners()
    {
        Forecast.Record record = Forecast.GetSample();

        Forecast.FormattingData formattingData = new Forecast.FormattingData(this);
        formattingData.mWidgetMode = true;

        for(PartPreview preview : mPartPreviews)
        {
            Forecast.Element element = preview.GetSelectedElement(mValidElements);
            preview.SetFromRecord(this, record, element, formattingData);
        }

        TextView timeText = findViewById(R.id.rep_time);
        timeText.setText(formattingData.FormatRecordText(this, record, Forecast.Record.ELEMENT_DATE));
    }

    private void Save()
    {
        boolean dirty = false;

        for( PartPreview partPreview : mPartPreviews)
            dirty |= partPreview.Save(this, mValidElements);

        if (dirty)
        {
            // force refresh the widget with our changes
            // note: PrefsMainActivity calls ForceFetch() instead
            WeatherWidget.HourlyWorker_Now(this);
        }
    }


    int mWidgetId;
    ArrayList<Forecast.Element> mValidElements;

    static class PartPreview
    {
        enum Type
        {
            Text,
            Progress,
        };

        PartPreview(Context context, Forecast.WidgetPart part, @IdRes int idResSpinner, @IdRes int idResOther, Type type)
        {
            mPart = part;
            mIdResSpinner = idResSpinner;
            mIdResOther = idResOther;
            mElement = Forecast.Record.GetElementForName(context, part);
            mType = type;
        }

        void FindResources(AppCompatActivity activity)
        {
            mSpinner = activity.findViewById(mIdResSpinner);
            switch(mType)
            {
                case Text:
                    mView = mTextView = activity.findViewById(mIdResOther);
                    break;
                case Progress:
                    mView = mProgressBar = activity.findViewById(mIdResOther);
                    break;
            }
        }

        void SetFromRecord(Context context, Forecast.Record record, Forecast.Element element, Forecast.FormattingData formattingData)
        {
            if (element != null)
            {
                switch (mType)
                {
                    case Text:
                        String text = formattingData.FormatRecordText(context, record, element);
                        mTextView.setText(text);
                        break;
                    case Progress:
                        float fullness = formattingData.GetFullness(record, element);
                        mProgressBar.setProgress((int) (fullness * 100.0));
                        mProgressBar.setProgressTintList(ColorStateList.valueOf(element.mRange.mColour));
                        break;
                }
            }
            mView.setVisibility(element != null ? View.VISIBLE : View.GONE);
        }

        Forecast.Element GetSelectedElement(ArrayList<Forecast.Element> validElements)
        {
            int index = mSpinner.getSelectedItemPosition();
            if (index == 0)
                return null;
            else
                return validElements.get(index - 1);
        }

        boolean Save(Context context, ArrayList<Forecast.Element> validElements)
        {
            String key = Forecast.GetKeyForWidgetPart(mPart);
            if (key != null)
            {
                Forecast.Element oldElement = Forecast.Record.GetElementForName(context, mPart);
                Forecast.Element newElement = null;

                int index = mSpinner.getSelectedItemPosition();
                if (index <= 0)
                    Preferences.SetString(context, key, Forecast.Record.NO_ELEMENT);
                else
                {
                    index--;
                    if (index < validElements.size())
                    {
                        newElement = validElements.get(index);
                        Preferences.SetString(context, key, newElement.mName);
                    }
                }
                return newElement != oldElement; // convenient way of forcing widget update
            }

            return false;
        }

        final Forecast.WidgetPart mPart;
        final int mIdResSpinner;
        final int mIdResOther;
        final Forecast.Element mElement;
        final Type mType;
        int mInitialSelection = -1;
        Spinner mSpinner;

        TextView mTextView;
        ProgressBar mProgressBar;
        View mView;
    };
    ArrayList<PartPreview> mPartPreviews = new ArrayList<>();
}
