package com.example.waiter.model.api;
import com.example.waiter.config.RestaurantConfig;
import com.example.waiter.model.db.update_order.UpdateOrder;
import com.example.waiter.model.db.bills.BillsList;
import com.example.waiter.model.db.foods.Foods;
import com.example.waiter.model.db.login.Login;
import com.example.waiter.model.db.new_order.NewOrders;
import com.example.waiter.model.db.orders.Orders;
import com.example.waiter.model.db.tables.Tables;
import com.example.waiter.model.db.userstats.UserStats;
import java.util.ArrayList;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.Query;

public interface Api {

    @GET("print-order")
    Call<Object> printOrder(@Query("sid") int sid);
    
    @GET("login/user")
    Call<Login> getUserData(@Query("password") String password);

    @GET("orders")
    Call<ArrayList<Orders>> getUserOrders(@Query("userid") String userId,@Query("username") String userName);

    @GET("orders")
    Call<ArrayList<Orders>> getUserOrdersMode(@Query("userid") String userId, @Query("username") String userName, @Query("mode") String mode);

    @GET("check-table")
    Call<String> getTableCheck(@Query("tableid") String tableId);

    @GET("bills")
    Call<ArrayList<BillsList>> getBills(@Query("orderid") Integer orderId,@Query("id") Integer id, @Query("tableid") Integer tableId);

    @GET("foods/department")
    Call<ArrayList<Foods>> getFoods(@Query("bludsotdel") Integer bludsOtdel);


    @POST("new-order")
    Call<NewOrders> createNewOrder(@Body NewOrders newOrders);

    @POST("update-order")
    Call<UpdateOrder> updateOrder(@Body UpdateOrder updateOrder);


    @GET("check-using")
    Call<String> getCheckUsing();


    @GET("tables")
    Call<ArrayList<Tables>> getTables(@Query("tableType") int tableType);

    @GET("comments")
    Call<ArrayList<Comment>> getComments();

    @GET("user-stats")
    Call<UserStats> getUserStats(@Query("userid") String userId);
}
