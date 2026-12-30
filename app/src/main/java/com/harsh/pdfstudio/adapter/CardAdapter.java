package com.harsh.pdfstudio.adapter;

import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.model.CardItem;

import java.util.List;

public class CardAdapter extends RecyclerView.Adapter<CardAdapter.ViewHolder> {

    List<CardItem> list;

    public CardAdapter(List<CardItem> list){
        this.list=list;
    }


    public ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {

        View v= LayoutInflater.from(parent.getContext()).
                inflate(R.layout.card_item_file,parent,false);

        return new ViewHolder(v);



    }

    public void  onBindViewHolder(ViewHolder holder,int postion){

        CardItem item=list.get(postion);

        holder.image.setImageResource(item.getImage());
        holder.title.setText(item.getTitle());
        holder.text.setText(item.getText());

        holder.itemView.setContentDescription(item.getTitle());

        holder.itemView.setOnClickListener(
                v -> {
                    Intent intent=new Intent(v.getContext(),item.getActivityClass());
                    v.getContext().startActivity(intent);
                }
        );




    }

    public int getItemCount() {
        return list.size();
    }










    static class ViewHolder extends RecyclerView.ViewHolder {
        ImageView image;
        TextView title;
        TextView text;


        public  ViewHolder(View itemView) {
            super(itemView);

            image=itemView.findViewById(R.id.imageView_card_item);
            title=itemView.findViewById(R.id.textView_title_card_item);
            text=itemView.findViewById(R.id.textView_text_card_item);

        }


    }
}