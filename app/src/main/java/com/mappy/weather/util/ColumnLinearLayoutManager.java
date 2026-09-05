package com.mappy.weather.util;

import android.content.Context;
import android.view.View;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

// wanting a RecyclerView which has children which fill the widget's area presents problems.
// - if you set match_parent (aka fill_parent), then the first element
//   fills all the available area, the Recycler realises all the space is filled
//   and doesn't bother trying to create any more elements as there's no space for them
// - wrap_content does add all the child widgets, but they don't fill the area.
//   i've seen some people workaround this by increasing the size of the RecyclerView after,
//   eg. implementing a LinearLayoutManager.onMeasure which calls setMeasuredDimension()
//   with a width from mParent.getMeasuredWidth(), but this is consistenly 0
// - the other suggestion is to in either your adapters onBindViewHolder or onCreateViewHolder
//   to read parent.getMeasuredWidth() and divide it by your column count.
//   however this is also frequently 0
// - the solution here is essentially this one: https://stackoverflow.com/a/76720109
//   which also gave only one column, but i noticed the method is called per column
//   (ie. the LayoutParams vary), so we need to divide the (valid!) number by
//   the column count to get equal width columns.
//   in my case, the column count won't be available until later, so we add a method
// - use android studio's "layout inspector", it's very helpful!
public class ColumnLinearLayoutManager extends LinearLayoutManager
{
    public ColumnLinearLayoutManager(Context context, View parent)
    {
        super(context);
    }

    public void SetNumColumns(int numColumns)
    {
        mNumColumns = numColumns;
    }

    public void SetDividerWidth(int width)
    {
        mDividerWidth = width;
    }

    @Override
    public boolean checkLayoutParams(RecyclerView.LayoutParams lp)
    {
        int totalDividerWidth = (mNumColumns - 1) * mDividerWidth;
        lp.width = (getWidth() - totalDividerWidth) / mNumColumns;
        return true;
    }

    int mNumColumns = 1;
    int mDividerWidth = 0;
}