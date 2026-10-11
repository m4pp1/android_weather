package com.mappy.weather.activity;

import android.content.Context;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.ToggleButton;

import androidx.annotation.IdRes;
import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;

import com.mappy.weather.R;
import com.mappy.weather.util.forecast.Forecast;

import java.util.ArrayList;

class WeatherElementConfigAdapter extends ArrayAdapter<Forecast.Element>
{
    interface Callback
    {
        boolean IsElementVisible(Forecast.Element element);
        void OnChangedElementVisible(Forecast.Element element, boolean visible);
        void OnRangesChanged();
    }

    WeatherElementConfigAdapter(Context applicationContext, ListView listView, @LayoutRes int resource, ArrayList<Forecast.Element> elements, Callback callback)
    {
        super(applicationContext, resource, elements);
        mListView = listView;
        mResource = resource;
        mElements = elements;
        mCallback = callback;
        mCanExpand = WeatherRecordAdapter.RangesEnabled(applicationContext);
    }

    // arguably this has reached the point where it warrants using a RecyclerView
    @NonNull
    @Override
    public View getView(int position, View view, ViewGroup parent)
    {
        LayoutInflater layoutInflater = LayoutInflater.from(parent.getContext());
        Forecast.Element element = mElements.get(position);
        if (view == null)
            view = layoutInflater.inflate(mResource, null);
        View finalView = view;

        // element is checked, ie. will be visible in the main activity
        CheckBox elementVisibleCheck = view.findViewById(R.id.element_visible);
        boolean isVisible = mCallback.IsElementVisible(element);
        elementVisibleCheck.setText(element.mName);
        elementVisibleCheck.setOnCheckedChangeListener(null);
        elementVisibleCheck.setChecked(isVisible);
        elementVisibleCheck.setOnCheckedChangeListener(
            (buttonView, isChecked) ->
            {
                mCallback.OnChangedElementVisible(element, isChecked);
            }
        );

        // expandable area containing range settings
        LinearLayout expandedArea = view.findViewById(R.id.element_expanded_area);
        expandedArea.setVisibility(View.GONE);

        // button controlling if that expandable area is visible
        ToggleButton expandCollapseCheck = view.findViewById(R.id.expand_collapse_button);
        expandCollapseCheck.setChecked(false);
        expandCollapseCheck.setOnCheckedChangeListener(
            (buttonView, isChecked) ->
            {
                // TODO: ideally this would also check the expanded area is visible,
                //       happens when item is at the bottom of the screen
                expandedArea.setVisibility(isChecked ? View.VISIBLE : View.GONE);
            }
        );
        expandCollapseCheck.setVisibility(mCanExpand ? View.VISIBLE : View.GONE);

        boolean isDecimal =
            element.mType == Forecast.Element.Type.IntPercent ||
            element.mType == Forecast.Element.Type.IntUVIndex;

        // TODO: we also somehow have to deal with range conversion for fahrenheit values,
        //       probably we display in local units, but always store in celsius
        // TODO: using a physical keyboard on the emulator causes the edit to close and the
        //       list to reset, idk why - not a huge deal
        EditText editRangeMin = view.findViewById(R.id.range_min);
        EditText editRangeMax = view.findViewById(R.id.range_max);

        editRangeMin.setOnEditorActionListener(null);
        editRangeMax.setOnEditorActionListener(null);

        SetEditValue(editRangeMin, element.mRange.mMin, isDecimal);
        SetEditValue(editRangeMax, element.mRange.mMax, isDecimal);

        TextView.OnEditorActionListener listener =
            (v, actionId, event) ->
            {
                if (actionId == EditorInfo.IME_ACTION_DONE)
                {
                    OnElementRangeChanged(finalView, element);
                    // if we 'return true' here, it stops the keyboard closing. imo that's bad
                }

                return false;
            };

        editRangeMin.setOnEditorActionListener(listener);
        editRangeMax.setOnEditorActionListener(listener);

        CheckBox rangeVisibleCheck = view.findViewById(R.id.range_visible);
        rangeVisibleCheck.setOnCheckedChangeListener(null);
        rangeVisibleCheck.setChecked(element.mRange.mVisible);
        rangeVisibleCheck.setOnCheckedChangeListener(
            (buttonView, isChecked) ->
            {
                OnElementRangeChanged(finalView, element);
                UpdateRangeEditsVisibility(finalView);
            }
        );
        UpdateRangeEditsVisibility(finalView);

        return view;
    }

    void UpdateRangeEditsVisibility(View rowView)
    {
        CheckBox visibleCheck = rowView.findViewById(R.id.range_visible);
        boolean rangeVisible = visibleCheck.isChecked();

        EditText minEditText = rowView.findViewById(R.id.range_min);
        EditText maxEditText = rowView.findViewById(R.id.range_max);

        minEditText.setEnabled(rangeVisible);
        maxEditText.setEnabled(rangeVisible);
    }

    void OnElementRangeChanged(View rowView, Forecast.Element element)
    {
        element.mRange.mMin = GetEditValue(rowView, R.id.range_min);
        element.mRange.mMax = GetEditValue(rowView, R.id.range_max);
        CheckBox visibleCheck = rowView.findViewById(R.id.range_visible);
        element.mRange.mVisible = visibleCheck.isChecked();

        mCallback.OnRangesChanged();
    }

    void SetEditValue(EditText editText, float value, boolean isDecimal)
    {
        editText.setText(isDecimal ? Integer.toString((int)value) : Float.toString(value));

        int inputType = InputType.TYPE_CLASS_NUMBER | (isDecimal ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0);
        editText.setInputType(inputType);
    }

    float GetEditValue(View childView, @IdRes int editIdRes)
    {
        EditText editText = childView.findViewById(editIdRes);
        String text = String.valueOf(editText.getText());
        return Float.parseFloat(text);
    }

    final ListView mListView;
    final @LayoutRes int mResource;
    final ArrayList<Forecast.Element> mElements;
    final Callback mCallback;
    boolean mCanExpand;
}