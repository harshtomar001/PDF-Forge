package com.harsh.pdfstudio.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.common.reflect.TypeToken;
import com.google.gson.Gson;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.adapter.HistoryAdapter;
import com.harsh.pdfstudio.model.RecentFileItem;
import java.lang.reflect.Type;
import java.util.ArrayList;

public class History extends FontBaseActivity {

    View noRecentFilesImg;
    LinearLayout recentLayout;
    ArrayList<RecentFileItem> list;
    private HistoryAdapter adapter;


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.history_page);


        MaterialToolbar toolbar1=findViewById(R.id.toolbar_home_page);
        toolbar1.setNavigationIcon(R.drawable.ic_arrow_back);
        toolbar1.setNavigationIconTint(
                androidx.core.content.ContextCompat.getColor(this, R.color.history_toolbar_icon)
        );
        toolbar1.setNavigationOnClickListener(v -> finish());

        noRecentFilesImg=findViewById(R.id.no_recentFileImg);

        recentLayout=findViewById(R.id.history_layout);

        RecyclerView recyclerView=findViewById(R.id.recycler_view_recent_files);

        this.list = getRecentFiles(this);

        adapter=new HistoryAdapter(this.list,this);

        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        recyclerView.setAdapter(adapter);

        adapter.setOnRemoveFile(() -> {
            isListEmpty();
        });

        View historyMenu = findViewById(R.id.historyMenu);
        if (historyMenu != null) {
            historyMenu.setOnClickListener(v -> {
                android.widget.PopupMenu popupMenu = new android.widget.PopupMenu(this, v);
                popupMenu.getMenu().add(0, 1, 0, "Clear all history");
                popupMenu.setOnMenuItemClickListener(item -> {
                    if (item.getItemId() == 1) {
                        getSharedPreferences("files", MODE_PRIVATE).edit().remove("recent_files").apply();
                        if (this.list != null) this.list.clear();
                        HistoryAdapter.clearCache();
                        adapter.notifyDataSetChanged();
                        isListEmpty();
                        return true;
                    }
                    return false;
                });
                popupMenu.show();
            });
        }

//        clearAll.setOnClickListener(v ->{
//            SharedPreferences prefs=getSharedPreferences("files",MODE_PRIVATE);
//            SharedPreferences.Editor editor=prefs.edit();
//            editor.putString("recent_files",null);
//            editor.apply();
//            list.clear();
//            isListEmpty();
//            adapter.notifyDataSetChanged();
//
//        });

    }


    private  ArrayList<RecentFileItem> getRecentFiles(Context context) {

        SharedPreferences prefs=context.getSharedPreferences("files",MODE_PRIVATE);

        Gson gson=new Gson();
        String json=prefs.getString("recent_files",null);
        Type type=new TypeToken<ArrayList<RecentFileItem>>(){}.getType();

        if(json!=null) {

             this.list=gson.fromJson(json,type);
             if (this.list == null) {
                 this.list = new ArrayList<>();
             }

           isListEmpty();
            return this.list;
        }

        noRecentFilesImg.setVisibility(View.VISIBLE);
        recentLayout.setVisibility(View.GONE);
        return new ArrayList<>();

    }


    public void isListEmpty(){

        if (list == null || list.isEmpty()){
            noRecentFilesImg.setVisibility(View.VISIBLE);
            recentLayout.setVisibility(View.GONE);
        }


    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (adapter != null) {
            adapter.shutdown();
        }
    }
}
