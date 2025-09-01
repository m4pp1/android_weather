package com.mappy.weather.common;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ListView;

import androidx.fragment.app.FragmentActivity;

import com.mappy.weather.R;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;

public class LogViewActivity
    extends FragmentActivity
    implements FLogger.LogHandler
{
    private static final String TAG = "Common.LogView";

    ListView mListView;
    LogViewAdapter mAdapter;

    ArrayList<String> mLines = new ArrayList<>();
    boolean mFollowTail = true;

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.log_view);

        mListView = (ListView)findViewById(R.id.list_view);
        mAdapter = new LogViewAdapter(
                this, R.layout.log_entry, R.id.log_text, mLines);
        mListView.setAdapter(mAdapter);
        mListView.setOnItemClickListener(
            new AdapterView.OnItemClickListener()
            {
                @Override
                public void onItemClick(AdapterView<?> parent, View view, int position, long id)
                {
                    mAdapter.onItemClick(view, position, id);
                }
            });

        EditText searchText = (EditText)findViewById(R.id.search_text);
        searchText.addTextChangedListener(
            new TextWatcher()
            {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after)
                {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count)
                {
                    mAdapter.setSearchString(s.toString());
                    //mAdapter.getFilter().filter(s.toString());
                    //ScrollToBottom();
                }

                @Override
                public void afterTextChanged(Editable s)
                {
                }
            });


        Button addDummy = findViewById(R.id.log_add_dummy);
        addDummy.setOnClickListener(v ->
            {
                FLogger.Log(TAG, "Dummy line");
            });

        Button searchNextButton = findViewById(R.id.search_next);
        Button searchPrevButton = findViewById(R.id.search_prev);
        searchNextButton.setOnClickListener(v -> { SearchNext(1); });
        searchPrevButton.setOnClickListener(v -> { SearchNext(-1); });

        //Button scrollButton = findViewById(R.id.log_scroll_bottom);
        //scrollButton.setOnClickListener(v -> ScrollToBottom());

        CheckBox checkBox = findViewById(R.id.log_tail);
        checkBox.setChecked(mFollowTail);
        checkBox.setOnCheckedChangeListener(
            new CompoundButton.OnCheckedChangeListener()
            {
                @Override
                public void onCheckedChanged(CompoundButton buttonView, boolean isChecked)
                {
                    mFollowTail = isChecked;

                    if (isChecked)
                        ScrollToBottom();
                }
            });

        ReadLog();
        FLogger.Register(this);
        ScrollToBottom();
    }

    @Override
    public void onDestroy()
    {
        super.onDestroy();

        FLogger.Unregister(this);
    }

    void ReadLog()
    {
        File logFile = new File(getCacheDir(), "log.txt");
        if (logFile.exists())
        {
            try
            {
                FileInputStream inputStream = new FileInputStream(logFile);
                BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream));

                String line;
                while( (line = reader.readLine()) != null )
                    mLines.add(line);

                inputStream.close();

                mAdapter.notifyDataSetChanged();
            }
            catch(IOException e)
            {
                Log.d(TAG, "Error reading log: " + e);
            }
        }
    }

    void ScrollToBottom()
    {
        mListView.setSelection(mAdapter.getCount() - 1);
    }

    // LogHandler
    public void Receive(String message)
    {
        this.runOnUiThread(
            new Runnable()
            {
                @Override
                public void run()
                {
                    int lastPosition = mAdapter.getCount() - 1;
                    int currPosition = mListView.getSelectedItemPosition(); // TODO: always returns -1
                    boolean wasAtBottom = (currPosition == lastPosition);

                    mLines.add(message);

                    mAdapter.notifyDataSetChanged();

                    if (wasAtBottom || mFollowTail)
                    {
                        ScrollToBottom();
                    }
                }
            });
    }

    void SearchNext(int delta)
    {
        int maxLines = mAdapter.getCount();
        if (maxLines == 0 || !mAdapter.hasSearchString())
            return;

        int index = mAdapter.mSearchLine;
        do
        {
            index += delta;
            if (index >= maxLines)
                index = 0;
            else if (index < 0)
                index = maxLines - 1;

            String line = mAdapter.getItem(index);
            if (mAdapter.matchesSearchString(line))
            {
                // setting by list index only works if adapter doesn't have filter
                mAdapter.mSearchLine = index;
                mAdapter.notifyDataSetChanged();
                mListView.setSelection(index);
                break;
            }
        } while(index != mAdapter.mSearchLine);
    }
}
