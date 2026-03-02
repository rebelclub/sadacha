package com.example.waiter.model.db.bills;

import com.google.gson.annotations.SerializedName;

import java.io.Serializable;
import java.lang.Integer;
import java.lang.String;
import java.util.List;

public class Bills implements Serializable {

  @SerializedName("BLUDID")
  private Integer BLUDID;

  @SerializedName("NAIM")
  private String NAIM;

  @SerializedName("PRICE")
  private Integer PRICE;

  @SerializedName("SUM")
  private Double SUM;

  @SerializedName("TYPE")
  private Integer TYPE;

  public Bills(Integer BLUDID, String NAIM, Integer PRICE, Double SUM, Integer TYPE) {
    this.BLUDID = BLUDID;
    this.NAIM = NAIM;
    this.PRICE = PRICE;
    this.SUM = SUM;
    this.TYPE = TYPE;
  }

  public Integer getBLUDID() {
    return this.BLUDID;
  }

  public void setBLUDID(Integer BLUDID) {
    this.BLUDID = BLUDID;
  }

  public String getNAIM() {
    return this.NAIM;
  }

  public void setNAIM(String NAIM) {
    this.NAIM = NAIM;
  }

  public Integer getPRICE() {
    return this.PRICE;
  }

  public void setPRICE(Integer PRICE) {
    this.PRICE = PRICE;
  }

  public Double getSUM() {
    return this.SUM;
  }

  public void setSUM(Double SUM) {
    this.SUM = SUM;
  }

  public Integer getTYPE() {
    return this.TYPE;
  }

  public void setTYPE(Integer TYPE) {
    this.TYPE = TYPE;
  }
}
