package com.example.waiter.model.db.update_order;

import java.io.Serializable;
import java.lang.String;
import java.util.ArrayList;
import java.util.List;

public class UpdateOrder {
  private String userid;
  private String username;
  private String tableid;
  private String schyotid;
  private String orderid;
  private String openedT;
  private ArrayList<Order> order;
  private String request_id;  // Dublikatlarni oldini olish uchun

  public UpdateOrder(String schyotid,String orderid, String tableid, String userid,  String username, String openedT, ArrayList<Order> order) {
    this.schyotid = schyotid;
    this.orderid = orderid;
    this.tableid = tableid;
    this.userid = userid;
    this.username = username;
    this.openedT = openedT;
    this.order = order;
  }

  public String getOrderid() {
    return orderid;
  }

  public void setOrderid(String orderid) {
    this.orderid = orderid;
  }

  public String getUsername() {
    return username;
  }

  public void setUsername(String username) {
    this.username = username;
  }

  public String getOpenedT() {
    return openedT;
  }

  public void setOpenedT(String openedT) {
    this.openedT = openedT;
  }

  public String getSchyotid() {
    return this.schyotid;
  }

  public void setSchyotid(String schyotid) {
    this.schyotid = schyotid;
  }

  public String getTableid() {
    return this.tableid;
  }

  public void setTableid(String tableid) {
    this.tableid = tableid;
  }

  public String getUserid() {
    return this.userid;
  }

  public void setUserid(String userid) {
    this.userid = userid;
  }

  public ArrayList<Order> getOrder() {
    return this.order;
  }

  public void setOrder(ArrayList<Order> order) {
    this.order = order;
  }

  public String getRequest_id() {
    return this.request_id;
  }

  public void setRequest_id(String request_id) {
    this.request_id = request_id;
  }

  public static class Order {
    private String coment;

    private String kolvo;

    private String idblud;

    public Order(String coment, String kolvo, String idblud) {
      this.coment = coment;
      this.kolvo = kolvo;
      this.idblud = idblud;
    }

    public String getComent() {
      return this.coment;
    }

    public void setComent(String coment) {
      this.coment = coment;
    }

    public String getKolvo() {
      return this.kolvo;
    }

    public void setKolvo(String kolvo) {
      this.kolvo = kolvo;
    }

    public String getIdblud() {
      return this.idblud;
    }

    public void setIdblud(String idblud) {
      this.idblud = idblud;
    }
  }
}
