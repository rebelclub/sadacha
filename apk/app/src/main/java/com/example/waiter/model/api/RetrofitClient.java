package com.example.waiter.model.api;

import com.example.waiter.config.RestaurantConfig;

import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;
import okhttp3.OkHttpClient;
import java.util.concurrent.TimeUnit;

public class RetrofitClient {

    private static RetrofitClient instance = null;
    private Api myApi;

        private RetrofitClient() {
        OkHttpClient okHttpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)  // Server 40s timeout uchun
            .readTimeout(30, TimeUnit.SECONDS)     // Uzoq operatsiyalar uchun
            .writeTimeout(30, TimeUnit.SECONDS)    // Katta ma'lumotlar uchun
            .build();

        Retrofit retrofit = new Retrofit.Builder()
            .baseUrl(RestaurantConfig.API_BASE_URL)
            .addConverterFactory(GsonConverterFactory.create())
            .client(okHttpClient)
            .build();
        myApi = retrofit.create(Api.class);
        }

    public static synchronized RetrofitClient getInstance() {
        if (instance == null) {
            instance = new RetrofitClient();
        }
        return instance;
    }

    public Api getMyApi() {
        return myApi;
    }
}
