package com.mappy.weather.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.widget.ProgressBar;

// similar to progress bar, we can control the x position at the top and bottom.
// we also have a mid x value, which is the value in the centre.
public class LerpProgressBar extends ProgressBar
{
    public LerpProgressBar(Context context)
    {
        super(context);
        initResources();
    }

    public LerpProgressBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        initResources();
    }

    public LerpProgressBar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        initResources();
    }

    void initResources()
    {
        // TODO: gradient
        mPaint = new Paint();
        mPaint.setARGB(128, 0, 0,255);
        mPaint.setStyle(Paint.Style.FILL);
    }

    public void setMedianProgress(int progress)
    {
        mMedianProgress = progress;
    }

    @Override public void onDraw(Canvas canvas)
    {
        //super.onDraw(canvas);

        int progressTop = getProgress();
        int progressMid = mMedianProgress;
        int progressBot = getSecondaryProgress();

        int wTop = (int)((float)(getWidth() * progressTop) / getMax());
        int wMid = (int)((float)(getWidth() * progressMid) / getMax());
        int wBot = (int)((float)(getWidth() * progressBot) / getMax());
        int h = getHeight();

        mPath.reset();
        mPath.moveTo(0,0);
        if (mMedianProgress == -1)
        {
            mPath.lineTo(wBot,0);
            mPath.lineTo(wTop, h);
        }
        else
        {
            // our actual sample is 'mid'
            // however, in the current use case we'll have a number of progress bars in a row,
            // each with their own previous and next value - so the top and bottom values
            // actually have to be the midpoint between the previous and next values
            // so they all line up properly
            int i1 = ((wMid - wTop) / 2) + wTop;
            int i2 = wMid;
            int i3 = ((wBot - wMid) / 2) + wMid;

            mPath.lineTo(i3, 0);
            mPath.lineTo(i2, h / 2.0f);
            mPath.lineTo(i1, h);
        }
        mPath.lineTo(0,h);
        mPath.close();

        canvas.drawPath(mPath, mPaint);
    }

    Path mPath = new Path();
    Paint mPaint = new Paint();
    int mMedianProgress = -1;
}
