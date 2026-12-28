package com.harsh.pdfstudio.adapter;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.pdf.PdfRenderer;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.util.LruCache;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.ui.ImageViewActivity;
import com.harsh.pdfstudio.utils.GenerateBitmapFromPDF;
import com.harsh.pdfstudio.utils.PdfRendererLock;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class Split_PDF_Adap_1 extends RecyclerView.Adapter<Split_PDF_Adap_1.ViewHolder> {

        private final ArrayList<Integer> pages;
        private final PdfRenderer pdfRenderer;

        private final GenerateBitmapFromPDF renderBitmap=new GenerateBitmapFromPDF();

         private final LruCache<Integer, Bitmap> bitmapCache;
         private final ExecutorService executors = Executors.newSingleThreadExecutor();
         private final Handler handler = new Handler(Looper.getMainLooper());
         private volatile boolean isShutdown = false;



        public Split_PDF_Adap_1(ArrayList<Integer> list,PdfRenderer renderer){
            this.pdfRenderer=renderer;
            this.pages=list;


            int maxMemory = (int) (Runtime.getRuntime().maxMemory() / 1024);

            int cacheSize = maxMemory / 8;

            bitmapCache = new LruCache<Integer, Bitmap>(cacheSize) {

                @Override
                protected int sizeOf(Integer key, Bitmap bitmap) {
                    return bitmap.getByteCount() / 1024;
                }
            };

        }


        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent,int viewType){
            View v= LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.split_pdf_page_item_preview,parent,false);

            return new ViewHolder(v);

        }

        @Override

        public void onBindViewHolder(ViewHolder holder,int position){

            holder.pageNo.setText(String.valueOf(pages.get(position)));

            int pageNumber = pages.get(position);
            int pageIndex = pageNumber - 1;

            long generation = ++holder.renderGeneration;
            cancelPendingTask(holder);

            Bitmap cached = bitmapCache.get(pageIndex);

            if (cached != null && !cached.isRecycled()) {
                holder.pdfPage.setImageBitmap(cached);
                holder.progressBar.setVisibility(View.GONE);
                return;
            }

            holder.pdfPage.setImageDrawable(null);
            holder.progressBar.setVisibility(View.VISIBLE);
            holder.progressBar.bringToFront();

            if (!isShutdown && !executors.isShutdown()
                    && pdfRenderer != null && !PdfRendererLock.isClosed(pdfRenderer)) {
                try {
                    holder.pendingTask = executors.submit(() -> {
                        if (isShutdown || holder.renderGeneration != generation
                                || PdfRendererLock.isClosed(pdfRenderer)) {
                            return;
                        }

                        final float density = holder.pdfPage.getResources().getDisplayMetrics().density;
                        final int targetShortSidePx = Math.max(600, Math.round(240f * density));
                        Bitmap imgBitmap;
                        try {
                            imgBitmap = renderBitmap.renderPageForPreview(pageIndex, pdfRenderer, targetShortSidePx);
                        } catch (Exception e) {
                            imgBitmap = null;
                        }

                        if (isShutdown || holder.renderGeneration != generation) {
                            return;
                        }

                        if (imgBitmap != null && !imgBitmap.isRecycled()) {
                            bitmapCache.put(pageIndex, imgBitmap);
                        }

                        final Bitmap finalBitmap = imgBitmap;
                        handler.post(() -> {
                            if (isShutdown || holder.renderGeneration != generation) {
                                return;
                            }
                            int pos = holder.getBindingAdapterPosition();
                            if (pos == RecyclerView.NO_POSITION || pos >= pages.size()) return;

                            int currentPageIndex = pages.get(pos) - 1;
                            if (currentPageIndex == pageIndex) {
                                if (finalBitmap != null && !finalBitmap.isRecycled()) {
                                    holder.pdfPage.setImageBitmap(finalBitmap);
                                } else {
                                    holder.pdfPage.setImageDrawable(null);
                                }
                                holder.progressBar.setVisibility(View.GONE);
                            }
                        });
                    });
                } catch (java.util.concurrent.RejectedExecutionException ignored) {
                    holder.progressBar.setVisibility(View.GONE);
                }
            } else {
                holder.progressBar.setVisibility(View.GONE);
            }

//            holder.pdfPage.setOnClickListener(v -> {
//                Intent intent=new Intent(holder.pdfPage.getContext(), ImageViewActivity.class);
//                intent.putExtra()
//                holder.pdfPage.getContext().startActivity(intent);
//
//            });



        }

        @Override

        public int getItemCount(){
            return pages.size();
        }

        @Override
        public void onViewRecycled(@NonNull ViewHolder holder) {
            holder.renderGeneration++;
            cancelPendingTask(holder);
            holder.pdfPage.setImageDrawable(null);
            holder.progressBar.setVisibility(View.GONE);
            super.onViewRecycled(holder);
        }

        private void cancelPendingTask(ViewHolder holder) {
            if (holder.pendingTask != null) {
                holder.pendingTask.cancel(true);
                holder.pendingTask = null;
            }
        }

        public void shutdown() {
            if (isShutdown) {
                return;
            }
            isShutdown = true;
            handler.removeCallbacksAndMessages(null);
            executors.shutdownNow();
            bitmapCache.evictAll();
        }



    public class ViewHolder extends RecyclerView.ViewHolder {

            ImageView pdfPage;
            TextView  pageNo;

            FrameLayout progressBar;
            long renderGeneration = 0L;
            Future<?> pendingTask;

        public ViewHolder( @NonNull View v) {

            super(v);

            pdfPage=v.findViewById(R.id.pdf_page_imageview);
            pageNo=v.findViewById(R.id.pageNo);
            progressBar=v.findViewById(R.id.progressBar);

        }
    }

}
