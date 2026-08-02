package com.mappy.weather.activity;

import android.graphics.Paint;
import android.graphics.Rect;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.mappy.loglib.FLogger;
import com.mappy.weather.R;
import com.mappy.weather.util.forecast.Forecast;
import com.mappy.weather.util.icons.WeatherIcons;

import java.text.SimpleDateFormat;
import java.util.Date;

class WeatherElementAdapter extends RecyclerView.Adapter<WeatherElementAdapter.ViewHolder>
{
    private static final String TAG = "Weather.Activity";

    static class ViewHolder extends RecyclerView.ViewHolder
    {
        ViewHolder(View view, Forecast.FormattingData formattingData, boolean isHeader)
        {
            super(view);

            mTextWrapper = view.findViewById(R.id.text_wrapper);
            mTextView = view.findViewById(R.id.weather_element_text);
            mImageView = view.findViewById(R.id.weather_element_icon);

            // there's quite a lot of code here, but at least it only runs when ViewHolders are created (first time)
            // measure text (with the current text scaling settings)
            // and adjust so all Element's text widths will be that large
            // so they all right align consistently
            if (formattingData.mShortActivityData)
                mTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20); // bit bigger
            else
                mTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14); // default

            android.graphics.Paint paint = mTextView.getPaint();
            String[] wideStrings =
                    {
                            "100.9°", // we round() Fahrenheit, but not speed. let's just go long
                            "00:00"
                    };
            int widest = 0;
            for(String s : wideStrings)
            {
                Rect bounds = new Rect();
                paint.getTextBounds(s, 0, s.length(), bounds);
                int widthPixels = Math.round(paint.measureText(s));
                widest = Math.max(widest, widthPixels);
            }

            Paint.FontMetricsInt fm = paint.getFontMetricsInt();
            int height = fm.descent - fm.ascent;

            ViewGroup.LayoutParams layoutParams = mTextView.getLayoutParams();
            layoutParams.width = widest;
            layoutParams.height = height;
            mTextView.setLayoutParams(layoutParams);

