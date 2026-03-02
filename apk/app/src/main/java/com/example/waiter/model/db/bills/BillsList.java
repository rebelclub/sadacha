package com.example.waiter.model.db.bills;

import com.example.waiter.model.db.login.Login;
import com.google.gson.annotations.SerializedName;

import java.util.ArrayList;
import java.util.List;

public class BillsList {

    @SerializedName("bills")
    private ArrayList<Bills> bills;

    @SerializedName("SUMM")
    private String SUMM;

    public BillsList(ArrayList<Bills> bills, String SUMM) {
        this.bills = bills;
        this.SUMM = SUMM;
    }

    public ArrayList<Bills> getBillsList() {
        return this.bills;
    }

    public void setBillsList(ArrayList<Bills> bills) {
        this.bills = bills;
    }

    public String getSUMM() {
        return SUMM;
    }

    public void setSUMM(String SUMM) {
        this.SUMM = SUMM;
    }

}
