package com.example.waiter;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import com.example.waiter.util.ErrorHandler;

import com.example.waiter.model.api.RetrofitClient;
import com.example.waiter.model.db.login.Login;
import com.example.waiter.util.ErrorString;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;


public class MainActivity extends Activity {
    // Track last Retrofit call for cleanup
    private Call<Login> lastLoginCall;
    
    public static final String EXTRA_USER_ID = "uz.software.raa.user_id";
    public static final String EXTRA_USER_NAME = "uz.software.raa.user_name";
    public static final String EXTRA_USER_TYPE = "uz.software.raa.user_type";
    private EditText ed = null;
    private int userId = 0;
    private String userName = "";
    private Integer userType = 1;
    private static long backPressed = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        this.ed = (EditText) findViewById(R.id.passwEditText);

    }

    public void onClickEnterButton(View view) {
        String password = this.ed.getText().toString();
        if (!password.isEmpty()) {
            // Cancel previous error before showing a new one
            ErrorHandler.cancelAll();
            // Cancel previous call if still running
            if (lastLoginCall != null && !lastLoginCall.isExecuted() && !lastLoginCall.isCanceled()) {
                lastLoginCall.cancel();
            }
            lastLoginCall = RetrofitClient.getInstance().getMyApi().getUserData(password);
            // Clear password from EditText for security
            this.ed.setText("");
            lastLoginCall.enqueue(new Callback<Login>() {
                @Override
                public void onResponse(Call<Login> call, Response<Login> response) {
                    if (response.body() == null){
                        ErrorHandler.cancelAll();
                        ErrorHandler.showError(MainActivity.this, ErrorString.Error_Password);
                        // Parol maydoniga fokusni qaytarish va ochiq qilish
                        ed.setText("");
                        ed.requestFocus();
                        return;
                    }
                    Login myheroList = response.body();
                    if (myheroList.getUser() == null || myheroList.getUser().isEmpty()) {
                        ErrorHandler.cancelAll();
                        ErrorHandler.showError(MainActivity.this, ErrorString.Error_Password);
                        ed.setText("");
                        ed.requestFocus();
                        return;
                    }
                    Login.User[] oneHeroes = new Login.User[myheroList.getUser().size()];
                    for (int i = 0; i < myheroList.getUser().size(); i++) {
                        oneHeroes[i] = myheroList.getUser().get(i);
                    }
                    if (oneHeroes[0].getISACTIVE() == 1){
                        userId = oneHeroes[0].getUSERID();
                        userName = oneHeroes[0].getUSERNAIM();
                        userType = (oneHeroes[0].getWORKERID() == 1) ? 1 : 0;
                        next();
                    }

                }

                @Override
                public void onFailure(Call<Login> call, Throwable t) {
                    ErrorHandler.showError(MainActivity.this, ErrorString.Error_Users);
                }

            });

        }
    }

    private void next(){
        Intent i2 = new Intent(this, SummActivity.class);
        i2.putExtra(EXTRA_USER_ID, this.userId);
        i2.putExtra(EXTRA_USER_NAME, this.userName);
        i2.putExtra(EXTRA_USER_TYPE, this.userType);
        startActivity(i2);
        finish();
    }

    @Override
    public void onBackPressed() {
        if (backPressed + 2500 > System.currentTimeMillis()) {
            finish();
        } else {
            ErrorHandler.showError(this, "Нажмите еще раз чтобы выйти");
        }
        backPressed = System.currentTimeMillis();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Cancel Toast
        ErrorHandler.cancelAll();
        // Cancel Retrofit call if running
        if (lastLoginCall != null && !lastLoginCall.isCanceled()) {
            lastLoginCall.cancel();
        }
    }

}
