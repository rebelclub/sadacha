package com.example.waiter;

import android.content.Context;
import android.os.Build;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.util.ArrayList;

public class ZakazAdapter extends ArrayAdapter<Zakaz> {
    public void setData(ArrayList<Zakaz> newZakazs) {
        zakazs.clear();
        zakazs.addAll(newZakazs);
        notifyDataSetChanged();
    }

    interface OnCommentClickListener{
        void onCommentClick(Zakaz zakaz, int position);
    }

    interface OnItemClickListener{
        void onItemClickListener(int position);
    }

    private final OnCommentClickListener onCommentClickListener;
    private final OnItemClickListener onItemClickListener;

    private final Context context;
    private final LayoutInflater inflater;
    private final ArrayList<Zakaz> zakazs;

    ZakazAdapter(Context context, ArrayList<Zakaz> zakazs, OnCommentClickListener onClickListener, OnItemClickListener onItemClickListener ) {
        super(context,0,zakazs);
        this.context = context;
        this.onCommentClickListener = onClickListener;
        this.onItemClickListener = onItemClickListener;
        this.zakazs = zakazs;
        this.inflater = LayoutInflater.from(context);
    }

    // ViewHolder pattern - memory optimizatsiyasi
    static class ViewHolder {
        TextView tvzNN_new, tvzNaim_new, tvzKolvo_new, tvzSumm_new, tvzComment_new;
        ImageView tvzEditComment_new;
    }

    @RequiresApi(api = Build.VERSION_CODES.M)
    @NonNull
    @Override
    public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
        ViewHolder holder;
        View currentItemView = convertView;

        if (currentItemView == null) {
            currentItemView = inflater.inflate(R.layout.zakazitem_new, parent, false);
            holder = new ViewHolder();
            holder.tvzNN_new = currentItemView.findViewById(R.id.tvzNN_new);
            holder.tvzNaim_new = currentItemView.findViewById(R.id.tvzNaim_new);
            holder.tvzKolvo_new = currentItemView.findViewById(R.id.tvzKolvo_new);
            holder.tvzSumm_new = currentItemView.findViewById(R.id.tvzSumm_new);
            holder.tvzComment_new = currentItemView.findViewById(R.id.tvzComment_new);
            holder.tvzEditComment_new = currentItemView.findViewById(R.id.tvzEditComment_new);
            currentItemView.setTag(holder);
        } else {
            holder = (ViewHolder) currentItemView.getTag();
        }

        Zakaz zakaz = getItem(position);

        Integer printed = zakaz.getZakazPrinted();
        String name = zakaz.getZakazNaim();
        String nn = String.valueOf(zakaz.getZakazNN());
        
        // type=0 bo'lsa butun son (1), type=1 bo'lsa formatlangan o'nlik (0.9, 1.25)
        String count;
        if (zakaz.getmZakazType() == 0) {
            count = String.valueOf((int) zakaz.getZakazKolvo());
        } else {
            count = SchetActivity.formatKolvo(zakaz.getZakazKolvo());
        }
        
        Double summ = (zakaz.getZakazSumm());

        assert zakaz != null;

        if (printed == 0){
            holder.tvzNN_new.setText(nn);
            holder.tvzNN_new.setTextColor(context.getColor(R.color.black));
            holder.tvzNN_new.setBackgroundColor(context.getColor(R.color.white));
        }
        if (printed == 1){
            holder.tvzNN_new.setText(nn);
            holder.tvzNN_new.setTextColor(context.getColor(R.color.white));
            holder.tvzNN_new.setBackgroundColor(context.getColor(R.color.red));
        }

        // Kommentlarni ko'rsatish
        String commentStr = zakaz.getmZakazComment();
        if (printed == 0 && commentStr != null && !commentStr.trim().isEmpty() && !commentStr.trim().equalsIgnoreCase("empty")) {
            holder.tvzComment_new.setVisibility(View.VISIBLE);
            holder.tvzComment_new.setText(commentStr);
        } else {
            holder.tvzComment_new.setVisibility(View.GONE);
        }

        holder.tvzNaim_new.setText(name);
        holder.tvzKolvo_new.setText(count);
        holder.tvzSumm_new.setText(SchetActivity.formatMoney(summ));

        currentItemView.setOnClickListener(v -> onItemClickListener.onItemClickListener(position));
        holder.tvzEditComment_new.setOnClickListener(v -> onCommentClickListener.onCommentClick(zakaz, position));

        return currentItemView;
    }
}
