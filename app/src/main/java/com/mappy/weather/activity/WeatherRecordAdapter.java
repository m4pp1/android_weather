package com.mappy.weather.activity;

import android.content.Context;
import android.graphics.Rect;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.mappy.weather.R;
import com.mappy.weather.common.CheckableLinearLayout;
import com.mappy.weather.util.ColumnLinearLayoutManager;
import com.mappy.weather.util.forecast.Forecast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;

class WeatherRecordAdapter extends RecyclerView.Adapter<WeatherRecordAdapter.ViewHolder_Base>
{
    private static final String TAG = "Weather.Activity";

    static class ViewHolder_Base extends RecyclerView.ViewHolder
    {
        public ViewHolder_Base(@NonNull View itemView)
        {
            super(itemView);
        }

        public void Bind(Forecast.Day[] days, Forecast.Record record, Forecast.Element[] columns)
        {
        }
    }

    static class ViewHolder_Top extends ViewHolder_Base
    {
        TextView mSunriseTextView;
        TextView mHeaderTextView;
        TextView mSunsetTextView;

        public ViewHolder_Top(@NonNull View itemView)
        {
            super(itemView);

            mSunriseTextView = itemView.findViewById(R.id.row_top_sunrise);
            mHeaderTextView = itemView.findViewById(R.id.row_top_text);
            mSunsetTextView = itemView.findViewById(R.id.row_top_sunset);
        }

        @Override
        public void Bind(Forecast.Day[] days, Forecast.Record record, Forecast.Element[] columns)
        {
            SimpleDateFormat shortDateFormat = new SimpleDateFormat("EEE dd MMM");
            mHeaderTextView.setText(shortDateFormat.format(record.mDate));

            Forecast.Day day = null;
            if (days != null)
            {
                for (Forecast.Day iterDay : days)
                    if (iterDay.mDate.equals(record.mDate))
                        day = iterDay;
            }

            SimpleDateFormat veryShortDateFormat = new SimpleDateFormat("HH:mm");
            mSunriseTextView.setText((day != null) ? veryShortDateFormat.format(day.mSunrise) : "");
            mSunsetTextView.setText((day != null) ? veryShortDateFormat.format(day.mSunset) : "");
        }
    }

    static public final boolean UseDividers = true;
    static public void ConfigureElementsView(RecyclerView recyclerView, ColumnLinearLayoutManager linearLayoutManager, Forecast.Element[] columns)
    {
        if (UseDividers)
        {
            Context context = recyclerView.getContext();

            DividerItemDecoration divider = new DividerItemDecoration(context, DividerItemDecoration.HORIZONTAL);
            Rect dividerRect = new Rect();
            divider.getItemOffsets(dividerRect, null, null, null); // most params unused, see DividerItemDecoration source
            linearLayoutManager.SetDividerWidth(dividerRect.width());
        }

        linearLayoutManager.setOrientation(LinearLayoutManager.HORIZONTAL);
        linearLayoutManager.SetNumColumns(columns.length);
        recyclerView.setLayoutManager(linearLayoutManager);
        //recyclerView.setHasFixedSize(true);

        if (UseDividers)
        {
            while (recyclerView.getItemDecorationCount() > 0)
                recyclerView.removeItemDecorationAt(0);
            recyclerView.addItemDecoration(new DividerItemDecoration(recyclerView.getContext(), DividerItemDecoration.HORIZONTAL));
        }
    }

    static class ViewHolder_Mid extends ViewHolder_Base
    {
        CheckableLinearLayout mCheckable;

        RecyclerView          mElementsView;
        WeatherElementAdapter mElementAdapter;
        ColumnLinearLayoutManager mElementLinearLayoutManager;

        public ViewHolder_Mid(@NonNull View itemView, Forecast.Element[] columns, Forecast.FormattingData localisationData)
        {
            super(itemView);

            mCheckable = itemView.findViewById(R.id.row_mid_selected);

            mElementsView = itemView.findViewById(R.id.weatherrow_elements);

            mElementLinearLayoutManager = new ColumnLinearLayoutManager(itemView.getContext(), itemView);
            ConfigureElementsView(mElementsView, mElementLinearLayoutManager, columns);

            mElementAdapter = new WeatherElementAdapter(columns, localisationData, false);
            mElementsView.setAdapter(mElementAdapter);
        }

        @Override
        public void Bind(Forecast.Day[] days, Forecast.Record record, Forecast.Element[] columns)
        {
            mElementAdapter.SetColumns(columns);
            mElementLinearLayoutManager.SetNumColumns(columns.length);

            // since we now create an empty adapter in the ViewHolder ctor, we can just set Record on it
            mElementAdapter.SetRecord(record);
            mElementAdapter.notifyDataSetChanged();

            // row highlight
            Date date = WeatherActivity.GetAlignedDate();
            boolean now = (record != null) && record.mDate.equals(date);
            mCheckable.setChecked(now);
        }
    }

    static class ViewHolder_Bot extends ViewHolder_Base
    {
        public ViewHolder_Bot(@NonNull View itemView)
        {
            super(itemView);
        }
    }

    public WeatherRecordAdapter(
            Context context,
            ArrayList<WeatherActivity.Row> records,
            Forecast.Day[] days,
            RecyclerView listView,
            Forecast.FormattingData formattingData,
            Forecast.Element[] columns)
    {
        mContext = context;
        mRecords = records;
        mDays = days;
        mListView = listView;
        mFormattingData = formattingData;
        mColumns = columns;

        setHasStableIds(true);
    }

    // for setHasStableIds()
    @Override
    public long getItemId(int position)
    {
        return position;
    }

    @Override
    public int getItemCount()
    {
        return mRecords.size();
    }

    @Override
    public int getItemViewType(int position)
    {
        return mRecords.get(position).mType.ordinal();
    }

    @NonNull
    @Override
    public ViewHolder_Base onCreateViewHolder(@NonNull ViewGroup parent, int viewType)
    {
        LayoutInflater layoutInflater = LayoutInflater.from(parent.getContext());

        if (viewType == WeatherActivity.Row.Type.Top.ordinal())
        {
            View view = layoutInflater.inflate(R.layout.weather_activity_row_top, parent, false);
            return new ViewHolder_Top(view);
        }
        else if (viewType == WeatherActivity.Row.Type.Mid.ordinal())
        {
            View view = layoutInflater.inflate(R.layout.weather_activity_row_mid, parent, false);
            return new ViewHolder_Mid(view, mColumns, mFormattingData);
        }
        else if (viewType == WeatherActivity.Row.Type.Bot.ordinal())
        {
            View view = layoutInflater.inflate(R.layout.weather_activity_row_bot, parent, false);
            return new ViewHolder_Bot(view);
        }
        else
            return null;
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder_Base holder, int position)
    {
        WeatherActivity.Row row = mRecords.get(position);
        Forecast.Record record = row.mRecord;
        holder.Bind(mDays, row.mRecord, mColumns);
    }

    public void RefreshColumns(Forecast.Element[] columns)
    {
        mColumns = columns;
        notifyDataSetChanged();
    }

    final Context mContext;
    final Forecast.FormattingData mFormattingData;
    Forecast.Element[] mColumns;
    final ArrayList<WeatherActivity.Row> mRecords;
    final Forecast.Day[] mDays;
    final RecyclerView mListView;
};
