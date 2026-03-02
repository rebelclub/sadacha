package com.example.waiter.util;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

public class ErrorHandler {
    private static Toast currentToast = null;
    private static AlertDialog currentDialog = null;
    private static Handler handler = new Handler(Looper.getMainLooper());

    private static boolean isActivityUsable(Activity activity) {
        if (activity == null) return false;
        if (activity.isFinishing()) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            if (activity.isDestroyed()) return false;
        }
        return true;
    }

    private static void safeDismissDialog() {
        try {
            if (currentDialog != null && currentDialog.isShowing()) {
                currentDialog.dismiss();
            }
        } catch (Exception ignored) {
        } finally {
            currentDialog = null;
        }
    }

    public static void showError(final Activity activity, final String message) {
        handler.post(() -> {
            if (!isActivityUsable(activity)) {
                return;
            }
            // Cancel previous Toast
            if (currentToast != null) currentToast.cancel();
            // Cancel previous Dialog
            safeDismissDialog();
            // Show only one error (Toast for now)
            currentToast = Toast.makeText(activity.getApplicationContext(), message, Toast.LENGTH_LONG);
            currentToast.show();
        });
    }

    // Optionally, show dialog instead of Toast
    public static void showErrorDialog(final Activity activity, final String message) {
        handler.post(() -> {
            if (!isActivityUsable(activity)) {
                return;
            }
            safeDismissDialog();
            AlertDialog.Builder builder = new AlertDialog.Builder(activity);
            builder.setTitle("Ошибка");
            builder.setMessage(message);
            builder.setPositiveButton("OK", (dialog, which) -> dialog.dismiss());
            currentDialog = builder.create();
            currentDialog.show();
        });
    }

    // Cancel all errors (for example, before showing a new one)
    public static void cancelAll() {
        handler.post(() -> {
            if (currentToast != null) currentToast.cancel();
            safeDismissDialog();
        });
    }
}
