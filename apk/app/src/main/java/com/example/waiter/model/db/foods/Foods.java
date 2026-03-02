package com.example.waiter.model.db.foods;

import com.google.gson.annotations.SerializedName;

import java.io.Serializable;
import java.lang.Integer;
import java.lang.String;

public class Foods implements Serializable {

  @SerializedName("BLUDID")
  private Integer BLUDID;

  @SerializedName("NAIM")
  private String NAIM;

  @SerializedName("PRICE")
  private Integer PRICE;

  @SerializedName("TYPE")
  private Integer TYPE;

  @SerializedName("OTDELID")
  private Integer OTDELID;

  public Foods(Integer BLUDID, String NAIM, Integer PRICE, Integer TYPE) {
    this.BLUDID = BLUDID;
    this.NAIM = NAIM;
    this.PRICE = PRICE;
    this.TYPE = TYPE;
  }

  public Foods(Integer BLUDID, String NAIM, Integer PRICE, Integer TYPE, Integer OTDELID) {
    this.BLUDID = BLUDID;
    this.NAIM = NAIM;
    this.PRICE = PRICE;
    this.TYPE = TYPE;
    this.OTDELID = OTDELID;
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

  public Integer getTYPE() {
    return this.TYPE;
  }

  public void setTYPE(Integer TYPE) {
    this.TYPE = TYPE;
  }

  public Integer getOTDELID() {
    return this.OTDELID;
  }

  public void setOTDELID(Integer OTDELID) {
    this.OTDELID = OTDELID;
  }
}
