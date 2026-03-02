package com.example.waiter.model.db.userstats;

import com.google.gson.annotations.SerializedName;

public class UserStats {

    @SerializedName("userid")
    private String userId;

    @SerializedName("orders_count")
    private long ordersCount;

    @SerializedName("sales_sum")
    private double salesSum;

    @SerializedName("service10_sum")
    private double service10Sum;

    @SerializedName("service7_sum")
    private double service7Sum;

    public String getUserId() {
        return userId;
    }

    public long getOrdersCount() {
        return ordersCount;
    }

    public double getSalesSum() {
        return salesSum;
    }

    public double getService10Sum() {
        return service10Sum;
    }

    public double getService7Sum() {
        return service7Sum;
    }
}
