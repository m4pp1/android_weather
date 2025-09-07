package com.mappy.weather.weather.activity;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.IdRes;
import androidx.annotation.LayoutRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.fragment.app.FragmentActivity;

import com.mappy.weather.R;
import com.mappy.weather.weather.location.LocationData;
import com.mappy.weather.weather.widget.WeatherWidget;

import java.util.ArrayList;

public class LocationSelect
    extends AppCompatActivity
{
    private static final String TAG = "Weather.LocationSelect";

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);
        mWidgetId = getIntent().getIntExtra("widgetId", -1);

        setContentView(R.layout.weather_location_select);

        Toolbar toolbar = findViewById(R.id.loc_select_toolbar);
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        mListView = findViewById(R.id.loc_list);
        mListView.setOnItemClickListener(new AdapterView.OnItemClickListener()
        {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id)
            {
                mSelection = position;
            }
        });

        mLocations = LocationData.GetMutableLocations(this);
        mAdapter = new Adapter(this, R.layout.weather_location_select_row, R.id.loc_row_text, mLocations);
        mListView.setAdapter(mAdapter);

        LocationData chosenLocation = LocationData.Get(this, mWidgetId);
        for(LocationData searchLocation : mLocations)
            if (searchLocation.mGUID.equals(chosenLocation.mGUID))
            {
                int index = mLocations.indexOf(searchLocation);
                mListView.setItemChecked(index, true);
                mSelection = index;
            }

        Button addButton = findViewById(R.id.loc_add_button);
        addButton.setOnClickListener(v -> { OnAddClicked(); });

        Button editButton = findViewById(R.id.loc_edit_button);
        editButton.setOnClickListener(v -> { OnEditClicked(); });

        Button deleteButton = findViewById(R.id.loc_delete_button);
        deleteButton.setOnClickListener(v -> { OnDeleteClicked(); });

        Button selectButton = findViewById(R.id.loc_select_button);
        selectButton.setOnClickListener(v -> { OnSelectClicked(); } );
    }

    @Override
    protected void onResume()
    {
        super.onResume();

        UpdateListView();
    }

    @Override
    public boolean onSupportNavigateUp()
    {
        onBackPressed();
        return true;
    }

    void UpdateListView()
    {
        mAdapter.notifyDataSetChanged();
    }

    // add: don't set any extras
    void OnAddClicked()
    {
        Intent intent = new Intent(this, LocationEdit.class);
        startActivity(intent);
    }

    // edit: set all extras
    void OnEditClicked()
    {
        if (mSelection != -1)
        {
            LocationData location = mAdapter.getItem(mSelection);
            Intent intent = new Intent(this, LocationEdit.class);
            intent.putExtra(LocationEdit.ExtraGuid, location.mGUID);
            intent.putExtra(LocationEdit.ExtraName, location.mName);
            intent.putExtra(LocationEdit.ExtraLat, location.mLat);
            intent.putExtra(LocationEdit.ExtraLon, location.mLon);
            startActivity(intent);
        }
    }

    void OnDeleteClicked()
    {
        if (mSelection != -1)
        {
            AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.AlertStyle);
            builder.setMessage(R.string.loc_select_confirm_delete_prompt);
            builder.setPositiveButton(android.R.string.yes, (dialog, which) ->
                {
                    mLocations.remove(mSelection);
                    LocationData.SaveLocations(this);

                    UpdateListView();

                    mListView.clearChoices();
                    mListView.requestLayout();
                    mSelection = -1;

                });
            builder.setNegativeButton(android.R.string.no, (dialog, which) -> { });
            builder.create().show();
        }
    }

    void OnSelectClicked()
    {
        if (mSelection != -1)
        {
            LocationData location = mLocations.get(mSelection);
            if (location != null)
            {
                LocationData.Set(this, mWidgetId, location);
            }

            WeatherWidget.RecreateCacheForWidgetId(this, mWidgetId);

            finish();
        }
        else
            Toast.makeText(this, "No selection", Toast.LENGTH_SHORT).show(); // TODO: LOC
    }

    int mWidgetId;
    ArrayList<LocationData> mLocations;

    ListView mListView;
    Adapter mAdapter;
    int mSelection = -1;

    class Adapter extends ArrayAdapter<LocationData>
    {
        public Adapter(
                Context applicationContext,
                @LayoutRes int resource,
                @IdRes int textViewResourceId,
                ArrayList<LocationData> locations)
        {
            super(applicationContext, resource, textViewResourceId, locations);

            mInflater = LayoutInflater.from(applicationContext);
        }

        @Override
        public View getView(int position, View view, ViewGroup parent)
        {
            view = mInflater.inflate(R.layout.weather_location_select_row, null);

            LocationData location = getItem(position);

            TextView titleView = view.findViewById(R.id.loc_row_text);
            titleView.setText(location.mName);

            TextView subtitleView = view.findViewById(R.id.loc_row_subtitle);
            subtitleView.setText(location.GetLatLon());

            return view;
        }

        LayoutInflater mInflater;
    }
}
