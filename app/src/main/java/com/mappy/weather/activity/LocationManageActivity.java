// manage locations
package com.mappy.weather.activity;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.LayoutRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.mappy.weather.R;
import com.mappy.weather.util.location.LocationData;

import java.util.ArrayList;

public class LocationManageActivity
    extends AppCompatActivity
    implements AdapterView.OnItemClickListener
{
    private static final String TAG = "Weather.LocationManage";

    public static final String EXTRA_WIDGET_ID = "widgetId";

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);
        mWidgetId = getIntent().getIntExtra(EXTRA_WIDGET_ID, -1);

        setContentView(R.layout.weather_location_manage);

        Toolbar toolbar = findViewById(R.id.weather_toolbar);
        toolbar.setTitle(R.string.loc_manage_heading);
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        mListView = findViewById(R.id.loc_list);
        mListView.setOnItemClickListener(this);

        UpdateListView();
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
        // duplicate locations, adding 'mAddLocationDummy' at the end (our 'add new' item)
        mLocationsCopy = new ArrayList<LocationData>();

        ArrayList<LocationData> existingLocations = LocationData.GetMutableLocations(this);
        mLocationsCopy.addAll(existingLocations);

        mAddLocationDummy = new LocationData(getString(R.string.loc_add_button), 0, 0, null);
        mLocationsCopy.add(mAddLocationDummy);

        // build ui
        mAdapter = new Adapter(this, R.layout.weather_location_manage_row, mLocationsCopy);
        mListView.setAdapter(mAdapter);
    }

    // AdapterView.OnItemClickListener
    public void onItemClick(AdapterView<?> adapterView, View view, int position, long id)
    {
        LocationData location = mAdapter.getItem(position);
        if (location == mAddLocationDummy)
        {
            AddLocation();
        }
        else
        {
            EditLocation(location);
        }
    }

    // add: don't set any extras
    void AddLocation()
    {
        Intent intent = new Intent(this, LocationEditActivity.class);
        startActivity(intent);
    }

    // edit: set all extras
    void EditLocation(LocationData location)
    {
        Intent intent = new Intent(this, LocationEditActivity.class);
        intent.putExtra(LocationEditActivity.EXTRA_GUID, location.mGUID);
        intent.putExtra(LocationEditActivity.EXTRA_NAME, location.mName);
        intent.putExtra(LocationEditActivity.EXTRA_LAT, location.mLat);
        intent.putExtra(LocationEditActivity.EXTRA_LON, location.mLon);
        startActivity(intent);
    }

    private int mWidgetId;

    private ArrayList<LocationData> mLocationsCopy;
    private LocationData mAddLocationDummy;

    private ListView mListView;
    private Adapter mAdapter;

    class Adapter extends ArrayAdapter<LocationData>
    {
        public Adapter(
                Context applicationContext,
                @LayoutRes int resource,
                ArrayList<LocationData> locations)
        {
            super(applicationContext, resource, locations);

            mInflater = LayoutInflater.from(applicationContext);
        }

        @Override
        public View getView(int position, View view, ViewGroup parent)
        {
            view = mInflater.inflate(R.layout.weather_location_manage_row, null);

            LocationData location = getItem(position);
            boolean isDummy = (location == mAddLocationDummy);

            TextView titleView = view.findViewById(R.id.loc_row_text);
            titleView.setText(location.mName);
            titleView.setSingleLine(true);

            TextView subtitleView = view.findViewById(R.id.loc_row_subtitle);
            subtitleView.setText(location.GetLatLon());
            subtitleView.setVisibility(isDummy ? View.GONE : View.VISIBLE);

            ImageView imageView = view.findViewById(R.id.loc_row_image);
            if (isDummy)
                imageView.setImageResource(android.R.drawable.ic_menu_add);
            else
                imageView.setImageResource(android.R.drawable.ic_menu_mylocation);

            return view;
        }

        final LayoutInflater mInflater;
    }
}
