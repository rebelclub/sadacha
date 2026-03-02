package com.example.waiter;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import com.example.waiter.util.ErrorHandler;

import com.example.waiter.config.RestaurantConfig;
import com.example.waiter.model.api.RetrofitClient;
import com.example.waiter.model.db.tables.Tables;

import java.util.ArrayList;
import java.util.List;
import androidx.recyclerview.widget.DiffUtil;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;


public class TableSelectActivity extends Activity {

    private GridView gridViewTables;
    private ProgressBar progressBar;
    private TextView tvTitle;
    private LinearLayout llCategoryButtons;
    // Dinamik yaratilgan buttonlar
    private ArrayList<Button> categoryButtons = new ArrayList<>();
    private int userId = 0;
    private int userType = 1;
    private String userName = "";
    private int currentTableType = 1; // Default: birinchi tur
    private ArrayList<Tables> tablesList = new ArrayList<>();
    private TableAdapter tableAdapter;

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

    // DiffUtil uchun callback klass
    public static class TableDiffCallback extends DiffUtil.Callback {
        private final List<Tables> oldList;
        private final List<Tables> newList;
        public TableDiffCallback(List<Tables> oldList, List<Tables> newList) {
            this.oldList = oldList;
            this.newList = newList;
        }
        @Override
        public int getOldListSize() { return oldList.size(); }
        @Override
        public int getNewListSize() { return newList.size(); }
        @Override
        public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
            return oldList.get(oldItemPosition).getStolId() == newList.get(newItemPosition).getStolId();
        }
        @Override
        public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
            Tables oldTable = oldList.get(oldItemPosition);
            Tables newTable = newList.get(newItemPosition);
            return oldTable.getIsActive() == newTable.getIsActive()
                && java.util.Objects.equals(oldTable.getNaim(), newTable.getNaim())
                && java.util.Objects.equals(oldTable.getStatus(), newTable.getStatus());
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_table_select);

        // Intent dan ma'lumotlarni olish
        userId = getIntent().getIntExtra(MainActivity.EXTRA_USER_ID, 0);
        userType = getIntent().getIntExtra(MainActivity.EXTRA_USER_TYPE, 1);
        userName = getIntent().getStringExtra(MainActivity.EXTRA_USER_NAME);

        // View larni topish
        gridViewTables = findViewById(R.id.gridViewTables);
        progressBar = findViewById(R.id.progressBar);
        tvTitle = findViewById(R.id.tvTitle);
        llCategoryButtons = findViewById(R.id.llCategoryButtons);
        
        // X tugmasi (yopish)
        TextView btnClose = findViewById(R.id.btnClose);
        btnClose.setOnClickListener(v -> finish());

        // Adapter yaratish
        tableAdapter = new TableAdapter(this);
        gridViewTables.setAdapter(tableAdapter);

        // GridView item click - TextView uchun ishlaydi
        gridViewTables.setOnItemClickListener((parent, view, position, id) -> {
            onTableClick(position);
        });

        // Dinamik buttonlarni yaratish (TABLE_TYPES dan)
        createCategoryButtons();

        // Boshlang'ich holatda birinchi turni yuklash
        updateCategoryButtonStyles();
        loadTables(1);
    }
    
    /**
     * TABLE_TYPES dan dinamik buttonlarni yaratish
     */
    private void createCategoryButtons() {
        categoryButtons.clear();
        llCategoryButtons.removeAllViews();
        RestaurantConfig.TableTypeConfig[] tableTypes = RestaurantConfig.TABLE_TYPES;
        // Har bir stol turi uchun button yaratish
        for (int i = 0; i < tableTypes.length; i++) {
            RestaurantConfig.TableTypeConfig config = tableTypes[i];
            Button btn = createStyledButton(config.name, config.id);
            categoryButtons.add(btn);
            llCategoryButtons.addView(btn);
        }
    }
    
    /**
     * Stol turi uchun styled button yaratish
     * Hammasi ko'k, tanlanganda oq rangga o'tadi
     */
    private Button createStyledButton(String text, int tag) {
        Button btn = new Button(this);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, dpToPx(48), 1f);
        params.setMargins(dpToPx(2), dpToPx(2), dpToPx(2), dpToPx(2));
        btn.setLayoutParams(params);

        btn.setText(text);
        btn.setTextSize(16);
        btn.setTypeface(null, Typeface.BOLD);
        btn.setTag(Integer.valueOf(tag));
        btn.setAllCaps(false);

        // Click listener
        btn.setOnClickListener(v -> {
            int typeId = (Integer) v.getTag();
            currentTableType = typeId;
            updateCategoryButtonStyles();
            loadTables(typeId);
        });

        return btn;
    }

    private void onTableClick(int position) {
        if (position < 0 || position >= tablesList.size()) return;
        
        Tables selectedTable = tablesList.get(position);
        
        if (selectedTable.getIsActive() == 0) {
            ErrorHandler.showError(this, selectedTable.getNaim() + " - занята!");
        } else {
            openSchetActivity(selectedTable.getStolId());
        }
    }

    private void updateCategoryButtonStyles() {
        // Dinamik buttonlar uchun rang yangilash
        // Tanlangan: oq fon, ko'k matn
        // Tanlanmagan: ko'k fon, oq matn
        for (Button btn : categoryButtons) {
            int typeId = Integer.parseInt(btn.getTag().toString());
            if (currentTableType == typeId) {
                // Tanlangan - oq fon, ko'k matn
                btn.setBackgroundResource(R.drawable.btn_category_selected);
                btn.setTextColor(Color.parseColor("#1565C0"));
            } else {
                // Tanlanmagan - ko'k fon, oq matn
                btn.setBackgroundResource(R.drawable.btn_category_normal);
                btn.setTextColor(Color.WHITE);
            }
        }
    }

    private void loadTables(int tableType) {
        progressBar.setVisibility(View.VISIBLE);
        tablesList.clear();
        tableAdapter.updateTables(tablesList);

        // Hardkod dan stollar ro'yxatini yaratish
        RestaurantConfig.TableTypeConfig config = RestaurantConfig.getTableTypeById(tableType);
        if (config != null) {
            for (int i = config.startNumber; i <= config.endNumber; i++) {
                int realStolId = config.offset + i;
                String naim = config.name + " № " + i;
                Tables table = new Tables(realStolId, tableType, 1, naim, "Свободен", i);
                tablesList.add(table);
            }
        }

        // API dan band stollarni real-time olish
        Call<ArrayList<Tables>> call = RetrofitClient.getInstance().getMyApi().getTables(tableType);
        call.enqueue(new Callback<ArrayList<Tables>>() {
            @Override
            public void onResponse(Call<ArrayList<Tables>> call, Response<ArrayList<Tables>> response) {
                progressBar.setVisibility(View.GONE);
                if (response.body() == null) {
                    ErrorHandler.showError(TableSelectActivity.this, "Столы не найдены!");
                    return;
                }
                // API javobidan band stollarni aniqlash va yangilash
                for (Tables apiTable : response.body()) {
                    for (Tables localTable : tablesList) {
                        if (localTable.getStolId() == apiTable.getStolId()) {
                            localTable.setIsActive(apiTable.getIsActive());
                            localTable.setStatus(apiTable.getStatus());
                            break;
                        }
                    }
                }
                tableAdapter.updateTables(tablesList);
            }

            @Override
            public void onFailure(Call<ArrayList<Tables>> call, Throwable t) {
                progressBar.setVisibility(View.GONE);
                ErrorHandler.showError(TableSelectActivity.this, "Ошибка подключения к серверу!");
            }
        });
    }

    private void openSchetActivity(int stolId) {
        Intent intent = new Intent(TableSelectActivity.this, SchetActivity.class);
        intent.putExtra(MainActivity.EXTRA_USER_ID, userId);
        intent.putExtra(MainActivity.EXTRA_USER_TYPE, userType);
        intent.putExtra(SummActivity.EXTRA_SCHET_ID, 0);
        intent.putExtra(SummActivity.EXTRA_STOL_NUM, stolId);
        intent.putExtra(SummActivity.EXTRA_IS_CLOSED, 0);
        intent.putExtra("uz.software.raa.user_name", userName);
        startActivityForResult(intent, 1002);
    }

    private int dpToPx(int dp) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }

    // GridView Adapter - TextView ishlatamiz (Button emas!)
    private class TableAdapter extends BaseAdapter {
        private Context context;
        private List<Tables> adapterTables = new ArrayList<>();

        public void updateTables(List<Tables> newTables) {
            DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new TableDiffCallback(adapterTables, newTables));
            adapterTables.clear();
            adapterTables.addAll(newTables);
            notifyDataSetChanged(); // dispatchUpdatesTo(this) olib tashlandi
        }

        public TableAdapter(Context context) {
            this.context = context;
        }

        @Override
        public int getCount() {
            return adapterTables.size();
        }

        @Override
        public Object getItem(int position) {
            return adapterTables.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            TextView tv;
            
            if (convertView == null) {
                tv = new TextView(context);
                
                // Ekran enini olish va 4 ustun uchun hisoblash
                DisplayMetrics metrics = getResources().getDisplayMetrics();
                int columns = 4;
                if (parent instanceof GridView) {
                    int n = ((GridView) parent).getNumColumns();
                    if (n > 0) {
                        columns = n;
                    }
                }

                int availableWidth = parent.getWidth();
                if (availableWidth <= 0) {
                    availableWidth = metrics.widthPixels;
                }

                int padding = parent.getPaddingLeft() + parent.getPaddingRight();
                int spacingPx = 0;
                if (parent instanceof GridView) {
                    spacingPx = ((GridView) parent).getHorizontalSpacing();
                }
                int totalSpacing = spacingPx * Math.max(0, columns - 1);
                int buttonWidth = (availableWidth - padding - totalSpacing) / columns;
                int buttonHeight = dpToPx(55);
                
                GridView.LayoutParams params = new GridView.LayoutParams(buttonWidth, buttonHeight);
                tv.setLayoutParams(params);
                tv.setTextSize(13);
                tv.setGravity(Gravity.CENTER);
                tv.setTypeface(null, Typeface.BOLD);
                tv.setPadding(dpToPx(2), dpToPx(2), dpToPx(2), dpToPx(2));
                
                // Clickable qilish
                tv.setClickable(false); // GridView OnItemClickListener ishlashi uchun
                tv.setFocusable(false);
            } else {
                tv = (TextView) convertView;
            }

            Tables table = adapterTables.get(position);
            
            // Button matnini sozlash
            String buttonText = table.getNaim() + "\n" + table.getStatus();
            tv.setText(buttonText);
            tv.setTag(table.getStolId());

            // Background yaratish (bosilish effekti bilan)
            if (table.getIsActive() == 1) {
                // Свободен - Ko'k chegarali oq rang
                tv.setBackground(createPressableBackground(
                        Color.WHITE,                    // Normal rang
                        Color.parseColor("#BBDEFB"),    // Pressed rang (ko'k)
                        Color.parseColor("#1565C0"),    // Chegara rangi (ko'k)
                        Color.parseColor("#64B5F6")     // Ripple rangi
                ));
                tv.setTextColor(Color.parseColor("#1565C0"));
            } else {
                // Занят - Qizil rang
                tv.setBackground(createPressableBackground(
                        Color.parseColor("#FFCDD2"),    // Normal rang (och qizil)
                        Color.parseColor("#EF9A9A"),    // Pressed rang
                        Color.parseColor("#F44336"),    // Chegara rangi (qizil)
                        Color.parseColor("#E57373")     // Ripple rangi
                ));
                tv.setTextColor(Color.parseColor("#C62828"));
            }

            return tv;
        }
        
        // Bosilish effekti bilan background yaratish
        private android.graphics.drawable.Drawable createPressableBackground(
                int normalColor, int pressedColor, int strokeColor, int rippleColor) {
            
            // Normal holat
            GradientDrawable normalDrawable = new GradientDrawable();
            normalDrawable.setColor(normalColor);
            normalDrawable.setCornerRadius(dpToPx(6));
            normalDrawable.setStroke(dpToPx(2), strokeColor);
            
            // Pressed holat
            GradientDrawable pressedDrawable = new GradientDrawable();
            pressedDrawable.setColor(pressedColor);
            pressedDrawable.setCornerRadius(dpToPx(6));
            pressedDrawable.setStroke(dpToPx(2), strokeColor);
            
            // API 21+ uchun RippleDrawable ishlatamiz
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                // Mask uchun drawable
                GradientDrawable maskDrawable = new GradientDrawable();
                maskDrawable.setColor(Color.WHITE);
                maskDrawable.setCornerRadius(dpToPx(6));
                
                ColorStateList rippleColorStateList = ColorStateList.valueOf(rippleColor);
                return new RippleDrawable(rippleColorStateList, normalDrawable, maskDrawable);
            } else {
                // Eski versiyalar uchun StateListDrawable
                StateListDrawable stateListDrawable = new StateListDrawable();
                stateListDrawable.addState(new int[]{android.R.attr.state_pressed}, pressedDrawable);
                stateListDrawable.addState(new int[]{}, normalDrawable);
                return stateListDrawable;
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 1002 && resultCode == RESULT_OK) {
            // Forward the result from SchetActivity to SummActivity
            setResult(RESULT_OK, data);
            finish();
        }
    }

    @Override
    public void onBackPressed() {
        super.onBackPressed();
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // RAM cleanup: clear large lists and adapters
        RestaurantConfig.clearLargeObjects(tablesList, tableAdapter, categoryButtons);
    }
}
