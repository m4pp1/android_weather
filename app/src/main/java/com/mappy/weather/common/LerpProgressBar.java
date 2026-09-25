package com.mappy.weather.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Point;
import android.util.AttributeSet;
import android.widget.ProgressBar;

import androidx.annotation.ColorInt;

// similar to progress bar, we can control the x position at the top and bottom.
// we also have a mid x value, which is the value in the centre.
public class LerpProgressBar extends ProgressBar
{
    // tried line mode, but i'm not convinced it's better.
    // don't really want it on a dynamic switch as the code already feels over-complicated post-change
    static final boolean Fill = false;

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
        mPaint.setStyle(Paint.Style.FILL);
        setColor(Color.BLUE);
    }

    public void setColor(@ColorInt int color)
    {
        mPaint.setColor(color);
        mPaint.setAlpha(128);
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

        progressTop = Math.min(progressTop, getMax());
        progressMid = Math.min(progressMid, getMax());
        progressBot = Math.min(progressBot, getMax());

        final int thicknessPercent = 10;
        int thickness = (getMax() * thicknessPercent) / 100;
        int wTop = (int)((float)(getWidth() * progressTop) / getMax());
        int wMid = (int)((float)(getWidth() * progressMid) / getMax());
        int wBot = (int)((float)(getWidth() * progressBot) / getMax());
        int h = getHeight();

        mPath.reset();

        if (Fill)
            mPath.moveTo(0,0);

        int edges = Fill ? 1 : 2;
        for(int e = 0; e < edges; ++e)
        {
            AddEdge(e, wTop, wMid, wBot, h);

            if (!Fill)
            {
                // we have a second edge, so prepare for it
                wTop = Math.max(wTop - thickness, 0);
                wMid = Math.max(wMid - thickness, 0);
                wBot = Math.max(wBot - thickness, 0);
            }
        }

        if (Fill)
            mPath.lineTo(0,h);

        mPath.close();

        canvas.drawPath(mPath, mPaint);
    }

    void AddEdge(int edge, int wTop, int wMid, int wBot, int h)
    {
        // calculate points we need for the edge
        final int numPoints = (mMedianProgress == -1) ? 2 : 3;
        Point[] points = new Point[numPoints];

        if (mMedianProgress == -1)
        {
            points[0] = new Point(wBot, 0);
            points[1] = new Point(wTop, h);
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

            points[0] = new Point(i3, 0);
            points[1] = new Point(i2, h / 2);
            points[2] = new Point(i1, h);
        }

        // second edge needs points reversed
        if (edge > 0)
        {
            Point temp = points[0];
            points[0] = points[numPoints - 1];
            points[numPoints - 1] = temp;
        }

        // line mode on first edge: starts with a move
        if (!Fill && edge == 0)
            mPath.moveTo(points[0].x, points[0].y);
        else
            mPath.lineTo(points[0].x, points[0].y);

        // then draw lines
        for(int i = 1; i < numPoints; ++i)
            mPath.lineTo(points[i].x, points[i].y);
    }

    Path mPath = new Path();
    Paint mPaint = new Paint();
    int mMedianProgress = -1;
}
