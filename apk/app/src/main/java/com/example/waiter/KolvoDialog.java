package com.example.waiter;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;

import androidx.annotation.NonNull;
import java.lang.ref.WeakReference;

/**
 * Custom dialog for quantity input
 * Uses WeakReference for listener to prevent memory leaks
 */
public class KolvoDialog extends Dialog implements View.OnClickListener {

    private EditText kolvoEdt;
    private Button okBtn;
    private WeakReference<OnItemClickListener> itemClickListenerRef;
    private Context context;

    public void setItemClickListener(OnItemClickListener itemClickListener) {
        // Use WeakReference to prevent memory leaks
        this.itemClickListenerRef = new WeakReference<>(itemClickListener);
    }

    public KolvoDialog(@NonNull Context context) {
        super(context);
        this.context = context;

    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.custom_dialog);
        setCanceledOnTouchOutside(false);
        okBtn = (Button) findViewById(R.id.dialogLoginBtn);
        okBtn.setOnClickListener(this);
        kolvoEdt = (EditText) findViewById(R.id.dialogNameEt);
        kolvoEdt.requestFocus();
        kolvoEdt.postDelayed(new Runnable() {
            @Override
            public void run() {
                InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(kolvoEdt, InputMethodManager.SHOW_IMPLICIT);
                }
            }
        }, 100);

    }


    @Override
    public void onClick(View v) {

        if (v.getId()== R.id.dialogLoginBtn){
            String kolvoText = kolvoEdt.getText().toString().trim();
            
            // Bo'sh yoki noto'g'ri qiymatni tekshirish
            if (kolvoText.isEmpty()) {
                return; // Bo'sh bo'lsa hech narsa qilmaslik
            }
            
            // Vergulni nuqtaga almashtirish (ba'zi tizimlarda kasr vergul bilan)
            kolvoText = kolvoText.replace(',', '.');
            
            try {
                double kolvoValue = Double.parseDouble(kolvoText);
                
                // Agar 0 kiritilsa, dialogni yopish lekin qiymatni qabul qilmaslik
                if (kolvoValue == 0) {
                    // Klaviaturani yopish
                    InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
                    imm.hideSoftInputFromWindow(kolvoEdt.getWindowToken(), 0);
                    // Dialogni yopish
                    dismiss();
                    return; // Callback ni chaqirmaslik (qiymatni qabul qilmaslik)
                }
                
                // Agar 100 dan katta son kiritilsa, 1000 ga bo'lib natijani editga qo'yish
                if (kolvoValue >= 100) {
                    kolvoValue = kolvoValue / 1000.0;
                    // Formatlash: maksimum 3 ta kasr (x.xxx)
                    kolvoText = formatQuantity(kolvoValue);
                    kolvoEdt.setText(kolvoText);
                    return; // Dialogni yopmasdan, foydalanuvchiga natijani ko'rsatish
                }
                
                // Formatlash: maksimum 3 ta kasr (x.xxx)
                kolvoText = formatQuantity(kolvoValue);
                
            } catch (NumberFormatException e) {
                // Agar raqam bo'lmasa, dialogni yopmaslik
                return;
            }
            
            // Klaviaturani yopish
            InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
            imm.hideSoftInputFromWindow(kolvoEdt.getWindowToken(), 0);
            
            // Dialogni yopish (callback dan oldin!)
            dismiss();
            
            // Safely call listener through WeakReference
            OnItemClickListener listener = itemClickListenerRef != null ? itemClickListenerRef.get() : null;
            if (listener != null) {
                listener.onItemClick(v, kolvoText);
            }
        }
    }
    
    /**
     * Sonni formatlash: maksimum 3 ta kasr (x.xxx)
     * 0.8999999999 -> 0.9
     * 1.0 -> 1
     * 2.555 -> 2.555
     */
    private String formatQuantity(double value) {
        // 3 ta kasrgacha yaxlitlash
        double rounded = Math.round(value * 1000.0) / 1000.0;
        
        // Agar butun son bo'lsa, .0 ni olib tashlash
        if (rounded == (long) rounded) {
            return String.valueOf((long) rounded);
        }
        
        // Ortiqcha nollarni olib tashlash
        String formatted = String.format("%.3f", rounded);
        // Oxiridagi nollarni olib tashlash (0.900 -> 0.9)
        formatted = formatted.replaceAll("0+$", "");
        // Agar nuqta oxirida qolsa, uni ham olib tashlash (1. -> 1)
        formatted = formatted.replaceAll("\\.$", "");
        
        return formatted;
    }


    public interface OnItemClickListener {
        void onItemClick(View view, String obj);
    }
}
