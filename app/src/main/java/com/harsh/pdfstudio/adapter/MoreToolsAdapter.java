package com.harsh.pdfstudio.adapter;

import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.model.CardItem;
import com.harsh.pdfstudio.model.FileItem;

import java.util.ArrayList;

public class MoreToolsAdapter extends RecyclerView.Adapter<MoreToolsAdapter.ViewHolder> {
     final private ArrayList<CardItem> list;

     private  onClick_pdf_doc listener;

     public  void setOnClick_pdf_doc(onClick_pdf_doc listener){
         this.listener=listener;
     }

    public MoreToolsAdapter(ArrayList<CardItem> list){
        this.list=list;
    }


    @Override
    public ViewHolder onCreateViewHolder(ViewGroup group, int viewType){

        View v= LayoutInflater.from(group.getContext())
                .inflate(R.layout.card_item_tools_page,group,false);

        return  new ViewHolder(v);
    }

    @Override

    public void onBindViewHolder(ViewHolder holder, int position) {
        CardItem item = list.get(position);

        holder.image.setImageResource(item.getImage());
        holder.title.setText(item.getTitle());
        holder.text.setText(item.getText());
        boolean isHot = item.isHot();
        if (holder.hotBadge != null) {
            holder.hotBadge.setVisibility(isHot ? View.VISIBLE : View.GONE);
        }
        if (holder.cardContainer != null) {
            holder.cardContainer.setBackgroundResource(
                    isHot ? R.drawable.bg_tool_card_hot_gradient : R.drawable.bg_tool_card_gradient
            );
        }
        if (holder.cardRoot != null) {
            holder.cardRoot.setStrokeColor(ContextCompat.getColor(
                    holder.itemView.getContext(),
                    isHot ? R.color.tool_hot_card_stroke : R.color.color_border
            ));
        }
        String desc = (item.getText() == null || item.getText().trim().isEmpty())
                ? item.getTitle()
                : item.getTitle() + ", " + item.getText();
        holder.itemView.setContentDescription(desc);

        holder.itemView.setOnClickListener( v -> {

            if (item.getNeedIntent()){
                if (listener != null) {
                    listener.onClick(item.getType());
                }
            }
            else{

                Intent intent =new Intent(v.getContext(),item.getActivityClass());
                v.getContext().startActivity(intent);

            }

        });


    }

    @Override
    public int getItemCount(){
        return list.size();
    }




        static  class ViewHolder extends RecyclerView.ViewHolder {

        MaterialCardView cardRoot;
        View cardContainer;
        View hotBadge;
        ImageView image;
        TextView  title;
        TextView text;


        public ViewHolder (View view){
            super(view);
            cardRoot=view.findViewById(R.id.tool_card_root);
            cardContainer=view.findViewById(R.id.tool_card_container);
            hotBadge=view.findViewById(R.id.hot_badge);
            image=view.findViewById(R.id.image_card_item);
            title=view.findViewById(R.id.title_card_item);
            text=view.findViewById(R.id.text_card_item);


        }

    }

    public  interface onClick_pdf_doc{
        void onClick(String item);

    }


}
