package com.mappy.weather.common;

import android.content.Context;
import android.graphics.Color;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.BackgroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.IdRes;
import androidx.annotation.LayoutRes;

import com.mappy.weather.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;

public class LogViewAdapter extends ArrayAdapter<String>
{
    Context mContext;
    ArrayList<String> mStrings;
    LayoutInflater mInflater;
    int mDateSpaces;
    String mLowerSearchString = "";

    private class Line
    {
        public Line(String line)
        {
            String[] allWords = line.split(" ");
            String[] shortTimeWords = Arrays.copyOfRange(allWords, 1, mDateSpaces - 2);
            String[] timeWords = Arrays.copyOfRange(allWords, 0, mDateSpaces);
            String[] textWords = Arrays.copyOfRange(allWords, mDateSpaces, allWords.length);

            mShortTime = String.join(" ", shortTimeWords);
            mTime = String.join(" ", timeWords);
            mText = String.join(" ", textWords);
        }

        public String mTime;
        public String mShortTime;
        public String mText;
    };

    public LogViewAdapter(
        Context applicationContext,
        @LayoutRes int resource,
        @IdRes int textViewResourceId,
        ArrayList<String> strings)
    {
        super(applicationContext, resource, textViewResourceId, strings);

        mContext = applicationContext;
        mStrings = strings;
        mInflater = LayoutInflater.from(applicationContext);

        String nowText = Calendar.getInstance().getTime().toString();
        mDateSpaces = nowText.split(" ").length;
    }

    @Override
    public View getView(int position, View view, ViewGroup parent)
    {
        view = mInflater.inflate(R.layout.log_entry, null);

        String fullText = getItem(position);
        Line line = new Line(fullText);

        TextView timeTextView = view.findViewById(R.id.log_time);
        TextView textTextView = view.findViewById(R.id.log_text);
        timeTextView.setText(line.mShortTime);

        String text = line.mText;
        String lowerText = null;
        boolean needsSpans = (mLowerSearchString.length() > 0);
        if (needsSpans)
        {
            lowerText = text.toLowerCase();
            needsSpans = lowerText.contains(mLowerSearchString);
        }
        if (needsSpans)
        {
            Spannable spannable = new SpannableString(text);
            int color = (position == mSearchLine) ? Color.CYAN : Color.MAGENTA;

            int start = 0, next;
            int length = mLowerSearchString.length();
            while( (next = lowerText.indexOf(mLowerSearchString, start)) != -1 )
            {
                spannable.setSpan(new BackgroundColorSpan(color), next, next + length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);

                start = next + 1;
            }
            textTextView.setText(spannable, TextView.BufferType.SPANNABLE);
        }
        else
            textTextView.setText(text);

        return view;
    }

    public void onItemClick(View view, int position, long id)
    {
        String text = getItem(position);
        Line line = new Line(text);

        Toast.makeText(mContext, line.mTime, Toast.LENGTH_SHORT).show();
    }

    public void setSearchString(String searchString)
    {
        mLowerSearchString = searchString.toLowerCase();
        notifyDataSetChanged();
    }

    public boolean hasSearchString()
    {
        return mLowerSearchString.length() > 0;
    }

    public boolean matchesSearchString(String text)
    {
        String lowerText = text.toLowerCase();
        return lowerText.contains(mLowerSearchString);
    }

    public int mSearchLine = 0;
}
