package com.example.waiter;
import android.view.LayoutInflater;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Context;
import android.content.Intent;
import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Bundle;
import android.content.res.Configuration;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.exifinterface.media.ExifInterface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.AdapterView.OnItemClickListener;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.SimpleAdapter;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ImageView;
import android.widget.ImageButton;
import com.example.waiter.util.ErrorHandler;

import com.example.waiter.config.RestaurantConfig;
import com.example.waiter.model.api.RetrofitClient;
import com.example.waiter.model.db.bills.BillsList;
import com.example.waiter.model.db.foods.Foods;
import com.example.waiter.model.db.new_order.NewOrders;
import com.example.waiter.model.db.update_order.UpdateOrder;
import com.example.waiter.util.ClickListener;
import com.example.waiter.util.ErrorString;
import com.example.waiter.util.RecyclerTouchListener;
import com.example.waiter.model.api.Comment;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;

import android.view.ViewGroup;
import com.squareup.picasso.Picasso;
import java.io.IOException;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import okhttp3.MediaType;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class SchetActivity extends Activity implements ZakazAdapter.OnItemClickListener, ZakazAdapter.OnCommentClickListener {

    private BludsArr bluds = new BludsArr();
    private ArrayList<Bluds> bludsList = new ArrayList<Bluds>();
    private ListView bludsListView;
    private ProgressBar progressBarB;
    private RecyclerView recyclerView;
    private Button btnKod = null;
    private Button btnSend = null;
    private EditText edtKod = null;
    private int isClosed = 0;
    private String userName = "";
    private TextView itogoInfo = null;
    private int schetId = 0;
    private int orderId = 0;
    private TextView schetInfo = null;
    private int stolNum = 1;
    private int stolSumm = 0;
    private int userId = 0;
    private int userType = 1;
    private TextView wayterInfo = null;
    private ListView zakazListView;
    private ProgressBar progressBarZ;
    private ZakazAdapter zakazAdapter;
    private ZakazArr zakazs = new ZakazArr();
    private CategoryAdapter categoryAdapter;
    private RecyclerView otdlist;
    private List<CategoryData>categoryDataList=new ArrayList<>();
    private boolean isSearchOpened = false;
    private int otdel = 0;
    private String openedTime = "";
    private Boolean isManager = true;
    private int lastZakaz = 0;
    int spanCount=4;
    private Boolean sendBtn = true;
    private boolean isNewOrder = false;

    // When true, Summary must refresh on return
    private boolean orderChanged = false;

    // btnSend qayta bosilib ketishini bloklash (single-source state)
    private volatile boolean isSending = false;
    private int lastNotPrintedKolvo = 0;
    private String pendingSendRequestId = null;
    private String pendingSendFingerprint = null;
    private ArrayList<PendingLine> pendingSendLines = null;
    private boolean waitingRefreshAfterSend = false;

    // Cancel/ignore stale Retrofit callbacks
    private long sendAttemptToken = 0L;
    private Call<String> checkUsingCall = null;
    private Call<NewOrders> newOrderCall = null;
    private Call<UpdateOrder> updateOrderCall = null;
    private Call<ArrayList<BillsList>> billsCall = null;

    // Dish image upload (OkHttp, not Retrofit)
    private final OkHttpClient wikiHttpClient = new OkHttpClient();

    private static final int REQ_PICK_DISH_IMAGE = 5135;

    private enum DishImageSource {
        NONE,
        SERVER
    }

    private static final class DishImageDialogState {
        final int bludId;
        final String dishName;

        AlertDialog dialog;
        ImageView iv;
        ProgressBar pb;
        TextView tvErr;
        Button btnGallery;

        DishImageSource source = DishImageSource.NONE;

        DishImageDialogState(int bludId, String dishName) {
            this.bludId = bludId;
            this.dishName = dishName;
        }
    }

    private DishImageDialogState activeDishImageDialog = null;

    private static final String STATE_PENDING_REQUEST_ID = "state_pending_request_id";
    private static final String STATE_PENDING_FINGERPRINT = "state_pending_fingerprint";
    private static final String STATE_PENDING_LINES = "state_pending_lines"; // legacy packed format
    private static final String STATE_PENDING_LINES_COMENT = "state_pending_lines_coment";
    private static final String STATE_PENDING_LINES_KOLVO = "state_pending_lines_kolvo";
    private static final String STATE_PENDING_LINES_IDBLUD = "state_pending_lines_idblud";

    private static final class PendingLine {
        final String coment;
        final String kolvo;
        final String idblud;

        PendingLine(String coment, String kolvo, String idblud) {
            this.coment = coment;
            this.kolvo = kolvo;
            this.idblud = idblud;
        }

        String key() {
            return (idblud == null ? "" : idblud) + "|" + (kolvo == null ? "" : kolvo) + "|" + (coment == null ? "" : coment);
        }
    }

    // Toast uchun (faqat oxirgi Toast chiqadi)
    private Toast currentToast = null;

    // Unified error display
    private void showError(String message) {
        if (currentToast != null) {
            currentToast.cancel();
        }
        currentToast = Toast.makeText(this, message, Toast.LENGTH_SHORT);
        currentToast.show();
    }

    private void updateSendButtonState() {
        updateSendButtonState(this.lastNotPrintedKolvo);
    }

    private void updateSendButtonState(int notPrintedKolvo) {
        this.lastNotPrintedKolvo = notPrintedKolvo;
        if (btnSend == null) return;
        boolean enabled = (notPrintedKolvo != 0) && !isSending && (isClosed != 1);
        btnSend.setEnabled(enabled);
    }

    private ArrayList<PendingLine> buildPendingLinesFromCurrentZakaz() {
        ArrayList<PendingLine> lines = new ArrayList<>();
        try {
            for (Zakaz z : zakazs.getZakazs()) {
                if (z == null) continue;
                if (z.getZakazPrinted() != 0) continue;

                String kolvo;
                if (z.getmZakazType() == 0) {
                    kolvo = String.valueOf((int) z.getZakazKolvo());
                } else {
                    kolvo = String.valueOf(z.getZakazKolvo());
                }

                lines.add(new PendingLine(z.getmZakazComment(), kolvo, String.valueOf(z.getBludId())));
            }
        } catch (Exception ignored) {
            // best-effort
        }
        return lines;
    }

    private String fingerprintFromLines(List<PendingLine> lines) {
        try {
            ArrayList<String> keys = new ArrayList<>();
            for (PendingLine l : lines) {
                if (l == null) continue;
                keys.add(l.key());
            }
            java.util.Collections.sort(keys);
            StringBuilder sb = new StringBuilder(256);
            sb.append("uid=").append(userId)
                .append(";schet=").append(schetId)
                .append(";order=").append(orderId)
                .append(";stol=").append(stolNum)
                .append(';');
            for (String k : keys) {
                sb.append(k).append(';');
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private void endSendAttemptAllowRetry() {
        isSending = false;
        waitingRefreshAfterSend = false;
        updateSendButtonState();
    }

    private void endSendAttemptSuccessAfterRefresh() {
        isSending = false;
        waitingRefreshAfterSend = false;
        pendingSendRequestId = null;
        pendingSendFingerprint = null;
        pendingSendLines = null;
        updateSendButtonState();
    }

    private static void cancelCall(Call<?> call) {
        if (call == null) return;
        try {
            if (!call.isCanceled()) {
                call.cancel();
            }
        } catch (Exception ignored) {
        }
    }

    private void cancelInFlightNetwork() {
        cancelCall(checkUsingCall);
        cancelCall(newOrderCall);
        cancelCall(updateOrderCall);
        cancelCall(billsCall);
        checkUsingCall = null;
        newOrderCall = null;
        updateOrderCall = null;
        billsCall = null;
    }

    private boolean shouldIgnoreCallback(long token, Call<?> call) {
        if (token != sendAttemptToken) return true;
        if (call != null && call.isCanceled()) return true;
        return false;
    }

    private boolean blockEditsWhileSending() {
        if (!isSending) return false;
        showError("Идет отправка, подождите");
        return true;
    }
    @Override
    public void onCommentClick(Zakaz zakaz, int position) {
        if (SchetActivity.this.isClosed != 1) {
            if (blockEditsWhileSending()) {
                return;
            }
            if (zakazs.getZakazs().get(position).getZakazPrinted() == 0){
                View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_comment, null, false);
                EditText editText = dialogView.findViewById(R.id.commentEditText);
                GridView gridView = dialogView.findViewById(R.id.commentGridView);
                Button btnCancel = dialogView.findViewById(R.id.btnCancel);
                Button btnConfirm = dialogView.findViewById(R.id.btnConfirm);

                ArrayList<String> commentNames = new ArrayList<>();
                ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, R.layout.comment_item, commentNames) {
                    @Override
                    public View getView(int position, View convertView, ViewGroup parent) {
                        View view = convertView;
                        if (view == null) {
                            view = LayoutInflater.from(getContext()).inflate(R.layout.comment_item, parent, false);
                        }
                        TextView tv = view.findViewById(R.id.commentText);
                        String text = getItem(position);
                        tv.setText(text == null ? "" : text);
                        view.setMinimumHeight(60);
                        return view;
                    }
                };
                gridView.setAdapter(adapter);

                AlertDialog dialog = new AlertDialog.Builder(this)
                        .setView(dialogView)
                        .create();

                RetrofitClient.getInstance().getMyApi().getComments().enqueue(new Callback<ArrayList<Comment>>() {
                    @Override
                    public void onResponse(Call<ArrayList<Comment>> call, Response<ArrayList<Comment>> response) {
                        commentNames.clear();
                        if (response.body() != null) {
                            for (Comment c : response.body()) {
                                commentNames.add(c.name);
                            }
                        }
                        adapter.notifyDataSetChanged();
                    }

                    @Override
                    public void onFailure(Call<ArrayList<Comment>> call, Throwable t) {
                        commentNames.clear();
                        commentNames.add("Ошибка загрузки комментариев");
                        adapter.notifyDataSetChanged();
                    }
                });

                gridView.setOnItemClickListener((parent, view1, pos, id) -> editText.setText(commentNames.get(pos)));

                btnConfirm.setOnClickListener(v -> {
                    zakazs.editCommentZakaz(editText.getText().toString(), position);
                    reDrawZakazs();
                    dialog.dismiss();
                });

                btnCancel.setOnClickListener(v -> dialog.dismiss());

                dialog.show();
            }
        }

    }
    @Override
    public void onItemClickListener(int position) {

        if (blockEditsWhileSending()) {
            return;
        }

        if (SchetActivity.this.isClosed != 1  ) {
            lastZakaz = position;
            if (SchetActivity.this.zakazs.getZakazs().get(position).getZakazPrinted() == 1){
                if (isManager){
                    if (SchetActivity.this.zakazs.getZakazs().get(position).getmZakazType() == 1){
                        KolvoDialog dialog = new KolvoDialog(SchetActivity.this);
                        dialog.show();
                        dialog.setItemClickListener(new KolvoDialog.OnItemClickListener() {
                            @Override
                            public void onItemClick(View view, String obj) {
                                if (!obj.equals("")){
                                    double kolvo = Double.parseDouble(obj.replace(',', '.'));
                                    if (!SchetActivity.this.zakazs.DecBludoFromZakazTyped(position, kolvo)){
                                        com.example.waiter.util.ErrorHandler.showError(SchetActivity.this, "Ошибка: количество меньше допустимого!");
                                    }
                                    dialog.dismiss();
                                    hideKeyboard(view);
                                    SchetActivity.this.reDrawZakazs();
                                } else {
                                    dialog.dismiss();
                                    hideKeyboard(view);
                                    com.example.waiter.util.ErrorHandler.showError(SchetActivity.this, "Ошибка: пустое значение!");
                                }
                            }
                        });
                    } else {
                        if (SchetActivity.this.zakazs.DecBludoFromZakaz(position)){
                            SchetActivity.this.reDrawZakazs();
                        }
                    }
                } else {
                    com.example.waiter.util.ErrorHandler.showError(SchetActivity.this, "Вы не имеете права отменять заказы!");
                }
            } else {
                if (SchetActivity.this.zakazs.getZakazs().get(position).getmZakazType() == 1){
                    KolvoDialog dialog = new KolvoDialog(SchetActivity.this);
                    dialog.show();
                    dialog.setItemClickListener(new KolvoDialog.OnItemClickListener() {
                        @Override
                        public void onItemClick(View view, String obj) {
                            double kolvo = Double.parseDouble(obj.replace(',', '.'));
                            if (!SchetActivity.this.zakazs.DecBludoFromZakazTyped(position, kolvo)){
                                com.example.waiter.util.ErrorHandler.showError(SchetActivity.this, "Ошибка: количество меньше допустимого!");
                            }
                            SchetActivity.this.reDrawZakazs();
                        }
                    });
                } else {
                    if (SchetActivity.this.zakazs.DecBludoFromZakaz(position)){
                        SchetActivity.this.reDrawZakazs();
                    }
                }
            }
        }

    }
    class C02211 implements OnItemClickListener {
        C02211() {
        }

        public void onItemClick(AdapterView<?> adapterView, View view, int position, long id) {
            if (SchetActivity.this.isClosed != 1) {
                if (blockEditsWhileSending()) {
                    return;
                }
                lastZakaz = zakazs.getZakazsSize()-1;

                if (bludsList.get(position).getmBludType() == 1){
                    KolvoDialog dialog = new KolvoDialog(SchetActivity.this);
                    dialog.show();
                    dialog.setItemClickListener(new KolvoDialog.OnItemClickListener() {
                        @Override
                        public void onItemClick(View view, String obj) {
                            double kolvo = Double.parseDouble(obj.replace(',', '.'));
                            SchetActivity.this.zakazs.AddBludoToZakazTyped(
                                    (bludsList.get(position)).getBludId(),
                                    (bludsList.get(position)).getBludNaim(),
                                    "empty",
                                    (bludsList.get(position)).getBludPrice(),
                                    (bludsList.get(position)).getmBludType(),
                                    kolvo);
                            SchetActivity.this.reDrawZakazs();
                        }
                    });
                } else {
                    double kolvo = 0.0;
                    SchetActivity.this.zakazs.AddBludoToZakaz(
                            (bludsList.get(position)).getBludId(),
                            (bludsList.get(position)).getBludNaim(),
                            "empty",
                            (bludsList.get(position)).getBludPrice(),
                            (bludsList.get(position)).getmBludType(),
                            kolvo);
                    hideKeyboard(view);
                    SchetActivity.this.reDrawZakazs();
                }
            }
        }

    }

    /* renamed from: uz.software.raa.kafemanager.SchetActivity$2 */
    class C02222 implements OnItemClickListener {
        C02222() {
        }

        public void onItemClick(AdapterView<?> adapterView, View view, int position, long id) {
            if (SchetActivity.this.isClosed != 1  ) {
                if (blockEditsWhileSending()) {
                    return;
                }
                //  SchetActivity.this.zakazs.DecBludoFromZakaz(position)
                lastZakaz = position;

                if (SchetActivity.this.zakazs.getZakazs().get(position).getZakazPrinted() == 1){
                    if (isManager){
                        if (SchetActivity.this.zakazs.getZakazs().get(position).getmZakazType() == 1){
                            KolvoDialog dialog = new KolvoDialog(SchetActivity.this);
                            dialog.show();

                            dialog.setItemClickListener(new KolvoDialog.OnItemClickListener() {
                                @Override
                                public void onItemClick(View view, String obj) {
                                    double kolvo = Double.parseDouble(obj.replace(',', '.'));
                                    if (!SchetActivity.this.zakazs.DecBludoFromZakazTyped(position, kolvo)){
                                        ErrorHandler.showError(SchetActivity.this, ErrorString.Error_Kolvo_Small);
                                    }
                                    SchetActivity.this.reDrawZakazs();
                                }
                            });
                        } else {
                            if (SchetActivity.this.zakazs.DecBludoFromZakaz(position)){
                                hideKeyboard(view);
                                SchetActivity.this.reDrawZakazs();
                            }
                        }
                    } else {
                        ErrorHandler.showError(SchetActivity.this, ErrorString.Error_Access);
                    }
                } else {
                    if (SchetActivity.this.zakazs.getZakazs().get(position).getmZakazType() == 1){
                        KolvoDialog dialog = new KolvoDialog(SchetActivity.this);
                        dialog.show();

                        dialog.setItemClickListener(new KolvoDialog.OnItemClickListener() {
                            @Override
                            public void onItemClick(View view, String obj) {
                                double kolvo = Double.parseDouble(obj.replace(',', '.'));
                                if (!SchetActivity.this.zakazs.DecBludoFromZakazTyped(position, kolvo)){
                                    ErrorHandler.showError(SchetActivity.this, ErrorString.Error_Kolvo_Small);
                                }
                                SchetActivity.this.reDrawZakazs();
                            }
                        });
                    } else {
                        if (SchetActivity.this.zakazs.DecBludoFromZakaz(position)){
                            hideKeyboard(view);
                            SchetActivity.this.reDrawZakazs();
                        }
                    }
                }
            }
        }
    }

    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_schet);

        // Restore retry/dedupe state after configuration change
        if (savedInstanceState != null) {
            pendingSendRequestId = savedInstanceState.getString(STATE_PENDING_REQUEST_ID);
            pendingSendFingerprint = savedInstanceState.getString(STATE_PENDING_FINGERPRINT);
            ArrayList<String> comments = savedInstanceState.getStringArrayList(STATE_PENDING_LINES_COMENT);
            ArrayList<String> kolvos = savedInstanceState.getStringArrayList(STATE_PENDING_LINES_KOLVO);
            ArrayList<String> idbluds = savedInstanceState.getStringArrayList(STATE_PENDING_LINES_IDBLUD);
            if (comments != null && kolvos != null && idbluds != null) {
                int n = Math.min(comments.size(), Math.min(kolvos.size(), idbluds.size()));
                if (n > 0) {
                    ArrayList<PendingLine> restored = new ArrayList<>();
                    for (int i = 0; i < n; i++) {
                        restored.add(new PendingLine(comments.get(i), kolvos.get(i), idbluds.get(i)));
                    }
                    pendingSendLines = restored;
                } else {
                    pendingSendLines = null;
                }
            } else {
                // Backward-compat restore (delimiter-based)
                ArrayList<String> packed = savedInstanceState.getStringArrayList(STATE_PENDING_LINES);
                if (packed != null && !packed.isEmpty()) {
                    ArrayList<PendingLine> restored = new ArrayList<>();
                    for (String s : packed) {
                        if (s == null) continue;
                        String[] parts = s.split("\\|", -1);
                        if (parts.length >= 3) {
                            restored.add(new PendingLine(parts[0], parts[1], parts[2]));
                        }
                    }
                    pendingSendLines = restored;
                } else {
                    pendingSendLines = null;
                }
            }
            // We can't safely resume in-flight network; allow user to retry.
            isSending = false;
            waitingRefreshAfterSend = false;
        }

        this.userId = getIntent().getIntExtra(MainActivity.EXTRA_USER_ID, 1);
        this.userType = getIntent().getIntExtra(MainActivity.EXTRA_USER_TYPE, 1);
        isManager = userType == 1;

        this.schetId = getIntent().getIntExtra(SummActivity.EXTRA_SCHET_ID, 0);
        isNewOrder = (schetId == 0);
        this.orderId = getIntent().getIntExtra("orderId", 0);
        this.stolNum = getIntent().getIntExtra(SummActivity.EXTRA_STOL_NUM, 1);
        this.isClosed = getIntent().getIntExtra(SummActivity.EXTRA_IS_CLOSED, 0);
        this.userName = getIntent().getStringExtra("uz.software.raa.user_name");
        this.btnSend = (Button) findViewById(R.id.btnSend);
        this.btnSend.setEnabled(false);
        this.btnKod = (Button) findViewById(R.id.btnKod);
        this.edtKod = (EditText) findViewById(R.id.kodEdt);
        this.edtKod.setSelectAllOnFocus(true);
        this.schetInfo = (TextView) findViewById(R.id.schetInfoView);
        this.wayterInfo = (TextView) findViewById(R.id.tvWayter);
        this.itogoInfo = (TextView) findViewById(R.id.tvItogo);
        this.bludsListView = (ListView) findViewById(R.id.bludsListView);
        progressBarB = findViewById(R.id.progress_circularB);
        bludsListView.setVisibility(View.GONE);
        progressBarB.setVisibility(View.VISIBLE);
        this.recyclerView = (RecyclerView) findViewById(R.id.otdlist);
        reDrawBluds(1);
        this.bludsListView.setOnItemClickListener(new C02211());

        this.bludsListView.setOnItemLongClickListener((parent, view, position, id) -> {
            String dishName = getDishNameFromList(parent, position);
            if (dishName == null || dishName.trim().isEmpty()) {
                return true;
            }

            Integer dishId = getDishIdFromList(parent, position);
            if (dishId == null || dishId <= 0) {
                Toast.makeText(SchetActivity.this, "Картинка не найдена", Toast.LENGTH_SHORT).show();
                return true;
            }

            openDishImageDialog(dishId, dishName.trim());
            return true;
        });

        zakazListView = findViewById(R.id.schetListView);
        progressBarZ = findViewById(R.id.progress_circularZ);


        if ((getResources().getConfiguration().screenLayout & Configuration.SCREENLAYOUT_SIZE_MASK) == Configuration.SCREENLAYOUT_SIZE_LARGE) {
            spanCount = 6;
        } else if ((getResources().getConfiguration().screenLayout & Configuration.SCREENLAYOUT_SIZE_MASK) == Configuration.SCREENLAYOUT_SIZE_NORMAL) {
            spanCount = 4;
        } else if ((getResources().getConfiguration().screenLayout & Configuration.SCREENLAYOUT_SIZE_MASK) == Configuration.SCREENLAYOUT_SIZE_SMALL) {
            spanCount = 3;
        } else {
            spanCount = 1;
        }

        // Bo'limlarni RestaurantConfig dan yuklash
            // Prevent duplication: clear categoryDataList before adding
            categoryDataList.clear();
            for (RestaurantConfig.DepartmentConfig dept : RestaurantConfig.DEPARTMENTS) {
                categoryDataList.add(new CategoryData(dept.id, dept.name));
            }

        this.categoryAdapter = new CategoryAdapter(this, categoryDataList);
        GridLayoutManager gridLayoutManager = new GridLayoutManager(getApplicationContext(), spanCount);
        this.recyclerView.setLayoutManager(gridLayoutManager);
        this.recyclerView.setHasFixedSize(true);
        this.recyclerView.setAdapter(this.categoryAdapter);
        this.recyclerView.addOnItemTouchListener(new RecyclerTouchListener(this, this.recyclerView, new ClickListener() {
            @Override
            public void onClick(View view, int position) {
                CategoryData categoryData = categoryDataList.get(position);
                reDrawBluds(categoryData.getId());
            }

            @Override
            public void onLongClick(View view, int position) {
                // No action for long click
            }
        }));

        edtKod.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View view, boolean b) {
                schetInfo.setVisibility(View.GONE);
                btnKod.setText("Закрыть");
                isSearchOpened = true;
            }
        });

        edtKod.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence charSequence, int i, int i1, int i2) {

            }

            @Override
            public void onTextChanged(CharSequence charSequence, int i, int i1, int i2) {
                bludsList.clear();
                int bludsCnt = bluds.getBludsCnt();
                ArrayList<Map<String, Object>> bludsData = new ArrayList(bludsCnt);
                for (int j = 0; j  < bludsCnt;j ++) {
                    Map<String, Object> m = new HashMap();
                    m.put("bludIDAttr", Integer.valueOf(((Bluds) bluds.getBluds().get(j )).getBludId()));
                    m.put("bludNaimAttr", ((Bluds) bluds.getBluds().get(j)).getBludNaim());
                    m.put("bludPriceAttr", formatMoney(Integer.valueOf(((Bluds) bluds.getBluds().get(j)).getBludPrice())));
                    if (bluds.getBluds().get(j).getBludNaim().toLowerCase().contains(charSequence)){
                        bludsData.add(m);
                        bludsList.add(bluds.getBluds().get(j));
                    }
                }
                bludsListView.setOnItemClickListener(new C02211());
                bludsListView.setAdapter(new SimpleAdapter(SchetActivity.this, bludsData, R.layout.bluditem, new String[]{"bludIDAttr", "bludNaimAttr", "bludPriceAttr"}, new int[]{R.id.tvIdBlud, R.id.tvBludNaim, R.id.tvBludPrice}));

            }

            @Override
            public void afterTextChanged(Editable editable) {

            }
        });

        reDrawZakazs(); // Boshlang'ich ma'lumotlarni ko'rsatish
        getServZakaz();
    }

    private boolean hasNetworkConnection() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            NetworkInfo info = cm.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (Exception ignored) {
            return false;
        }
    }

    private String getBaseServerUrl() {
        String base = RestaurantConfig.API_BASE_URL;
        if (base == null) base = "";
        base = base.trim();
        if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base;
    }

    private String getDishNameFromList(AdapterView<?> parent, int position) {
        try {
            if (position >= 0 && position < bludsList.size()) {
                Bluds b = bludsList.get(position);
                if (b != null) return b.getBludNaim();
            }
        } catch (Exception ignored) {
        }

        try {
            Object item = parent != null ? parent.getItemAtPosition(position) : null;
            if (item instanceof Map) {
                Object v = ((Map) item).get("bludNaimAttr");
                if (v != null) return String.valueOf(v);
            }
        } catch (Exception ignored) {
        }

        return null;
    }

    private Integer getDishIdFromList(AdapterView<?> parent, int position) {
        try {
            if (position >= 0 && position < bludsList.size()) {
                Bluds b = bludsList.get(position);
                if (b != null) return b.getBludId();
            }
        } catch (Exception ignored) {
        }

        try {
            Object item = parent != null ? parent.getItemAtPosition(position) : null;
            if (item instanceof Map) {
                Object v = ((Map) item).get("bludIDAttr");
                if (v instanceof Number) return ((Number) v).intValue();
                if (v != null) {
                    try {
                        return Integer.parseInt(String.valueOf(v));
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Exception ignored) {
        }

        return null;
    }

    private void openDishImageDialog(int bludId, String dishName) {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_dish_image, null);
        DishImageDialogState state = new DishImageDialogState(bludId, dishName);
        state.iv = dialogView.findViewById(R.id.ivDish);
        state.pb = dialogView.findViewById(R.id.pbDish);
        state.tvErr = dialogView.findViewById(R.id.tvDishError);
        state.btnGallery = dialogView.findViewById(R.id.btnDishGallery);

        if (state.pb != null) state.pb.setVisibility(View.VISIBLE);
        if (state.tvErr != null) state.tvErr.setVisibility(View.GONE);

        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(dishName)
            .setView(dialogView)
            .setPositiveButton("OK", null)
            .create();

        state.dialog = dialog;
        activeDishImageDialog = state;

        if (state.btnGallery != null) {
            state.btnGallery.setOnClickListener(v -> launchGalleryPick());
        }

        dialog.setOnDismissListener(d -> {
            try {
                if (state.iv != null) {
                    Picasso.get().cancelRequest(state.iv);
                }
            } catch (Exception ignored) {
            }

            if (activeDishImageDialog == state) {
                activeDishImageDialog = null;
            }
        });

        dialog.show();
        loadFromServerIntoDialog(state);
    }

    private void loadFromServerIntoDialog(DishImageDialogState state) {
        if (state == null || state.iv == null) return;
        if (state.pb != null) state.pb.setVisibility(View.VISIBLE);
        if (state.tvErr != null) state.tvErr.setVisibility(View.GONE);
        state.source = DishImageSource.NONE;

        String url = getBaseServerUrl() + "/blud-image/" + state.bludId;
        Picasso.get()
            .load(url)
            .noFade()
            .into(state.iv, new com.squareup.picasso.Callback() {
                @Override
                public void onSuccess() {
                    state.source = DishImageSource.SERVER;
                    if (state.pb != null) state.pb.setVisibility(View.GONE);
                    if (state.tvErr != null) state.tvErr.setVisibility(View.GONE);
                }

                @Override
                public void onError(Exception e) {
                    if (state.pb != null) state.pb.setVisibility(View.GONE);
                    if (state.tvErr != null) {
                        state.tvErr.setText("Картинка не найдена. Выберите изображение из галереи и загрузите.");
                        state.tvErr.setVisibility(View.VISIBLE);
                    }
                }
            });
    }

    private void launchGalleryPick() {
        DishImageDialogState state = activeDishImageDialog;
        if (state == null) return;

        try {
            Intent i = new Intent(Intent.ACTION_PICK);
            i.setType("image/*");
            startActivityForResult(i, REQ_PICK_DISH_IMAGE);
        } catch (Exception e) {
            showError("Картинка не найдена");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode != REQ_PICK_DISH_IMAGE) return;
        if (resultCode != Activity.RESULT_OK) return;
        if (data == null) return;

        DishImageDialogState state = activeDishImageDialog;
        if (state == null) return;

        Uri uri = data.getData();
        if (uri == null) return;

        if (state.pb != null) state.pb.setVisibility(View.VISIBLE);
        if (state.tvErr != null) state.tvErr.setVisibility(View.GONE);

        RestaurantConfig.runInBackground(() -> {
            byte[] bytes = null;
            String contentType = null;

            try {
                ContentResolver cr = getContentResolver();
                if (cr != null) {
                    contentType = cr.getType(uri);
                    try (InputStream is = cr.openInputStream(uri)) {
                        if (is != null) {
                            ByteArrayOutputStream bos = new ByteArrayOutputStream();
                            byte[] buf = new byte[8192];
                            int r;
                            while ((r = is.read(buf)) != -1) {
                                bos.write(buf, 0, r);
                            }
                            bytes = bos.toByteArray();
                        }
                    }
                }
            } catch (Exception ignored) {
            }

            ProcessedUploadImage processed = preprocessImageForUpload(bytes, contentType, uri);
            final byte[] finalBytes = processed.bytes;
            final String finalCt = processed.contentType;

            runOnUiThread(() -> {
                DishImageDialogState s = activeDishImageDialog;
                if (s == null || s != state) return;

                if (finalBytes == null || finalBytes.length == 0) {
                    if (s.pb != null) s.pb.setVisibility(View.GONE);
                    if (s.tvErr != null) {
                        s.tvErr.setText("Картинка не найдена");
                        s.tvErr.setVisibility(View.VISIBLE);
                    }
                    return;
                }

                uploadBytesToServer(state.bludId, finalBytes, finalCt, () -> {
                    // After upload, always show server image.
                    loadFromServerIntoDialog(state);
                }, () -> {
                    if (state.pb != null) state.pb.setVisibility(View.GONE);
                    if (state.tvErr != null) {
                        state.tvErr.setText("Картинка не найдена");
                        state.tvErr.setVisibility(View.VISIBLE);
                    }
                });
            });
        }, null);
    }


    private static final class ProcessedUploadImage {
        final byte[] bytes;
        final String contentType;

        ProcessedUploadImage(byte[] bytes, String contentType) {
            this.bytes = bytes;
            this.contentType = contentType;
        }
    }

    private static final int UPLOAD_MAX_DIM_PX = 1600;
    private static final int UPLOAD_TARGET_BYTES = 550 * 1024;
    private static final int UPLOAD_MIN_QUALITY = 75;

    private ProcessedUploadImage preprocessImageForUpload(byte[] inputBytes, String inputContentType, Uri sourceUriOrNull) {
        if (inputBytes == null || inputBytes.length == 0) {
            return new ProcessedUploadImage(inputBytes, inputContentType);
        }

        // If it's already small, keep as-is.
        if (inputBytes.length <= UPLOAD_TARGET_BYTES) {
            return new ProcessedUploadImage(inputBytes, inputContentType);
        }

        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(inputBytes, 0, inputBytes.length, bounds);

            int srcW = bounds.outWidth;
            int srcH = bounds.outHeight;
            if (srcW <= 0 || srcH <= 0) {
                // Not a bitmap or unknown format.
                return new ProcessedUploadImage(inputBytes, inputContentType);
            }

            int inSampleSize = 1;
            int maxSrc = Math.max(srcW, srcH);
            while (maxSrc / inSampleSize > (UPLOAD_MAX_DIM_PX * 2)) {
                inSampleSize *= 2;
            }

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = inSampleSize;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;

            Bitmap bmp = BitmapFactory.decodeByteArray(inputBytes, 0, inputBytes.length, opts);
            if (bmp == null) {
                return new ProcessedUploadImage(inputBytes, inputContentType);
            }

            // Apply EXIF orientation for gallery images so the final JPEG is not rotated.
            if (sourceUriOrNull != null) {
                try {
                    ContentResolver cr = getContentResolver();
                    if (cr != null) {
                        try (InputStream exifIs = cr.openInputStream(sourceUriOrNull)) {
                            if (exifIs != null) {
                                ExifInterface exif = new ExifInterface(exifIs);
                                int orient = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                                Matrix m = new Matrix();
                                boolean rotate = false;
                                if (orient == ExifInterface.ORIENTATION_ROTATE_90) {
                                    m.postRotate(90);
                                    rotate = true;
                                } else if (orient == ExifInterface.ORIENTATION_ROTATE_180) {
                                    m.postRotate(180);
                                    rotate = true;
                                } else if (orient == ExifInterface.ORIENTATION_ROTATE_270) {
                                    m.postRotate(270);
                                    rotate = true;
                                }
                                if (rotate) {
                                    Bitmap rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
                                    if (rotated != null && rotated != bmp) {
                                        bmp.recycle();
                                        bmp = rotated;
                                    }
                                }
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }

            // Scale down precisely to max dimension.
            int maxDim = Math.max(bmp.getWidth(), bmp.getHeight());
            if (maxDim > UPLOAD_MAX_DIM_PX) {
                float scale = (float) UPLOAD_MAX_DIM_PX / (float) maxDim;
                int dstW = Math.max(1, Math.round(bmp.getWidth() * scale));
                int dstH = Math.max(1, Math.round(bmp.getHeight() * scale));
                Bitmap scaled = Bitmap.createScaledBitmap(bmp, dstW, dstH, true);
                if (scaled != null && scaled != bmp) {
                    bmp.recycle();
                    bmp = scaled;
                }
            }

            // Compress to JPEG, trying to get under target bytes without dropping quality too far.
            int quality = 92;
            byte[] out = null;

            for (int attempt = 0; attempt < 3; attempt++) {
                for (int q = quality; q >= UPLOAD_MIN_QUALITY; q -= 4) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    bmp.compress(Bitmap.CompressFormat.JPEG, q, bos);
                    byte[] candidate = bos.toByteArray();
                    if (out == null || candidate.length < out.length) {
                        out = candidate;
                    }
                    if (candidate.length <= UPLOAD_TARGET_BYTES) {
                        out = candidate;
                        break;
                    }
                }

                if (out != null && out.length <= UPLOAD_TARGET_BYTES) {
                    break;
                }

                // Still too big: downscale a bit more and retry.
                int w = bmp.getWidth();
                int h = bmp.getHeight();
                int newW = Math.max(1, Math.round(w * 0.85f));
                int newH = Math.max(1, Math.round(h * 0.85f));
                if (newW == w && newH == h) break;
                Bitmap scaled = Bitmap.createScaledBitmap(bmp, newW, newH, true);
                if (scaled != null && scaled != bmp) {
                    bmp.recycle();
                    bmp = scaled;
                }
                quality = 90;
            }

            bmp.recycle();

            if (out == null || out.length == 0) {
                return new ProcessedUploadImage(inputBytes, inputContentType);
            }

            // Only replace if we actually shrunk it.
            if (out.length >= inputBytes.length) {
                return new ProcessedUploadImage(inputBytes, inputContentType);
            }

            return new ProcessedUploadImage(out, "image/jpeg");
        } catch (OutOfMemoryError oom) {
            return new ProcessedUploadImage(inputBytes, inputContentType);
        } catch (Exception e) {
            return new ProcessedUploadImage(inputBytes, inputContentType);
        }
    }

    private void uploadBytesToServer(int bludId, byte[] bytes, String contentType, Runnable onSuccess, Runnable onFailure) {
        String base = getBaseServerUrl();
        if (base.isEmpty()) {
            if (onFailure != null) onFailure.run();
            return;
        }

        String uploadUrl = base + "/blud-image/" + bludId;

        String ct = (contentType != null && !contentType.trim().isEmpty()) ? contentType : "image/jpeg";
        MediaType mt;
        try {
            mt = MediaType.parse(ct);
        } catch (Exception e) {
            mt = MediaType.parse("image/jpeg");
        }
        if (mt == null) mt = MediaType.parse("image/jpeg");

        RequestBody fileBody = RequestBody.create(mt, bytes);
        MultipartBody body = new MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", bludId + ".jpg", fileBody)
            .build();

        Request req = new Request.Builder()
            .url(uploadUrl)
            .post(body)
            .build();

        wikiHttpClient.newCall(req).enqueue(new okhttp3.Callback() {
            @Override
            public void onFailure(okhttp3.Call call, IOException e) {
                runOnUiThread(() -> {
                    if (onFailure != null) onFailure.run();
                });
            }

            @Override
            public void onResponse(okhttp3.Call call, okhttp3.Response response) {
                try {
                    boolean ok = response.isSuccessful();
                    response.close();
                    runOnUiThread(() -> {
                        if (ok) {
                            if (onSuccess != null) onSuccess.run();
                        } else {
                            if (onFailure != null) onFailure.run();
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        if (onFailure != null) onFailure.run();
                    });
                }
            }
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_PENDING_REQUEST_ID, pendingSendRequestId);
        outState.putString(STATE_PENDING_FINGERPRINT, pendingSendFingerprint);
        if (pendingSendLines != null && !pendingSendLines.isEmpty()) {
            ArrayList<String> comments = new ArrayList<>();
            ArrayList<String> kolvos = new ArrayList<>();
            ArrayList<String> idbluds = new ArrayList<>();
            for (PendingLine l : pendingSendLines) {
                if (l == null) continue;
                comments.add(l.coment);
                kolvos.add(l.kolvo);
                idbluds.add(l.idblud);
            }
            outState.putStringArrayList(STATE_PENDING_LINES_COMENT, comments);
            outState.putStringArrayList(STATE_PENDING_LINES_KOLVO, kolvos);
            outState.putStringArrayList(STATE_PENDING_LINES_IDBLUD, idbluds);
        }
    }

    public void onClickKodBtn(View view) {
        if (this.isClosed != 1) {
            if (isSearchOpened) {
                // Close search mode
                edtKod.setText("");
                edtKod.clearFocus();
                hideKeyboard(view);
                obrabKod("");
            } else {
                // Handle search code
                String sKod = this.edtKod.getText().toString();
                if (!sKod.isEmpty()) {
                    edtKod.setText("");
                    edtKod.clearFocus();
                    schetInfo.setVisibility(View.VISIBLE);
                    btnKod.setText("Искать");
                    hideKeyboard(view);
                    obrabKod(sKod);
                }
            }
        }
    }

    public void getUsing() {

        final long token = sendAttemptToken;
        cancelCall(checkUsingCall);
        Call<String> call = RetrofitClient.getInstance().getMyApi().getCheckUsing();
        checkUsingCall = call;
        call.enqueue(new Callback<String>() {
            @Override
            public void onResponse(Call<String> call, Response<String> response) {

                if (shouldIgnoreCallback(token, call)) {
                    return;
                }

                if (response.body() == null){
                    ErrorHandler.showError(SchetActivity.this, ErrorString.Error_List_Users);
                    endSendAttemptAllowRetry();
                    return;
                }

                if (response.body().equals("1")){

                    if (schetId == 0){
                        newOrder(token);
                    } else {
                        updateOrder(token);
                    }

                } else {
                    ErrorHandler.showError(SchetActivity.this, response.body());
                    endSendAttemptAllowRetry();
                }

            }

            @Override
            public void onFailure(Call<String> call, Throwable t) {
                if (shouldIgnoreCallback(token, call)) {
                    return;
                }
                ErrorHandler.showError(SchetActivity.this, ErrorString.Error_List_Users);
                endSendAttemptAllowRetry();
            }

        });
    }

    public void obrabKod(String paramString) {
        if (isSearchOpened){
            edtKod.setText("");
            edtKod.clearFocus();
            schetInfo.setVisibility(View.VISIBLE);
            btnKod.setText("Искать");
            isSearchOpened = false;
            bludsList.clear();
            bludsList.addAll(bluds.getBluds());
            int bludsCnt = this.bluds.getBludsCnt();
            ArrayList<Map<String, Object>> bludsData = new ArrayList(bludsCnt);
            for (int i = 0; i < bludsCnt; i++) {
                Map<String, Object> m = new HashMap();
                m.put("bludIDAttr", Integer.valueOf(((Bluds) bludsList.get(i)).getBludId()));
                m.put("bludNaimAttr", ((Bluds) bludsList.get(i)).getBludNaim());
                m.put("bludPriceAttr", formatMoney(Integer.valueOf(((Bluds) bludsList.get(i)).getBludPrice())));
                bludsData.add(m);
            }
            this.bludsListView.setAdapter(new SimpleAdapter(this, bludsData, R.layout.bluditem, new String[]{"bludIDAttr", "bludNaimAttr", "bludPriceAttr"}, new int[]{R.id.tvIdBlud, R.id.tvBludNaim, R.id.tvBludPrice}));
        } else {
            reDrawZakazs();
            this.btnKod.requestFocus();
            this.edtKod.selectAll();
        }
    }

    public void onClickBtnSend(View view) {
        if (isSending) {
            return;
        }

        ArrayList<PendingLine> lines = buildPendingLinesFromCurrentZakaz();
        if (lines == null || lines.isEmpty()) {
            return;
        }

        String fp = fingerprintFromLines(lines);
        if (fp == null || fp.isEmpty()) {
            return;
        }

        // Retry bo'lsa: bir xil zakaz uchun bir xil request_id qayta yuboriladi
        if (pendingSendRequestId == null || pendingSendFingerprint == null || !fp.equals(pendingSendFingerprint)) {
            pendingSendFingerprint = fp;
            pendingSendRequestId = UUID.randomUUID().toString();
        }

        // Snapshotni muzlatib qo'yamiz: keyin user zakazni o'zgartirsa ham yuboriladigan payload o'zgarmaydi
        pendingSendLines = lines;

        // New send attempt: cancel old in-flight calls and advance token
        cancelInFlightNetwork();
        sendAttemptToken++;

        isSending = true;
        waitingRefreshAfterSend = false;
        if (btnSend != null) btnSend.setEnabled(false);
        getUsing();
    }

    //////////////////////////////////         New zakaz or update zakaz
    public void newOrder(final long token) {
        ArrayList<NewOrders.Order> newList = new ArrayList<>();

        if (pendingSendLines != null && !pendingSendLines.isEmpty()) {
            for (PendingLine l : pendingSendLines) {
                if (l == null) continue;
                newList.add(new NewOrders.Order(l.coment, l.kolvo, l.idblud));
            }
        } else {
            Iterator localObject3 = this.zakazs.getZakazs().iterator();
            while ((localObject3).hasNext())
            {
                Zakaz localZakaz = (Zakaz)(localObject3).next();
                if (localZakaz.getZakazPrinted() == 0) {
                    String kolvo = "";
                    if (localZakaz.getmZakazType() == 0){
                        kolvo = String.valueOf((int) localZakaz.getZakazKolvo());
                    } else {
                        kolvo = String.valueOf(localZakaz.getZakazKolvo());
                    }

                    NewOrders.Order nOrder = new NewOrders.Order(
                            localZakaz.getmZakazComment(),
                            kolvo,
                            String.valueOf(localZakaz.getBludId()));

                    newList.add(nOrder);

                }
            }
        }

        NewOrders newOrders = new NewOrders(String.valueOf(stolNum),String.valueOf(userId),userName,"0","0","",newList);
        if (pendingSendRequestId != null) {
            newOrders.setRequest_id(pendingSendRequestId);
        }

        cancelCall(newOrderCall);
        Call<NewOrders> call = RetrofitClient.getInstance().getMyApi().createNewOrder(newOrders);
        newOrderCall = call;
        call.enqueue(new Callback<NewOrders>() {
            @Override
            public void onResponse(Call<NewOrders> call, Response<NewOrders> response) {

                if (shouldIgnoreCallback(token, call)) {
                    return;
                }

                if (!response.isSuccessful() || response.body() == null) {
                    ErrorHandler.showError(SchetActivity.this, "Неверный ответ от сервера");
                    endSendAttemptAllowRetry();
                    return;
                }
                if (schetId == 0) {
                    schetId = Integer.valueOf(response.body().getSchyotid());
                }
                openedTime =response.body().getOpenedT();
                orderId = Integer.valueOf(response.body().getOrderid());

                orderChanged = true;

                waitingRefreshAfterSend = true;
                getServZakaz(token);

                    // Yangi shyot ochilganda faqat serverga yuboriladi, activity ochiq qoladi
                    // finish() chaqirilmaydi
            }

            @Override
            public void onFailure(Call<NewOrders> call, Throwable t) {
                if (shouldIgnoreCallback(token, call)) {
                    return;
                }
                ErrorHandler.showError(SchetActivity.this, "Произошла ошибка");
                endSendAttemptAllowRetry();
            }

        });

    }

    public void updateOrder(final long token) {
        ArrayList<UpdateOrder.Order> newList = new ArrayList<>();

        if (pendingSendLines != null && !pendingSendLines.isEmpty()) {
            for (PendingLine l : pendingSendLines) {
                if (l == null) continue;
                newList.add(new UpdateOrder.Order(l.coment, l.kolvo, l.idblud));
            }
        } else {
            Iterator localObject3 = this.zakazs.getZakazs().iterator();
            while ((localObject3).hasNext())
            {
                Zakaz localZakaz = (Zakaz)(localObject3).next();
                if (localZakaz.getZakazPrinted() == 0) {
                    String kolvo = "";
                    if (localZakaz.getmZakazType() == 0){
                        kolvo = String.valueOf((int) localZakaz.getZakazKolvo());
                    } else {
                        kolvo = String.valueOf(localZakaz.getZakazKolvo());
                    }
                    UpdateOrder.Order nOrder = new UpdateOrder.Order(
                            localZakaz.getmZakazComment(),
                            kolvo,
                            String.valueOf(localZakaz.getBludId()));
                    newList.add(nOrder);

                }
            }
        }

        UpdateOrder newOrders = new UpdateOrder(String.valueOf(schetId),String.valueOf(orderId),
                String.valueOf(stolNum),
                String.valueOf(userId),
                userName,
                "",
                newList);
        if (pendingSendRequestId != null) {
            newOrders.setRequest_id(pendingSendRequestId);
        }

        cancelCall(updateOrderCall);
        Call<UpdateOrder> call = RetrofitClient.getInstance().getMyApi().updateOrder(newOrders);
        updateOrderCall = call;
        call.enqueue(new Callback<UpdateOrder>() {
            @Override
            public void onResponse(Call<UpdateOrder> call, Response<UpdateOrder> response) {

                if (shouldIgnoreCallback(token, call)) {
                    return;
                }

                if (!response.isSuccessful() || response.body() == null) {
                    ErrorHandler.showError(SchetActivity.this, "Неверный ответ от сервера");
                    endSendAttemptAllowRetry();
                    return;
                }
                if (schetId == 0) {
                    schetId = Integer.valueOf(response.body().getSchyotid());
                }
                openedTime = response.body().getOpenedT();

                orderChanged = true;

                waitingRefreshAfterSend = true;
                getServZakaz(token);

            }

            @Override
            public void onFailure(Call<UpdateOrder> call, Throwable t) {
                if (shouldIgnoreCallback(token, call)) {
                    return;
                }
                ErrorHandler.showError(SchetActivity.this, "Произошла ошибка!");
                endSendAttemptAllowRetry();
            }

        });


    }

    public void reDrawBluds(int idOtdel) {
        edtKod.setText("");
        edtKod.clearFocus();
        schetInfo.setVisibility(View.VISIBLE);
        btnKod.setText("Искать");
        isSearchOpened = false;
        hideKeyboard(edtKod);
        bludsList.clear();
        // Always load latest food items from server (no local cache)
        getServBluds(idOtdel);
    }
    
    private void displayBluds(ArrayList<Foods> foodsList) {
        bludsListView.setVisibility(View.VISIBLE);
        progressBarB.setVisibility(View.GONE);
        bluds.setUpBluds(foodsList);
        // Prevent duplication: clear bludsList before adding
        bludsList.clear();
        bludsList.addAll(bluds.getBluds()); // faqat bir marta to'ldiriladi
        int bludsCnt = bluds.getBludsCnt();
        ArrayList<Map<String, Object>> bludsData = new ArrayList<>(bludsCnt);
        for (int i = 0; i < bludsCnt; i++) {
            Map<String, Object> m = new HashMap<>();
            m.put("bludIDAttr", Integer.valueOf(((Bluds) bludsList.get(i)).getBludId()));
            m.put("bludNaimAttr", bluds.getBluds().get(i).getBludNaim());
            m.put("bludPriceAttr", formatMoney(Integer.valueOf(((Bluds) bluds.getBluds().get(i)).getBludPrice())));
            bludsData.add(m);
        }
        // Adapterni faqat bir marta yangilash
        bludsListView.setAdapter(new SimpleAdapter(SchetActivity.this,
                bludsData,
                R.layout.bluditem,
                new String[]{"bludIDAttr", "bludNaimAttr", "bludPriceAttr"},
                new int[]{R.id.tvIdBlud, R.id.tvBludNaim, R.id.tvBludPrice}));
    }

    public void reDrawZakazs() {
        zakazAdapter = null;
        sendBtn = true;

        ArrayList<Zakaz> zakazList = zakazs.getZakazs();
        int summZakaz = 0;
        int notPrintedKolvo = 0;
        int zakazsCnt = zakazList.size();

        ArrayList<Map<String, Object>> zakazsData = new ArrayList<>(zakazsCnt);

        for (int i = 0; i < zakazsCnt; i++) {
            Zakaz z = zakazList.get(i);
            Map<String, Object> m = new HashMap<>();

            m.put("zakazNNAttr", i + 1);
            m.put("zakazNaimAttr", z.getZakazNaim());

            if (z.getmZakazType() == 1) {
                m.put("zakazKolvoAttr", z.getZakazKolvo());
            } else {
                m.put("zakazKolvoAttr", (int) z.getZakazKolvo());
            }

            if (z.getZakazPrinted() == 0) notPrintedKolvo++;

            double summ = z.getZakazSumm();
            summZakaz += summ;
            m.put("zakazSummAttr", formatMoney((int) summ));

            zakazsData.add(m);
        }

        // ⬇ Stol nomini aniqlash
        String sSchetInfo = (orderId == 0 ? "Новый счет" : "Счет № " + orderId);
        sSchetInfo += "  " + RestaurantConfig.formatTableDisplay(stolNum);

        if (isClosed == 1) {
            sSchetInfo += "  ЗАКРЫТ!";
        }

        schetInfo.setText(sSchetInfo);

        // ⬇ Официант/услуги
        int wayterSumm = 0;

        if (stolNum != 0) {
            wayterSumm = summZakaz * RestaurantConfig.WAITER_PERCENTAGE / 100;
        }
        String sWayterInfo = "";

        if (RestaurantConfig.isSeatChargeTable(stolNum)) {
            sWayterInfo = RestaurantConfig.SEAT_CHARGE_LABEL + " = " + formatMoney(stolSumm);
        }

        wayterInfo.setText(sWayterInfo + "        За обслуживание = " + formatMoney(wayterSumm));

        itogoInfo.setText("Итого: " + formatMoney(stolSumm + summZakaz + wayterSumm));

        // ⬇ Adapter va ro'yxatni ulash
        zakazAdapter = new ZakazAdapter(this, zakazList, this::onCommentClick, this::onItemClickListener);
        zakazListView.setAdapter(zakazAdapter);
        zakazListView.setSelection(lastZakaz);

        updateSendButtonState(notPrintedKolvo);
    }

    public void getServBluds(int paramInt) {
            // Katta ro'yxatni filtrlash/sortlashni backgroundda bajarish
            if (progressBarZ != null) progressBarZ.setVisibility(View.VISIBLE);
            final java.util.concurrent.atomic.AtomicReference<java.util.ArrayList<Zakaz>> sortedRef =
                new java.util.concurrent.atomic.AtomicReference<>(null);
            com.example.waiter.config.RestaurantConfig.runInBackground(() -> {
                // dist dagi logika: barcha zakazlarni ko'rsatish (printed==0 va printed==1)
                java.util.List<Zakaz> allZakazs = new java.util.ArrayList<>(zakazs.getZakazs());
                java.util.Collections.sort(allZakazs, (z1, z2) -> z1.getZakazNN() - z2.getZakazNN());
                sortedRef.set(new java.util.ArrayList<>(allZakazs));
            }, () -> {
                java.util.ArrayList<Zakaz> sorted = sortedRef.get();
                if (sorted != null && zakazAdapter != null) {
                    zakazAdapter.setData(sorted);
                }
                if (progressBarZ != null) progressBarZ.setVisibility(View.GONE);
            });
        Call<ArrayList<Foods>> call = RetrofitClient.getInstance().getMyApi().getFoods(paramInt);
        call.enqueue(new Callback<ArrayList<Foods>>() {
            @Override
            public void onResponse(Call<ArrayList<Foods>> call, Response<ArrayList<Foods>> response) {
                ArrayList<Foods> n;
                if (response.body() == null){
                    ErrorHandler.showError(SchetActivity.this, ErrorString.Error_List_Bluds);
                    n = new ArrayList<Foods>();
                } else {
                    n = response.body();
                }
                displayBluds(n);
            }

            @Override
            public void onFailure(Call<ArrayList<Foods>> call, Throwable t) {
                ErrorHandler.showError(SchetActivity.this, ErrorString.Error_List_Bluds);
                bludsListView.setVisibility(View.VISIBLE);
                progressBarB.setVisibility(View.GONE);
            }
        });
    }

    public void getServZakaz() {
        getServZakaz(0L);
    }

    private void getServZakaz(final long token) {

        cancelCall(billsCall);
        Call<ArrayList<BillsList>> call = RetrofitClient.getInstance().getMyApi().getBills(schetId,orderId,stolNum);
        billsCall = call;
        call.enqueue(new Callback<ArrayList<BillsList>>() {
            @Override
            public void onResponse(Call<ArrayList<BillsList>> call, Response<ArrayList<BillsList>> response) {

                if (token != 0L && shouldIgnoreCallback(token, call)) {
                    return;
                }

                if (response.body() == null){
                    //Toast.makeText(getApplicationContext(), ErrorString.Error_List_Zakazs, Toast.LENGTH_LONG).show();
                    if (waitingRefreshAfterSend && token != 0L && token == sendAttemptToken) {
                        endSendAttemptAllowRetry();
                    }
                    return;
                }

                ArrayList<BillsList> n = response.body();

                zakazs.setUpZakaz(n.get(0).getBillsList());
                stolSumm = Integer.valueOf(n.get(0).getSUMM());

                reDrawZakazs();

                if (waitingRefreshAfterSend && token != 0L && token == sendAttemptToken) {
                    endSendAttemptSuccessAfterRefresh();
                }

                zakazListView.setOnItemClickListener(new C02222());

                // SDATE endi serverdan kelmaydi, openedTime ishlatilmaydi

            }

            @Override
            public void onFailure(Call<ArrayList<BillsList>> call, Throwable t) {
                if (token != 0L && shouldIgnoreCallback(token, call)) {
                    return;
                }
                //Toast.makeText(getApplicationContext(), ErrorString.Error_List_Zakazs, Toast.LENGTH_LONG).show();
                if (waitingRefreshAfterSend && token != 0L && token == sendAttemptToken) {
                    endSendAttemptAllowRetry();
                }
            }

        });

    }

    @Override
    public void onBackPressed() {
        // If search is open, close it first instead of going back
        if (isSearchOpened) {
            edtKod.setText("");
            edtKod.clearFocus();
            schetInfo.setVisibility(View.VISIBLE);
            btnKod.setText("Искать");
            isSearchOpened = false;
            bludsList.clear();
            bludsList.addAll(bluds.getBluds());
            int bludsCnt = this.bluds.getBludsCnt();
            ArrayList<Map<String, Object>> bludsData = new ArrayList(bludsCnt);
            for (int i = 0; i < bludsCnt; i++) {
                Map<String, Object> m = new HashMap();
                m.put("bludIDAttr", Integer.valueOf(((Bluds) bludsList.get(i)).getBludId()));
                m.put("bludNaimAttr", ((Bluds) bludsList.get(i)).getBludNaim());
                m.put("bludPriceAttr", formatMoney(Integer.valueOf(((Bluds) bludsList.get(i)).getBludPrice())));
                bludsData.add(m);
            }
            this.bludsListView.setAdapter(new SimpleAdapter(this, bludsData, R.layout.bluditem, new String[]{"bludIDAttr", "bludNaimAttr", "bludPriceAttr"}, new int[]{R.id.tvIdBlud, R.id.tvBludNaim, R.id.tvBludPrice}));
            // Hide keyboard
            try {
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                imm.hideSoftInputFromWindow(edtKod.getWindowToken(), 0);
            } catch (Exception ignored) {}
            return;
        }

        // Summary qaytganda faqat haqiqiy o'zgarish bo'lsa refresh qilinsin
        if (isNewOrder || orderChanged) {
            Intent resultIntent = new Intent();
            resultIntent.putExtra("scrollToTop", isNewOrder);
            setResult(Activity.RESULT_OK, resultIntent);
            finish();
            return;
        }
        super.onBackPressed();
    }

    public static String formatMoney(double paramDouble) {
        DecimalFormat localDecimalFormat = new DecimalFormat("#,###.##");
        DecimalFormatSymbols localDecimalFormatSymbols = new DecimalFormatSymbols();
        localDecimalFormatSymbols.setDecimalSeparator('.');
        localDecimalFormatSymbols.setGroupingSeparator(' ');
        localDecimalFormat.setDecimalFormatSymbols(localDecimalFormatSymbols);
        localDecimalFormat.setDecimalSeparatorAlwaysShown(false);
        return localDecimalFormat.format(paramDouble);
    }

    public static String formatKolvo(double paramDouble) {
        DecimalFormat localDecimalFormat = new DecimalFormat("#,###.###");
        DecimalFormatSymbols localDecimalFormatSymbols = new DecimalFormatSymbols();
        localDecimalFormatSymbols.setDecimalSeparator('.');
        localDecimalFormat.setDecimalFormatSymbols(localDecimalFormatSymbols);
        localDecimalFormat.setDecimalSeparatorAlwaysShown(false);
        return localDecimalFormat.format(paramDouble);
    }

    public void hideKeyboard(View view) {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
            this.getWindow().setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN | 
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            );
        } catch(Exception ignored) {
            ErrorHandler.showError(this, "Ошибка при закрытии клавиатуры!");
        }
    }

    @Override
    protected void onDestroy() {
        cancelInFlightNetwork();
        // RAM cleanup: clear large lists and adapters
        RestaurantConfig.clearLargeObjects(bludsList, zakazAdapter, categoryAdapter, categoryDataList);
        super.onDestroy();
    }
}
