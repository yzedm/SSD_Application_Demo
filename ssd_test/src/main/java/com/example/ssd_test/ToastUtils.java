package com.example.ssd_test;

import android.content.Context;
import android.widget.Toast;

public class ToastUtils {
    private static Toast currentToast;

    public static void show(Context context, String message) {
        if (currentToast != null) {
            currentToast.cancel(); // 取消前一个 Toast
        }
        currentToast = Toast.makeText(context, message, Toast.LENGTH_SHORT);
        currentToast.show();
    }
}