            // finally, header elements...
            // - these should retain the box sizing of the previous calculations
            //   so column headers are aligned with column data
            // - however, their is more text to display and it shouldn't be
            //   truncated in weird ways, so force the text size
            if (isHeader)
                mTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        }

        ViewGroup mTextWrapper;
        TextView mTextView;
        ImageView mImageView;
    }

    public WeatherElementAdapter(Forecast.Element[] columns, Forecast.FormattingData formattingData, boolean isHeader)
    {
        mColumns = columns;
        mFormattingData = formattingData;
        mIsHeader = isHeader;
    }

    @NonNull
    @Override
    public WeatherElementAdapter.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType)
    {
        LayoutInflater layoutInflater = LayoutInflater.from(parent.getContext());
        View view = layoutInflater.inflate(R.layout.weather_element, parent, false);
        return new WeatherElementAdapter.ViewHolder(view, mFormattingData, mIsHeader);
    }

    @Override
    public int getItemCount()
    {
        return mColumns.length;
    }

    public void SetColumns(Forecast.Element[] columns)
    {
        mColumns = columns;
    }

    public void SetRecord(Forecast.Record record)
    {
        mRecord = record;
    }

    @Override
    public void onBindViewHolder(@NonNull WeatherElementAdapter.ViewHolder holder, int position)
    {
        Forecast.Element element = mColumns[position];
        boolean isText = true;

        if (mRecord == null)
        {
            String text = element.mText;
            if (element.mType == Forecast.Element.Type.DoubleTemp) // hangs head
            {
                text = text.substring(0, text.length() - 1);
                text += mFormattingData.GetTemperatureSuffix();
            }
            holder.mTextView.setText(text);

            // since text is multiple lines, it isn't as important that it's vertically centred
            // but it is important that it isn't clipped
            ViewGroup.LayoutParams params = holder.mTextView.getLayoutParams();
            params.height = (int)holder.mTextView.getResources().getDimension(R.dimen.heading_text_h);
        }
        else
            isText = SetHolderFromRecord(holder, element);

        holder.mTextWrapper.setVisibility(isText ? View.VISIBLE : View.GONE);
        holder.mImageView.setVisibility(  isText ? View.GONE : View.VISIBLE);
    }

    String FormatDouble(double d, boolean isTemperature, boolean isRainfall)
    {
        boolean isShort;
        if (mFormattingData.mShortActivityData)
            isShort = (isRainfall == false);
        else
            isShort = isTemperature && mFormattingData.UnitRemoveFractional();

        if (isShort)
            return Long.toString(Math.round(d));
        else
            return String.format("%.1f", d);
    }

    boolean SetHolderFromRecord(@NonNull WeatherElementAdapter.ViewHolder holder, Forecast.Element element)
    {
        switch(element.mType)
        {
            case Date:
            {
                Date value = mRecord.GetDate(element);
                if (mFormattingData.mShortActivityData)
                {
                    String hourSuffixText = holder.mTextView.getContext().getString(R.string.weather_short_data_hour_suffix);
                    holder.mTextView.setText(mShortDateFormat.format(value) + hourSuffixText);
                }
                else
                    holder.mTextView.setText(mQuiteShortDateFormat.format(value));
            }
            break;
            case IntPercent:
            {
                int value = mRecord.GetElementInt(element);
                String text = Integer.toString(value);
                if (mFormattingData.mShortActivityData == false)
                    text += "%";
                holder.mTextView.setText(text);
            }
            break;
            case DoubleTemp:
            {
                double value = mRecord.GetElementDouble(element);
                double localisedValue = mFormattingData.LocaliseTemperature(value);
                holder.mTextView.setText(FormatDouble(localisedValue, true, false) + "°");
            }
            break;
            case DoubleSpeed:
            {
                double value = mRecord.GetElementDouble(element);
                holder.mTextView.setText(FormatDouble(value, false, false));
            }
            break;
            case DoubleMM:
            {
                double value = mRecord.GetElementDouble(element);
                holder.mTextView.setText((value > 0) ? FormatDouble(value, false, true) : "-");
            }
            break;
            case DoublePollen:
            {
                // https://weather.metoffice.gov.uk/warnings-and-advice/seasonal-advice/health-wellbeing/pollen/pollen-allergies
                //   Hay fever symptoms usually appear when the pollen count, which is a measure of the number of
                //   grains of pollen in one cubic metre of air, exceeds 50
                double value = mRecord.GetElementDouble(element);
                holder.mTextView.setText((value >= 0) ? FormatDouble(value, false, false) : "-");
            }
            break;
            case IntUVIndex:
            {
                // open-meto:
                //   UV index considering clouds and clear sky. See ECMWF UV Index recommendation for more information
                // wiki:
                //   https://en.wikipedia.org/wiki/Ultraviolet_index#Index_usage
                int value = mRecord.GetElementInt(element);
                holder.mTextView.setText((value >= 0) ? Integer.toString(value) : "-");
            }
            break;
            case CodeAndNight:
            {
                Forecast.Record.CodeAndNight codeAndNight = mRecord.GetElementCodeAndNight(element);
                WeatherIcons.Key key = new WeatherIcons.Key(codeAndNight.mWMOCode, codeAndNight.mIsNight);
                WeatherIcons.Condition condition = WeatherIcons.Conditions.get(key);
                if (condition == null)
                {
                    FLogger.Log(TAG, "missing WeatherCondition for WMO:" + key.mCode + " Night:" + key.mNight);
                    holder.mImageView.setImageResource(R.drawable.widget_preview);
                }
                else
                    holder.mImageView.setImageResource(condition.mResource);
            }
            break;
        }

        boolean isText = (element.mType != Forecast.Element.Type.CodeAndNight);
        return isText;
    }

    final SimpleDateFormat mQuiteShortDateFormat = new SimpleDateFormat("HH:mm");
    final SimpleDateFormat mShortDateFormat = new SimpleDateFormat("HH");
    final Forecast.FormattingData mFormattingData;
    Forecast.Element[] mColumns;
    Forecast.Record mRecord;
    final boolean mIsHeader;
}
