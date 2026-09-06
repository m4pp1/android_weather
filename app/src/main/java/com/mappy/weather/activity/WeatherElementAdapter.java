package com.mappy.weather.activity;

import android.graphics.Paint;
import android.graphics.Rect;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.mappy.loglib.FLogger;
import com.mappy.weather.R;
import com.mappy.weather.util.forecast.Forecast;
import com.mappy.weather.util.icons.WeatherIcons;

class WeatherElementAdapter extends RecyclerView.Adapter<WeatherElementAdapter.ViewHolder>
{
    private static final String TAG = "Weather.Activity";

    static class ViewHolder extends RecyclerView.ViewHolder
    {
        ViewHolder(View view, Forecast.FormattingData formattingData, boolean isHeader)
        {
            super(view);

            mTextWrapper = view.findViewById(R.id.text_wrapper);
            mProgressBar = view.findViewById(R.id.weather_element_progress);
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
            mProgressBar.setLayoutParams(layoutParams); // don't think this helps

            // finally, header elements...
            // - these should retain the box sizing of the previous calculations
            //   so column headers are aligned with column data
            // - however, their is more text to display and it shouldn't be
            //   truncated in weird ways, so force the text size
            if (isHeader)
                mTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);

            if (WeatherRecordAdapter.UseDividers(mProgressBar.getContext()))
            {
                // add padding to element (can't get it to work in the divider)
                int elementHPadding = 8;
                view.setPadding(elementHPadding, 0, elementHPadding, 0);

                // remove padding from progress bar
                // (which tbh was just fudged in as it's hard to judge without dividers)
                mProgressBar.setPadding(0, 0, 0, 0);
            }
        }

        ViewGroup mTextWrapper;
        ProgressBar mProgressBar;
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
            // column headers
            String text = element.mText;
            if (element.mType == Forecast.Element.Type.DoubleTemp)
            {
                // fudge in the appropriate localized temperature units
                text = text.substring(0, text.length() - 1);
                text += mFormattingData.GetTemperatureSuffix();
            }
            holder.mTextView.setText(text);

            // since text is multiple lines, it isn't as important that it's vertically centred
            // but it is important that it isn't clipped
            ViewGroup.LayoutParams params = holder.mTextView.getLayoutParams();
            params.height = (int)holder.mTextView.getResources().getDimension(R.dimen.heading_text_h);
        }
        else // real data
            isText = SetHolderFromRecord(holder, element);

        holder.mTextWrapper.setVisibility(isText ? View.VISIBLE : View.GONE);
        holder.mImageView.setVisibility(  isText ? View.GONE : View.VISIBLE);
    }

    boolean SetHolderFromRecord(@NonNull WeatherElementAdapter.ViewHolder holder, Forecast.Element element)
    {
        boolean isText;
        switch(element.mType)
        {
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
                isText = false;
            }
            break;

            default:
            {
                TextView textView = holder.mTextView;
                String text = mFormattingData.FormatRecordText(textView.getContext(), mRecord, element);
                holder.mTextView.setText(text);

                ProgressBar progressBar = holder.mProgressBar;
                if (WeatherRecordAdapter.RangesEnabled(progressBar.getContext()) && element.mRange != null)
                {
                    float fFullness = mFormattingData.GetFullness(mRecord, element);
                    int iFullness = (int) (fFullness * progressBar.getMax());
                    progressBar.setProgress(iFullness);
                }
                else
                    progressBar.setProgress(0);

                isText = true;
            }
            break;
        }
        return isText;
    }

    final Forecast.FormattingData mFormattingData;
    Forecast.Element[] mColumns;
    Forecast.Record mRecord;
    final boolean mIsHeader;
}
