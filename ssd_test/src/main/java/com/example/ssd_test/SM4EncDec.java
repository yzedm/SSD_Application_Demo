package com.example.ssd_test;

import static com.example.ssd_test.MediaBackupActivity.PREFS_NAME;
import static com.example.ssd_test.MediaBackupActivity.SSD_URI_KEY;
import static java.security.AccessController.getContext;

import android.os.Bundle;

import com.google.android.material.snackbar.Snackbar;

import androidx.appcompat.app.AppCompatActivity;

import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.navigation.NavController;
import androidx.navigation.Navigation;
import androidx.navigation.ui.AppBarConfiguration;
import androidx.navigation.ui.NavigationUI;

import com.example.ssd_test.databinding.ActivitySm4EncDecBinding;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

public class SM4EncDec extends AppCompatActivity {
    private byte[] key;
    private byte[] iv;

    private File plainFile;
    private File encryptedFile;
    private File decryptedFile;

    @Override
    public void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sm4_enc_dec);
        findViewById(R.id.SM4_ENC).setOnClickListener(f -> encryptFile());
        findViewById(R.id.SM4_DEC).setOnClickListener(f -> decryptFile());

        // 初始化文件
        initTestFiles();
    }

    private void  encryptFile(){
        try {
            key = SM4Utils.generateKey();
            iv = SM4Utils.generateIV();
            SM4Utils.encryptFile(plainFile, encryptedFile, key, iv);
            Toast.makeText(this, "加密成功", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Log.e("ENC LOG", "加密失败", e);
            Toast.makeText(this, "加密失败", Toast.LENGTH_SHORT).show();
        }
    }

    private void  decryptFile(){
        try {
            if (key == null || iv == null) {
                Toast.makeText(this, "请先加密生成密钥", Toast.LENGTH_SHORT).show();
                return;
            }
            SM4Utils.decryptFile(encryptedFile, decryptedFile, key, iv);
            Toast.makeText(this, "解密成功", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Log.e("DEC LOG", "解密失败", e);
            Toast.makeText(this, "解密失败", Toast.LENGTH_SHORT).show();
        }
    }


    private void initTestFiles() {
        try {

            plainFile = new File(getFilesDir(), "plain.txt");
            encryptedFile = new File(getFilesDir(), "encrypted.sm4");
            decryptedFile = new File(getFilesDir(), "decrypted.txt");

            if (!plainFile.exists()) {
                try (FileOutputStream fos = new FileOutputStream(plainFile)) {
                    fos.write("这是需要加密的内容。Hello SM4!".getBytes(StandardCharsets.UTF_8));
                }
            }
        } catch (Exception e) {
            Log.e("TAG", "初始化文件失败", e);
        }
    }
}