package com.example.waiter.model.db.tables;

import com.google.gson.annotations.SerializedName;

public class Tables {

    @SerializedName("STOLID")
    private int stolId;

    @SerializedName("ISKABINA")
    private int isKabina;

    @SerializedName("ISACTIVE")
    private int isActive;

    @SerializedName("NAIM")
    private String naim;

    @SerializedName("STATUS")
    private String status;

    @SerializedName("DISPLAYNUM")
    private int displayNum;

    public Tables(int stolId, int isKabina, int isActive, String naim, String status, int displayNum) {
        this.stolId = stolId;
        this.isKabina = isKabina;
        this.isActive = isActive;
        this.naim = naim;
        this.status = status;
        this.displayNum = displayNum;
    }

    public int getStolId() {
        return stolId;
    }

    public void setStolId(int stolId) {
        this.stolId = stolId;
    }

    public int getIsKabina() {
        return isKabina;
    }

    public void setIsKabina(int isKabina) {
        this.isKabina = isKabina;
    }

    public int getIsActive() {
        return isActive;
    }

    public void setIsActive(int isActive) {
        this.isActive = isActive;
    }

    public String getNaim() {
        return naim;
    }

    public void setNaim(String naim) {
        this.naim = naim;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public int getDisplayNum() {
        return displayNum;
    }

    public void setDisplayNum(int displayNum) {
        this.displayNum = displayNum;
    }
}
