package com.mappy.weather.activity;

import android.content.Context;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ToggleButton;

import androidx.annotation.IdRes;
import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;

import com.mappy.weather.R;
import com.mappy.weather.util.forecast.Forecast;

import java.util.ArrayList;

class ElementRangeAdapter extends ArrayAdapter<Forecast.Element>
{
    interface Callback
    {
        boolean IsElementVisible(Forecast.Element element);
        void OnChangedElementVisible(Forecast.Element element, boolean visible);
    }

    ElementRangeAdapter(Context applicationContext, ListView listView, @LayoutRes int resource, ArrayList<Forecast.Element> elements, Callback callback)
    {
        super(applicationContext, resource, elements);
        mListView = listView;
        mResource = resource;
        mElements = elements;
        mCallback = callback;
        mCanExpand = WeatherRecordAdapter.RangesEnabled(applicationContext);
    }

    @NonNull
    @Override
    public View getView(int position, View view, ViewGroup parent)
    {
        LayoutInflater layoutInflater = LayoutInflater.from(parent.getContext());
        Forecast.Element element = mElements.get(position);

        if (view == null)
            view = layoutInflater.inflate(mResource, null);

        // element is checked, ie. will be visible in the main activity
        CheckBox elementVisibleCheck = view.findViewById(R.id.element_visible);
        boolean isVisible = mCallback.IsElementVisible(element);
        elementVisibleCheck.setText(element.mName);
        elementVisibleCheck.setOnCheckedChangeListener(null);
        elementVisibleCheck.setChecked(isVisible);
        elementVisibleCheck.setOnCheckedChangeListener(
            (buttonView, isChecked) -> {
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
                (buttonView, isChecked) -> {
                expandedArea.setVisibility(isChecked ? View.VISIBLE : View.GONE);
                }
        );
        expandCollapseCheck.setVisibility(mCanExpand ? View.VISIBLE : View.GONE);

        boolean isDecimal =
            element.mType == Forecast.Element.Type.IntPercent ||
            element.mType == Forecast.Element.Type.IntUVIndex;

        // we also somehow have to deal with range conversion for fahrenheit values,
        // probably we display in local units, but always store in celsius
        SetEditValue(view.findViewById(R.id.range_min), element.mRange.mMin, isDecimal);
        SetEditValue(view.findViewById(R.id.range_max), element.mRange.mMax, isDecimal);
        CheckBox rangeVisibleCheck = view.findViewById(R.id.range_visible);
        rangeVisibleCheck.setChecked(element.mRange.mVisible);

        return view;
    }

    public void WriteToElements()
    {
        for(int i = 0; i < mElements.size(); ++i)
        {
            Forecast.Element element = mElements.get(i);
            View childView = mListView.getChildAt(i);

            element.mRange.mMin = GetEditValue(childView, R.id.range_min);
            element.mRange.mMax = GetEditValue(childView, R.id.range_max);
            CheckBox visibleCheck = childView.findViewById(R.id.range_visible);
            element.mRange.mVisible = visibleCheck.isChecked();
        }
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