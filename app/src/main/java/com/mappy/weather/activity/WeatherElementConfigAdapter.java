package com.mappy.weather.activity;

import android.content.Context;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ToggleButton;

import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.mappy.weather.R;
import com.mappy.weather.util.forecast.Forecast;

import java.util.ArrayList;

class WeatherElementConfigAdapter extends RecyclerView.Adapter<WeatherElementConfigAdapter.ViewHolder>
{
    interface Callback
    {
        boolean IsElementVisible(Forecast.Element element);
        void OnChangedElementVisible(Forecast.Element element, boolean visible);
        void OnRangesChanged();
    }

    static class ViewHolder extends RecyclerView.ViewHolder
    {
        ViewHolder(View view, Callback callback)
        {
            super(view);

            mMain = view;
            mCallback = callback;

            mElementVisibleCheck = view.findViewById(R.id.element_visible);

            mExpandToggle = view.findViewById(R.id.expand_collapse_button);
            mExpandedArea = view.findViewById(R.id.element_expanded_area);
            mExpandedArea.setVisibility(View.GONE); // we want our auto-sizing based on collapsed views

            mRangeVisibleCheck = view.findViewById(R.id.range_visible);
            mMinEdit = view.findViewById(R.id.range_min);
            mMaxEdit = view.findViewById(R.id.range_max);
        }

        void Bind(Forecast.Element element)
        {
            // element is checked, ie. will be visible in the main activity
            boolean isVisible = mCallback.IsElementVisible(element);
            mElementVisibleCheck.setText(element.mName);
            mElementVisibleCheck.setOnCheckedChangeListener(null);
            mElementVisibleCheck.setChecked(isVisible);
            mElementVisibleCheck.setOnCheckedChangeListener(
                (buttonView, isChecked) ->
                {
                    mCallback.OnChangedElementVisible(element, isChecked);
                    UpdateExpandToggleVisibility();
                }
            );

            // expandable area containing range settings
            mExpandedArea.setVisibility(View.GONE);

            // button controlling if that expandable area is visible
            mExpandToggle.setChecked(false);
            mExpandToggle.setOnCheckedChangeListener(
                (buttonView, isChecked) ->
                {
                    // TODO: ideally this would also check the expanded area is visible,
                    //       happens when item is at the bottom of the screen
                    mExpandedArea.setVisibility(isChecked ? View.VISIBLE : View.GONE);
                }
            );
            UpdateExpandToggleVisibility();

            boolean isDecimal =
                element.mType == Forecast.Element.Type.IntPercent ||
                element.mType == Forecast.Element.Type.IntUVIndex;

            // TODO: we also somehow have to deal with range conversion for fahrenheit values,
            //       probably we display in local units, but always store in celsius
            // TODO: using a physical keyboard on the emulator causes the edit to close and the
            //       list to reset, idk why - not a huge deal
            mMinEdit.setOnEditorActionListener(null);
            mMaxEdit.setOnEditorActionListener(null);

            SetEditValue(mMinEdit, element.mRange.mMin, isDecimal);
            SetEditValue(mMaxEdit, element.mRange.mMax, isDecimal);

            TextView.OnEditorActionListener listener =
                (v, actionId, event) ->
                {
                    if (actionId == EditorInfo.IME_ACTION_DONE)
                    {
                        OnElementRangeChanged(element);
                        // if we 'return true' here, it stops the keyboard closing. imo that's bad
                    }

                    return false;
                };

            mMinEdit.setOnEditorActionListener(listener);
            mMaxEdit.setOnEditorActionListener(listener);

            mRangeVisibleCheck.setOnCheckedChangeListener(null);
            mRangeVisibleCheck.setChecked(element.mRange.mVisible);
            mRangeVisibleCheck.setOnCheckedChangeListener(
                (buttonView, isChecked) ->
                {
                    OnElementRangeChanged(element);
                    UpdateRangeEditsVisibility();
                }
            );
            UpdateRangeEditsVisibility();
        }

        void UpdateRangeEditsVisibility()
        {
            boolean rangeVisible = mRangeVisibleCheck.isChecked();

            mMinEdit.setEnabled(rangeVisible);
            mMaxEdit.setEnabled(rangeVisible);
        }

        void UpdateExpandToggleVisibility()
        {
            Context context = mMain.getContext();

            boolean canExpand = WeatherRecordAdapter.RangesEnabled(context);
            canExpand &= mElementVisibleCheck.isChecked();

            // note: in this case we want View.INVISIBLE
            // as we don't want it being hidden affecting the row height
            mExpandToggle.setVisibility(canExpand ? View.VISIBLE : View.INVISIBLE);

            // if, for either reason, we can't allow the expand icon
            // reset expand state
            if (!canExpand)
            {
                mExpandToggle.setChecked(false);
                mExpandedArea.setVisibility(View.GONE);
            }
        }

        void OnElementRangeChanged(Forecast.Element element)
        {
            element.mRange.mMin = GetEditValue(mMinEdit);
            element.mRange.mMax = GetEditValue(mMaxEdit);
            element.mRange.mVisible = mRangeVisibleCheck.isChecked();

            mCallback.OnRangesChanged();
        }

        void SetEditValue(EditText editText, float value, boolean isDecimal)
        {
            editText.setText(isDecimal ? Integer.toString((int)value) : Float.toString(value));

            int inputType = InputType.TYPE_CLASS_NUMBER | (isDecimal ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0);
            editText.setInputType(inputType);
        }

        float GetEditValue(EditText editText)
        {
            String text = String.valueOf(editText.getText());
            return Float.parseFloat(text);
        }

        final View mMain;
        final Callback mCallback;

        final CheckBox mElementVisibleCheck;
        final ToggleButton mExpandToggle;
        final LinearLayout mExpandedArea;

        final CheckBox mRangeVisibleCheck;
        final EditText mMinEdit, mMaxEdit;
    };

    WeatherElementConfigAdapter(Context applicationContext, RecyclerView listView, @LayoutRes int resource, ArrayList<Forecast.Element> elements, Callback callback)
    {
        mListView = listView;
        mResource = resource;
        mElements = elements;
        mCallback = callback;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType)
    {
        LayoutInflater layoutInflater = LayoutInflater.from(parent.getContext());
        View view = layoutInflater.inflate(mResource, parent, false);
        return new ViewHolder(view, mCallback);
    }

    @Override
    public int getItemCount()
    {
        return mElements.size();
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position)
    {
        Forecast.Element element = mElements.get(position);
        holder.Bind(element);
    }

    public int GetRowHeight(ViewGroup parent)
    {
        ViewHolder holder = onCreateViewHolder(parent, 0);
        View main = holder.mMain;
        main.measure(0,0);
        return main.getMeasuredHeight();
    }

    final RecyclerView mListView;
    final @LayoutRes int mResource;
    final ArrayList<Forecast.Element> mElements;
    final Callback mCallback;
}