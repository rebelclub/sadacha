
package com.example.waiter.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.example.waiter.R;
import com.example.waiter.Order;
import com.example.waiter.config.RestaurantConfig;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;

/**
 * RecyclerView Adapter for orders list
 * Replaces old ListView with SimpleAdapter
 */
public class OrdersRecyclerAdapter extends RecyclerView.Adapter<OrdersRecyclerAdapter.OrderViewHolder> {
            /**
             * Returns the Order at the given adapter position
             */
            public Order getOrderAt(int position) {
                if (orderList != null && position >= 0 && position < orderList.size()) {
                    return orderList.get(position);
                }
                return null;
            }
        // ItemClickListener interfeysi
        public interface OnItemClickListener {
            void onItemClick(Order order, int position);
        }
    private List<Order> orderList;
    private Context context;
    private OnItemClickListener itemClickListener;
    private DecimalFormat df;

    public OrdersRecyclerAdapter(Context context, List<Order> orderList) {
        this.context = context;
        this.orderList = orderList;
        DecimalFormatSymbols symbols = new DecimalFormatSymbols();
        symbols.setDecimalSeparator(',');
        symbols.setGroupingSeparator(' ');
        this.df = new DecimalFormat("#,##0", symbols);
    }

    /**
     * Update adapter with new order list using DiffUtil
     */
    public void updateOrders(List<Order> newOrderList) {
        androidx.recyclerview.widget.DiffUtil.DiffResult diffResult = androidx.recyclerview.widget.DiffUtil.calculateDiff(new androidx.recyclerview.widget.DiffUtil.Callback() {
            List<Order> oldList = OrdersRecyclerAdapter.this.orderList;
            @Override
            public int getOldListSize() { return oldList.size(); }
            @Override
            public int getNewListSize() { return newOrderList.size(); }
            @Override
            public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                return oldList.get(oldItemPosition).getAllOrderID() == newOrderList.get(newItemPosition).getAllOrderID();
            }
            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                Order o = oldList.get(oldItemPosition);
                Order n = newOrderList.get(newItemPosition);
                return o.getAllOrderID() == n.getAllOrderID()
                    && o.getOrderId() == n.getOrderId()
                    && o.getStol() == n.getStol()
                    && o.getSumma() == n.getSumma()
                    && java.util.Objects.equals(o.getOtkrit(), n.getOtkrit())
                    && java.util.Objects.equals(o.getZakrit(), n.getZakrit())
                    && java.util.Objects.equals(o.getUserId(), n.getUserId());
            }
        });
        OrdersRecyclerAdapter.this.orderList.clear();
        OrdersRecyclerAdapter.this.orderList.addAll(newOrderList);
        diffResult.dispatchUpdatesTo(OrdersRecyclerAdapter.this);
    }

    @NonNull
    @Override
    public OrderViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.orderitem, parent, false);
        return new OrderViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull OrderViewHolder holder, int position) {
        Order order = orderList.get(position);
        
        holder.tvOrderNum.setText(String.valueOf(order.getOrderId()));
        holder.tvStol.setText(RestaurantConfig.formatTableDisplay(order.getStol()));
        holder.tvOtkrit.setText(order.getOtkrit());
        holder.tvZakrit.setText(order.getZakrit());
        holder.tvSumma.setText(formatMoney(order.getSumma()));
        
        // Set text color for first 3 columns to black
        holder.tvOrderNum.setTextColor(0xFF000000);  // Black
        holder.tvStol.setTextColor(0xFF000000);      // Black
        holder.tvOtkrit.setTextColor(0xFF000000);    // Black
        
        // Set color for closed orders (4th column)
        if (order.getZakrit().compareTo("24:00") == 0) {
            holder.tvZakrit.setTextColor(0xFFFFFFFF);  // White text
            holder.tvZakrit.setBackgroundColor(0xFF2196F3);  // Blue background
        } else {
            holder.tvZakrit.setTextColor(0xFF000000);  // Black text
            holder.tvZakrit.setBackgroundColor(0x00000000);  // Transparent (no background)
        }
        
        // Set click listener
        holder.itemView.setOnClickListener(v -> {
            if (itemClickListener != null) {
                itemClickListener.onItemClick(order, position);
            }
        });

        // Long click listener for popup menu
        holder.itemView.setOnLongClickListener(v -> {
            android.widget.PopupMenu popup = new android.widget.PopupMenu(context, v);
            popup.getMenu().add("Печать");
            popup.setOnMenuItemClickListener(item -> {
                if (item.getTitle().equals("Печать")) {
                    if (context instanceof com.example.waiter.SummActivity) {
                        // Pass allOrderID as sid
                        ((com.example.waiter.SummActivity) context).printOrderFromAdapter(order.getAllOrderID());
                    }
                    return true;
                }
                return false;
            });
            popup.show();
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return orderList != null ? orderList.size() : 0;
    }

    public void setOnItemClickListener(OnItemClickListener listener) {
        this.itemClickListener = listener;
    }

    /**
     * Format money with proper formatting
     */
    private String formatMoney(double money) {
        if (money == 0) {
            return "0";
        }
        return df.format(money);
    }

    /**
     * ViewHolder pattern for efficient view recycling
     */
    public static class OrderViewHolder extends RecyclerView.ViewHolder {
        TextView tvOrderNum;
        TextView tvStol;
        TextView tvOtkrit;
        TextView tvZakrit;
        TextView tvSumma;

        public OrderViewHolder(@NonNull View itemView) {
            super(itemView);
            tvOrderNum = itemView.findViewById(R.id.tvOrderNum);
            tvStol = itemView.findViewById(R.id.tvStol);
            tvOtkrit = itemView.findViewById(R.id.tvOtkrit);
            tvZakrit = itemView.findViewById(R.id.tvZakrit);
            tvSumma = itemView.findViewById(R.id.tvSumma);
        }
    }
}
