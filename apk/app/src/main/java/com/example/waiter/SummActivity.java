package com.example.waiter;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.AdapterView;
import android.widget.AdapterView.OnItemClickListener;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.SimpleAdapter;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.Nullable;
import com.google.android.material.snackbar.Snackbar;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.DividerItemDecoration;

import com.example.waiter.adapter.OrdersRecyclerAdapter;
import com.example.waiter.config.RestaurantConfig;
import com.example.waiter.model.api.RetrofitClient;
import com.example.waiter.model.db.login.Login;
import com.example.waiter.model.db.orders.Orders;
import com.example.waiter.model.db.userstats.UserStats;
import com.example.waiter.util.ErrorString;
import com.example.waiter.util.InputValidator;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class SummActivity extends Activity {
                @Override
                protected void onActivityResult(int requestCode, int resultCode, Intent data) {
                    super.onActivityResult(requestCode, resultCode, data);
                    if (resultCode == Activity.RESULT_OK) {
                        // Set isNew based on whether it's a new order (scrollToTop extra)
                        isNew = data.getBooleanExtra("scrollToTop", false);
                        // Refresh and let reDrawOrders use isNew for scrolling decision
                        getServAnswer();
                    }
                    // Clear table number when SchetActivity closes
                    edTableNumber.setText("");
                }
        // Long click print handler for adapter
        public void printOrderFromAdapter(int allOrderID) {
            // Retrofit API call to /print-order with sid
            RetrofitClient.getInstance().getMyApi().printOrder(allOrderID).enqueue(new Callback<Object>() {
                @Override
                public void onResponse(Call<Object> call, Response<Object> response) {
                    if (response.isSuccessful()) {
                        Toast.makeText(SummActivity.this, "Печать отправлена", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(SummActivity.this, "Ошибка печати", Toast.LENGTH_SHORT).show();
                    }
                }
                @Override
                public void onFailure(Call<Object> call, Throwable t) {
                    Toast.makeText(SummActivity.this, "Ошибка соединения", Toast.LENGTH_SHORT).show();
                }
            });
        }
    // Toast uchun (faqat oxirgi Toast chiqadi)
    private Toast currentToast = null;
    // Track last Retrofit calls for cleanup
    private Call<ArrayList<Orders>> lastOrdersCall;
    private Call<String> lastCheckUsingCall;
    private Call<String> lastTableCheckCall;
    private Call<UserStats> lastUserStatsCall;
    public static final String EXTRA_IS_CLOSED = "uz.software.raa.is_closed";
    public static final String EXTRA_SCHET_ID = "uz.software.raa.schet_id";
    public static final String EXTRA_STOL_NUM = "uz.software.raa.stol_num";
    public static final String EXTRA_USER_ID1 = "uz.software.raa.user_id";

    // Unified error display
    private void showError(String message) {
        if (currentToast != null) {
            currentToast.cancel();
        }
        currentToast = Toast.makeText(this, message, Toast.LENGTH_SHORT);
        currentToast.show();
    }
    
    final String AT_ORDER_ID = "orderIDAttr";
    final String AT_ORDER_OTKRIT = "orderOtkritAttr";
    final String AT_ORDER_STOL = "orderStolAttr";
    final String AT_ORDER_SUMM = "orderSummAttr";
    final String AT_ORDER_ZAKRIT = "orderZakritAttr";
    private Button btn = null;
    private Button btnRefresh = null;
    private TextView infOrdersCount = null;
    private TextView infOrdersSum = null;
    private EditText edTableNumber = null;
    private OrdersArr orders;

    private String orderId = "";
    ArrayList<Orders> orderList = new ArrayList<>();
    private RecyclerView ordersRecyclerView;
    private OrdersRecyclerAdapter ordersAdapter;

    private ProgressBar progressBar;
    private TextView ttl = null;
    private int userId = 0;
    private int userType = 0;
    private int selectedTableNum = -1; // Stored table number for "С Собой" button
    private boolean openTableSelectOnSuccess = false; // Flag to open TableSelectActivity on getUsing success
//    public static int userId = 0;
    private String userName = "";

    // Yangi shyot ochilayotganini belgilovchi global flag
    private boolean isNew = false;

    // Stol filter by TYPE (text prefix, not by numeric ID)
    // null => no filter (show all)
    // "Кабина" => show only cabins
    // "Стол" => show only tables
    // "С собой" => show only takeaway
    private String stolTypeFilter = null;

    // If set, filters by exact table display text
    private String stolExactDisplayText = null;

    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.summary);

        setupStolFilter();

        this.userId = getIntent().getIntExtra(MainActivity.EXTRA_USER_ID, 1);
        this.userType = getIntent().getIntExtra(MainActivity.EXTRA_USER_TYPE, 1);
        this.userName = getIntent().getStringExtra(MainActivity.EXTRA_USER_NAME);
        this.btn = (Button) findViewById(R.id.newOrderButton);
        this.btn.setEnabled(false);
        this.btnRefresh = (Button) findViewById(R.id.btnRefresh);
        this.edTableNumber = (EditText) findViewById(R.id.edTableNumber);
        this.infOrdersCount = (TextView) findViewById(R.id.infoOrdersCount);
        this.infOrdersSum = (TextView) findViewById(R.id.infoOrdersSum);

        // Add click listener to edTableNumber to open SchetActivity
        this.edTableNumber.setOnClickListener(v -> {
            String tableNumStr = edTableNumber.getText().toString().trim();
            if (!tableNumStr.isEmpty()) {
                try {
                    int tableNum = Integer.parseInt(tableNumStr);
                    // Find order with this table number and open it
                    if (ordersAdapter != null) {
                        for (int i = 0; i < ordersAdapter.getItemCount(); i++) {
                            Order order = ordersAdapter.getOrderAt(i);
                            if (order != null && order.getStol() == tableNum) {
                                // Found matching order, open SchetActivity
                                isNew = false;
                                int schetId = order.getAllOrderID();
                                int isClosed = order.getZakrit().compareTo("24:00") == 0 ? 0 : 1;
                                Intent i2 = new Intent(SummActivity.this, SchetActivity.class);
                                i2.putExtra(MainActivity.EXTRA_USER_ID, SummActivity.this.userId);
                                i2.putExtra(MainActivity.EXTRA_USER_TYPE, SummActivity.this.userType);
                                i2.putExtra(MainActivity.EXTRA_USER_NAME, SummActivity.this.userName);
                                i2.putExtra(SummActivity.EXTRA_SCHET_ID, schetId);
                                i2.putExtra("orderId", order.getOrderId());
                                i2.putExtra(SummActivity.EXTRA_STOL_NUM, tableNum);
                                i2.putExtra(SummActivity.EXTRA_IS_CLOSED, isClosed);
                                startActivityForResult(i2, 1001);
                                break;
                            }
                        }
                    }
                } catch (NumberFormatException e) {
                    showError("Неверный номер стола!");
                }
            }
        });

        // Add text watcher to limit table number to max 400
        this.edTableNumber.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(android.text.Editable s) {
                if (!s.toString().isEmpty()) {
                    try {
                        int value = Integer.parseInt(s.toString());
                        if (value > 400) {
                            edTableNumber.setText("400");
                            edTableNumber.setSelection(edTableNumber.getText().length());
                        }
                    } catch (NumberFormatException ignored) {}
                }
            }
        });

        // Header filters
        this.infOrdersCount.setOnClickListener(v -> loadOrdersWithMode("all"));
        TextView tvOtkritHeader = findViewById(R.id.tvOtkrit);
        if (tvOtkritHeader != null) tvOtkritHeader.setOnClickListener(v -> loadOrdersWithMode("open"));
        TextView tvZakritHeader = findViewById(R.id.tvZakrit);
        if (tvZakritHeader != null) tvZakritHeader.setOnClickListener(v -> loadOrdersWithMode("closed"));
            // Tap on "На сумму" to show aggregated stats
            this.infOrdersSum.setOnClickListener(v -> fetchAndShowUserStats());
        this.orders = new OrdersArr();
        this.ordersRecyclerView = (RecyclerView) findViewById(R.id.ordersListView);
        ordersRecyclerView.setVisibility(View.GONE);
        progressBar = findViewById(R.id.progress_circularS);
        progressBar.setVisibility(View.VISIBLE);

        // Setup RecyclerView with LinearLayoutManager
        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        ordersRecyclerView.setLayoutManager(layoutManager);
        
        // Add divider between rows
        DividerItemDecoration divider = new DividerItemDecoration(this, layoutManager.getOrientation());
        ordersRecyclerView.addItemDecoration(divider);
        
        ordersAdapter = new OrdersRecyclerAdapter(this, new ArrayList<>());
        ordersRecyclerView.setAdapter(ordersAdapter);
        
        // Setup item click listener
        ordersAdapter.setOnItemClickListener((order, position) -> {
            // User opened an existing order from the list -> not a new order
            isNew = false;
            int schetId = order.getAllOrderID();
            int stolNum = order.getStol();
            int isClosed = order.getZakrit().compareTo("24:00") == 0 ? 0 : 1;
            
            Intent i = new Intent(SummActivity.this, SchetActivity.class);
            i.putExtra(MainActivity.EXTRA_USER_ID, this.userId);
            i.putExtra(MainActivity.EXTRA_USER_TYPE, this.userType);
            i.putExtra(MainActivity.EXTRA_USER_NAME, this.userName);
            i.putExtra(SummActivity.EXTRA_SCHET_ID, schetId);
            i.putExtra("orderId", order.getOrderId());
            i.putExtra(SummActivity.EXTRA_STOL_NUM, stolNum);
            i.putExtra(SummActivity.EXTRA_IS_CLOSED, isClosed);
            startActivityForResult(i, 1001);
        });

        btn.setEnabled(true);
        hideKeyboard();

        ttl = (TextView) findViewById(R.id.titleTextView);

        if (userId == 0) {
            ttl.setText("Менеджер:  " + userName);
        }
        if (userId!= 0) {
            ttl.setText("Официант(ка):  " + userName);
        }

        getServAnswer();

    }

    private void loadOrdersWithMode(String mode) {
        // Cancel previous call if still running
        if (lastOrdersCall != null && !lastOrdersCall.isExecuted() && !lastOrdersCall.isCanceled()) {
            lastOrdersCall.cancel();
        }
        if (progressBar != null) progressBar.setVisibility(View.VISIBLE);

        lastOrdersCall = RetrofitClient.getInstance().getMyApi().getUserOrdersMode(
            String.valueOf(userId),
            String.valueOf(userName),
            mode
        );
        lastOrdersCall.enqueue(new Callback<ArrayList<Orders>>() {
            @Override
            public void onResponse(Call<ArrayList<Orders>> call, Response<ArrayList<Orders>> response) {
                if (progressBar != null) progressBar.setVisibility(View.GONE);
                if (response.body() == null) {
                    showErrorToast(ErrorString.Error_Orders);
                    return;
                }

                orderList.clear();
                orderList.addAll(response.body());
                orders.setUpOrders(orderList);
                ordersRecyclerView.setVisibility(View.VISIBLE);
                reDrawOrders();
            }

            @Override
            public void onFailure(Call<ArrayList<Orders>> call, Throwable t) {
                if (progressBar != null) progressBar.setVisibility(View.GONE);
                showErrorToast("Ошибка соединения");
            }
        });
    }

    private void fetchAndShowUserStats() {
        if (lastUserStatsCall != null && !lastUserStatsCall.isExecuted() && !lastUserStatsCall.isCanceled()) {
            lastUserStatsCall.cancel();
        }

        if (progressBar != null) progressBar.setVisibility(View.VISIBLE);
        lastUserStatsCall = RetrofitClient.getInstance().getMyApi().getUserStats(String.valueOf(userId));
        lastUserStatsCall.enqueue(new Callback<UserStats>() {
            @Override
            public void onResponse(Call<UserStats> call, Response<UserStats> response) {
                if (progressBar != null) progressBar.setVisibility(View.GONE);

                if (!response.isSuccessful() || response.body() == null) {
                    showErrorToast("Ошибка получения статистики");
                    return;
                }

                UserStats s = response.body();

                View dialogView = getLayoutInflater().inflate(R.layout.dialog_user_stats, null);
                TextView tvStatOrdersCount = dialogView.findViewById(R.id.tvStatOrdersCount);
                TextView tvStatSalesSum = dialogView.findViewById(R.id.tvStatSalesSum);
                TextView tvStatService10 = dialogView.findViewById(R.id.tvStatService10);
                TextView tvStatService7 = dialogView.findViewById(R.id.tvStatService7);

                if (tvStatOrdersCount != null) tvStatOrdersCount.setText(formatMoney(s.getOrdersCount()));
                if (tvStatSalesSum != null) tvStatSalesSum.setText(formatMoney(s.getSalesSum()));
                if (tvStatService10 != null) tvStatService10.setText(formatMoney(s.getService10Sum()));
                if (tvStatService7 != null) tvStatService7.setText(formatMoney(s.getService7Sum()));

                new AlertDialog.Builder(SummActivity.this)
                    .setTitle("Итоги: " + userName)
                    .setView(dialogView)
                    .setPositiveButton("OK", null)
                    .show();
            }

            @Override
            public void onFailure(Call<UserStats> call, Throwable t) {
                if (progressBar != null) progressBar.setVisibility(View.GONE);
                showErrorToast("Ошибка соединения");
            }
        });
    }

    private void setupStolFilter() {
        TextView stolHeader = findViewById(R.id.tvStol);
        if (stolHeader != null) {
            stolHeader.setOnClickListener(v -> showStolFilterDialog());
        }
    }

    private void showStolFilterDialog() {
        final String[] filterOptions = {
            "Все",
            "С собой",
            "Кабина",
            "Стол"
        };

        int checkedIndex = 0;
        if (stolTypeFilter == null) {
            checkedIndex = 0;
        } else if (stolTypeFilter.equals("С собой")) {
            checkedIndex = 1;
        } else if (stolTypeFilter.equals("Кабина")) {
            checkedIndex = 2;
        } else if (stolTypeFilter.equals("Стол")) {
            checkedIndex = 3;
        }

        new AlertDialog.Builder(this)
            .setTitle("Фильтр по столам")
            .setSingleChoiceItems(filterOptions, checkedIndex, (dialog, which) -> {
                if (which == 0) {
                    // Show all
                    stolTypeFilter = null;
                    stolExactDisplayText = null;
                } else if (which == 1) {
                    // Takeaway
                    stolTypeFilter = "С собой";
                    stolExactDisplayText = null;
                } else if (which == 2) {
                    // Cabins - ask for specific number
                    stolTypeFilter = "Кабина";
                    showTableNumberSearch("Кабина");
                    dialog.dismiss();
                    return;
                } else if (which == 3) {
                    // Tables - ask for specific number
                    stolTypeFilter = "Стол";
                    showTableNumberSearch("Стол");
                    dialog.dismiss();
                    return;
                }
                reDrawOrders();
                dialog.dismiss();
            })
            .setNegativeButton("Отмена", null)
            .show();
    }

    private void showTableNumberSearch(String typePrefix) {
        final EditText input = new EditText(this);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setHint("Номер (пусто = весь тип)");

        new AlertDialog.Builder(this)
            .setTitle("Номер " + typePrefix.toLowerCase())
            .setView(input)
            .setPositiveButton("OK", (dialog, which) -> {
                String raw = input.getText() != null ? input.getText().toString().trim() : "";
                if (raw.isEmpty()) {
                    // Keep type-wide filter
                    stolExactDisplayText = null;
                    reDrawOrders();
                    return;
                }

                int entered;
                try {
                    entered = Integer.parseInt(raw);
                } catch (Exception e) {
                    showError("Неверный номер");
                    return;
                }

                // Set exact display text to filter
                stolExactDisplayText = typePrefix + ": " + entered;
                reDrawOrders();
            })
            .setNegativeButton("Отмена", null)
            .show();
    }

    private boolean matchesSelectedStolType(int tableNumber) {
        // Get the display text for this table number
        String displayText = RestaurantConfig.formatTableDisplay(tableNumber);
        
        if (stolExactDisplayText != null) {
            return displayText.equals(stolExactDisplayText);
        }

        if (stolTypeFilter == null) {
            return true; // No filter, show all
        }

        // Filter by text prefix
        if (stolTypeFilter.equals("С собой")) {
            return displayText.equals("С собой");
        }

        if (stolTypeFilter.equals("Кабина")) {
            return displayText.startsWith("Кабина:");
        }

        if (stolTypeFilter.equals("Стол")) {
            return displayText.startsWith("Стол:");
        }

        return true;
    }

    public void reDrawOrders() {
        if (progressBar != null) progressBar.setVisibility(View.VISIBLE);
        java.util.List<Order> ordersCopy = new java.util.ArrayList<>(orders.getOrders());
        com.example.waiter.config.RestaurantConfig.runInBackground(() -> {
            java.util.List<Order> filtered = new java.util.ArrayList<>();
            for (Order o : ordersCopy) {
                if (o.getAllOrderID() <= 0) continue;
                if (!matchesSelectedStolType(o.getStol())) continue;
                filtered.add(o);
            }
            java.util.Collections.sort(filtered, (o1, o2) -> Integer.compare(o2.getAllOrderID(), o1.getAllOrderID()));
            runOnUiThread(() -> {
                ordersAdapter.updateOrders(filtered);
                if (isNew) {
                    ordersRecyclerView.scrollToPosition(0);
                    // Bir martalik scroll tugagach, flagni o'chiramiz
                    isNew = false;
                }
                if (progressBar != null) progressBar.setVisibility(View.GONE);

                int count = ordersAdapter.getItemCount();
                int sum = 0;
                for (int i = 0; i < count; i++) {
                    Order order = ordersAdapter.getOrderAt(i);
                    if (order != null) {
                        sum += order.getSumma();
                    }
                }
                infOrdersCount.setText("Всего заказов: " + formatMoney(count));
                infOrdersSum.setText("На сумму: " + formatMoney(sum));
                ordersRecyclerView.requestFocus();
            });
        }, null);
    }
    
    /**
     * Table number-ni display-ga moslashtiradi
     */
    private String getTableDisplayName(int tableNum) {
        return RestaurantConfig.formatTableDisplay(tableNum);
    }



    private void showErrorToast(String message) {
        com.example.waiter.util.ErrorHandler.showError(this, message);
    }

    private void showErrorDialog(String message) {
        com.example.waiter.util.ErrorHandler.showError(this, message);
    }

    public void getServAnswer() {
        // Cancel previous call if still running
        if (lastOrdersCall != null && !lastOrdersCall.isExecuted() && !lastOrdersCall.isCanceled()) {
            lastOrdersCall.cancel();
        }
        lastOrdersCall = RetrofitClient.getInstance().getMyApi().getUserOrders(String.valueOf(userId),String.valueOf(userName));
        lastOrdersCall.enqueue(new Callback<ArrayList<Orders>>() {
            @Override
            public void onResponse(Call<ArrayList<Orders>> call, Response<ArrayList<Orders>> response) {

                if (response.body() == null) {
                    showErrorToast(ErrorString.Error_Orders);
                    return;
                }
                
                // Dinamik listni boshqarishda duplication va eski elementlar muammosini oldini olish uchun har safar tozalash
                orderList.clear();
                orderList.addAll(response.body());

                orders.setUpOrders(orderList);
                //ordersCnt = orders.getOrdersCnt();
                ordersRecyclerView.setVisibility(View.VISIBLE);
                progressBar.setVisibility(View.GONE);
                reDrawOrders();
            }

            @Override
            public void onFailure(Call<ArrayList<Orders>> call, Throwable t) {
                // Refresh tugmasi bosilganda server bilan aloqa uzilsa
                showError(ErrorString.Error_Refresh);
            }

        });

    }


    public void getUsing() {
        // Cancel previous call if still running
        if (lastCheckUsingCall != null && !lastCheckUsingCall.isExecuted() && !lastCheckUsingCall.isCanceled()) {
            lastCheckUsingCall.cancel();
        }
        lastCheckUsingCall = RetrofitClient.getInstance().getMyApi().getCheckUsing();
        lastCheckUsingCall.enqueue(new Callback<String>() {
            @Override
            public void onResponse(Call<String> call, Response<String> response) {

                if (response.body() == null){
                    showErrorToast(ErrorString.Error_List_Users);
                    return;
                }

                if (response.body().equals("1")){
                    // If flag is set, open TableSelectActivity
                    if (openTableSelectOnSuccess) {
                        openTableSelectOnSuccess = false; // Reset flag
                        openTableSelectActivity();
                    } else if (selectedTableNum >= 0) {
                        // Otherwise open order with selected table
                        newOrder(selectedTableNum);
                        selectedTableNum = -1; // Reset after use
                    } else {
                        // Default: show dialog
                        newOrder();
                    }

                } else {
                    showErrorDialog(response.body());
                }

            }

            @Override
            public void onFailure(Call<String> call, Throwable t) {
                // "Новый счет" yoki "С собой" tugmasi bosilganda server bilan aloqa uzilsa
                if (openTableSelectOnSuccess) {
                    showError(ErrorString.Error_NewOrder);
                } else if (selectedTableNum == 0) {
                    showError(ErrorString.Error_WithMe);
                } else {
                    showErrorToast(ErrorString.Error_List_Users);
                }
                openTableSelectOnSuccess = false; // Reset flag on failure
            }

        });
    }

    private void newOrder() {
        final String[] answ = {"-1"};
        final String[] listItems = RestaurantConfig.getTableTypeNames();
        final int table[] = {0, 1000};
        final String[] tName = {""};
        final int[] minLimit = {1};
        final int[] maxLimit = {1};
        AlertDialog.Builder boite = new AlertDialog.Builder(SummActivity.this);
        boite.setTitle("Новый заказ");
        // Dinamik EditText yaratishda eski viewlarni remove qilishni unutmang
        final EditText input = new EditText(SummActivity.this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        boite.setView(input);
        boite.setSingleChoiceItems(listItems, -1, (dialog, whichButton) -> {
            table[0] = whichButton;
            table[1] = whichButton;
            input.setEnabled(true);
            if (whichButton == 0) {
                input.setEnabled(false);
                input.setText("");
            } else {
                RestaurantConfig.TableTypeConfig config = RestaurantConfig.getTableTypeById(whichButton);
                if (config != null) {
                    minLimit[0] = config.startNumber;
                    maxLimit[0] = config.endNumber;
                }
            }
        });
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(android.text.Editable s) {
                if (!s.toString().isEmpty()) {
                    try {
                        int value = Integer.parseInt(s.toString());
                        if (value < minLimit[0]) {
                            input.setText(String.valueOf(minLimit[0]));
                            input.setSelection(input.getText().length());
                        } else if (value > maxLimit[0]) {
                            input.setText(String.valueOf(maxLimit[0]));
                            input.setSelection(input.getText().length());
                        }
                    } catch (NumberFormatException ignored) {}
                }
            }
        });
        boite.setCancelable(false);
        boite.setPositiveButton("Открыть заказ", (dialogInterface, i) -> {
            if (table[1] == 1000) {
                showErrorToast("Стол не выбран!");
                return;
            }
            int enteredNum = 0;
            if (table[0] != 0) {
                if (input.getText().toString().isEmpty()) {
                    showErrorToast("Номер стола пустой!");
                    return;
                }
                enteredNum = InputValidator.parseIntSafe(input.getText().toString(), -1);
                if (enteredNum < 0) {
                    showErrorToast("Неверный номер!");
                    return;
                }
                if (enteredNum < minLimit[0] || enteredNum > maxLimit[0]) {
                    showErrorToast("Номер вне допустимого диапазона!");
                    return;
                }
            }
            if (table[0] == 0) {
                table[0] = RestaurantConfig.TAKEAWAY_TABLE_NUMBER;
                tName[0] = RestaurantConfig.TAKEAWAY_NAME;
            } else {
                int realTableNum = RestaurantConfig.calculateTableNumber(table[0], enteredNum);
                if (realTableNum < 0) {
                    showErrorToast("Неверный тип стола!");
                    return;
                }
                table[0] = realTableNum;
                tName[0] = RestaurantConfig.formatTableDisplay(realTableNum);
            }
            answ[0] = "-1";
            // Cancel previous table check call if running
            if (lastTableCheckCall != null && !lastTableCheckCall.isExecuted() && !lastTableCheckCall.isCanceled()) {
                lastTableCheckCall.cancel();
            }
            lastTableCheckCall = RetrofitClient.getInstance().getMyApi().getTableCheck(String.valueOf(table[0]));
            lastTableCheckCall.enqueue(new Callback<String>() {
                @Override
                public void onResponse(Call<String> call, Response<String> response) {
                    if (response.body() == null) {
                        showErrorToast(ErrorString.Error_Open_Table);
                        return;
                    }

                    answ[0] = response.body();
                    if (answ[0].equals("-1")) {
                        showErrorToast(tName[0] + " - занята!");
                        return;
                    }

                    Intent i2 = new Intent(SummActivity.this, SchetActivity.class);
                    i2.putExtra("uz.software.raa.user_id", userId);
                    i2.putExtra("uz.software.raa.schet_id", 0);
                    i2.putExtra("uz.software.raa.stol_num", table[0]);
                    i2.putExtra("uz.software.raa.is_closed", 0);
                    i2.putExtra("uz.software.raa.user_name", userName);
                    i2.putExtra(MainActivity.EXTRA_USER_TYPE, SummActivity.this.userType);
                    // Mark as new order and open SchetActivity for result so we can handle scrolling
                    isNew = true;
                    startActivityForResult(i2, 1001);
                }

                @Override
                public void onFailure(Call<String> call, Throwable t) {
                    showErrorToast(ErrorString.Error_Open_Table);
                }
            });

        });

        boite.setNegativeButton("Отмена", (dialogInterface, i) -> {});

        boite.create();
        boite.show();
    }

    // Overloaded newOrder method for "С Собой" button - directly opens order with table 0
    private void newOrder(int tableNum) {
        final String[] tName = {"С собой"};
        final int table = tableNum; // 0 for "С Собой"
        // Cancel previous table check call if running
        if (lastTableCheckCall != null && !lastTableCheckCall.isExecuted() && !lastTableCheckCall.isCanceled()) {
            lastTableCheckCall.cancel();
        }
        lastTableCheckCall = RetrofitClient.getInstance().getMyApi().getTableCheck(String.valueOf(table));
        lastTableCheckCall.enqueue(new Callback<String>() {
            @Override
            public void onResponse(Call<String> call, Response<String> response) {
                if (response.body() == null) {
                    showErrorToast(ErrorString.Error_Open_Table);
                    return;
                }

                String answ = response.body();
                if (answ.equals("-1")) {
                    showErrorToast(tName[0] + " - занята!");
                    return;
                }

                Intent i2 = new Intent(SummActivity.this, SchetActivity.class);
                i2.putExtra("uz.software.raa.user_id", userId);
                i2.putExtra("uz.software.raa.schet_id", 0);
                i2.putExtra("uz.software.raa.stol_num", table);
                i2.putExtra("uz.software.raa.is_closed", 0);
                i2.putExtra("uz.software.raa.user_name", userName);
                i2.putExtra(MainActivity.EXTRA_USER_TYPE, SummActivity.this.userType);
                // Mark as new order and open SchetActivity for result
                isNew = true;
                startActivityForResult(i2, 1001);
            }

            @Override
            public void onFailure(Call<String> call, Throwable t) {
                showErrorToast(ErrorString.Error_Open_Table);
            }
        });
    }

    public void onClickNewOrderButton(View paramView) {
        // Read table number from EditText
        String tableNumStr = edTableNumber.getText().toString().trim();
        
        if (tableNumStr.isEmpty()) {
            // If empty, open TableSelectActivity to let user choose a table
            isNew = true;
            openTableSelectOnSuccess = true;
            getUsing(); // Check server status and open TableSelectActivity on success
            return;
        }
        
        int tableNum = -1;
        try {
            tableNum = Integer.parseInt(tableNumStr);
        } catch (NumberFormatException e) {
            showError("Неверный номер стола!");
            return;
        }
        
        if (tableNum < 0) {
            showError("Номер стола должен быть положительным!");
            return;
        }
        
        // Set table number and check server status
        isNew = true;
        selectedTableNum = tableNum;
        getUsing(); // Check server status and open order
    }

    public void onClickBtnWithMe(View view) {
        // "С Собой" tugmasi bosilganda stolnomer=0 bolib shyot ochiladi
        isNew = true;
        selectedTableNum = 0; // Set the selected table number
        getUsing(); // Check server status and open order
    }

    private void openTableSelectActivity() {
        Intent intent = new Intent(SummActivity.this, TableSelectActivity.class);
        intent.putExtra(MainActivity.EXTRA_USER_ID, userId);
        intent.putExtra(MainActivity.EXTRA_USER_TYPE, userType);
        intent.putExtra(MainActivity.EXTRA_USER_NAME, userName);
        startActivityForResult(intent, 1003);
    }

    public static String formatMoney(double paramDouble) {
        long rounded = Math.round(paramDouble);

        DecimalFormat localDecimalFormat = new DecimalFormat("#,###");
        DecimalFormatSymbols localDecimalFormatSymbols = new DecimalFormatSymbols();
        localDecimalFormatSymbols.setDecimalSeparator('.');
        localDecimalFormatSymbols.setGroupingSeparator(' ');
        localDecimalFormat.setDecimalFormatSymbols(localDecimalFormatSymbols);
        localDecimalFormat.setDecimalSeparatorAlwaysShown(false);
        return localDecimalFormat.format(rounded);
    }

    private void hideKeyboard() {
        try {
            View view = this.getCurrentFocus();
            if (view != null) {
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
            }
            this.getWindow().setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            );
        } catch(Exception ignored) {
        }
    }

    @Override
    public void onBackPressed() {
        super.onBackPressed();
        // Clear table number when closing activity
        edTableNumber.setText("");
        Intent intent=new Intent(this,MainActivity.class);
        intent.putExtra("uz.software.raa.user_id",this.userId);
        intent.putExtra(MainActivity.EXTRA_USER_NAME,getIntent().getStringExtra(MainActivity.EXTRA_USER_NAME));
        startActivity(intent);
        finish();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Do not automatically refresh here to avoid overriding onActivityResult behavior.
        // onActivityResult handles refresh when returning from SchetActivity.
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Cancel Toast
        if (currentToast != null) currentToast.cancel();
        // Dismiss dialog
        // No errorDialog to dismiss; all errors use Toast
        // Cancel Retrofit calls
        if (lastOrdersCall != null && !lastOrdersCall.isCanceled()) lastOrdersCall.cancel();
        if (lastCheckUsingCall != null && !lastCheckUsingCall.isCanceled()) lastCheckUsingCall.cancel();
        if (lastTableCheckCall != null && !lastTableCheckCall.isCanceled()) lastTableCheckCall.cancel();
        // RAM cleanup: clear large lists and adapters
        RestaurantConfig.clearLargeObjects(orderList, orders, ordersAdapter);
    }

    /**
     * Refresh button click handler
     */
    public void onClickBtnRefresh(View view) {
        // Show progress and refresh orders
        progressBar.setVisibility(View.VISIBLE);
        ordersRecyclerView.setVisibility(View.GONE);
        isNew = false;
        getServAnswer();
    }
}
