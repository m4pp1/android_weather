// fixes listbox selection with a custom adapter
// - see https://stackoverflow.com/questions/8369640/listview-setitemchecked-only-works-with-standard-arrayadapter-does-not-work-w
// - one post links to https://alvinalexander.com/java/jwarehouse/apps-for-android/RingsExtended/src/com/example/android/rings_extended/CheckableRelativeLayout.java.shtml
// - but we also need https://stackoverflow.com/a/19997650 - which works correctly and avoids the need for a custom 'listSelector' drawable on the ListBox
package com.mappy.weather.common;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.Checkable;
import android.widget.LinearLayout;

import com.mappy.weather.R;

public class CheckableLinearLayout extends LinearLayout implements Checkable
{
    private boolean mChecked;

    private static final int[] CHECKED_STATE_SET = {
            android.R.attr.state_checked
    };

    public CheckableLinearLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected int[] onCreateDrawableState(int extraSpace) {
        final int[] drawableState = super.onCreateDrawableState(extraSpace + 1);
        if (isChecked()) {
            mergeDrawableStates(drawableState, CHECKED_STATE_SET);
        }
        return drawableState;
    }

    public void toggle() {
        setChecked(!mChecked);
    }

    public boolean isChecked() {
        return mChecked;
    }

    public void setChecked(boolean checked) {
        if (mChecked != checked) {
            mChecked = checked;

            if (checked)
                setBackgroundColor(getResources().getColor(R.color.colorAccent, getContext().getTheme()));
            else
                setBackgroundColor(getResources().getColor(android.R.color.transparent, getContext().getTheme()));

            refreshDrawableState();
        }
    }
}
