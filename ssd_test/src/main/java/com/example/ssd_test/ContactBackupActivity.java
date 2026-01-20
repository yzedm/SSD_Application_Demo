package com.example.ssd_test;

import static android.widget.Toast.*;
import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ContentResolver;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.util.Base64;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.documentfile.provider.DocumentFile;
import java.io.IOException;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

public class  ContactBackupActivity extends AppCompatActivity {

    private static final int REQUEST_CONTACT_PERMISSION = 100;
    private static final String PREFS_NAME = "BackupPrefs";
    private static final String SSD_URI_KEY = "ssd_uri";

    // AES Key，必须是 16/24/32 字节
    private static final String SECRET_KEY = "12345qwert";
    private static final String AES_MODE = "AES/ECB/PKCS5Padding";

    private ProgressBar progressBar;
    private TextView progressText;
    private Button backButton;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_contact_backup);

        progressBar = findViewById(R.id.backupProgressBar);
        progressText = findViewById(R.id.progressText);
        backButton = findViewById(R.id.finish);

        backButton.setOnClickListener(v -> {
            // 3. 结束当前 Activity，返回上一个界面
            finish();
        });
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS)
                != PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_CONTACTS)
                        != PackageManager.PERMISSION_GRANTED) {

            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.READ_CONTACTS,
                            Manifest.permission.WRITE_CONTACTS},
                    REQUEST_CONTACT_PERMISSION);
        } else {
            new BackupTask().execute();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CONTACT_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                new BackupTask().execute();
            } else {
                makeText(this, "权限被拒绝，无法操作联系人", LENGTH_SHORT).show();
            }
        }
    }

    // ========== AES 加解密工具 ==========
    private String encrypt(String data) throws Exception {
        SecretKeySpec keySpec = generateKey(SECRET_KEY);
        Cipher cipher = Cipher.getInstance(AES_MODE);
        cipher.init(Cipher.ENCRYPT_MODE, keySpec);
        byte[] encrypted = cipher.doFinal(data.getBytes());
        return Base64.encodeToString(encrypted, Base64.DEFAULT);
    }


    private static SecretKeySpec generateKey(String password) throws Exception {
        final MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] bytes = password.getBytes("UTF-8");
        digest.update(bytes, 0, bytes.length);
        byte[] key = digest.digest(); // 32字节
        return new SecretKeySpec(key, "AES");
    }
    // ========== 备份任务 ==========
    private class BackupTask extends AsyncTask<Void, Integer, String> {
        @Override
        protected void onPreExecute() {
            progressBar.setProgress(0);
            progressText.setText("正在准备备份...");
        }

        @Override
        protected String doInBackground(Void... voids) {
            String savedUri = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString(SSD_URI_KEY, null);

            if (savedUri == null) {
                return "未设置备份路径，请先选择存储位置";
            }
            Uri ssdUri = Uri.parse(savedUri);

            DocumentFile pickedDir = DocumentFile.fromTreeUri(ContactBackupActivity.this, ssdUri);
            if (pickedDir == null || !pickedDir.canWrite()) {
                ToastUtils.show(getApplicationContext(), "存储路径不可用");
            }
            // 查找是否已有 "备份" 子目录
            DocumentFile backupDir = null;
            for (DocumentFile file : pickedDir.listFiles()) {
                if (file.isDirectory() && "备份".equals(file.getName())) {
                    backupDir = file;
                    for (DocumentFile file2 : backupDir.listFiles()) {
                        if (file2.isDirectory() && "Contact".equals(file.getName())){
                            backupDir = file2;
                        }
                    }

                    break;
                }
            }
            // 如果没有就创建
            if (backupDir == null) {
                backupDir = pickedDir.createDirectory("备份");
            }

            DocumentFile oldFile = backupDir.findFile("contacts_backup.txt");
            if (oldFile != null && oldFile.exists()) {
                if (!oldFile.delete()) {
                    return "无法删除旧的备份文件";
                }
            }

            DocumentFile backupFile = backupDir.createFile("text/plain", "contacts_backup.txt");
            if (backupFile == null) {
                return "无法创建备份文件";
            }

            ContentResolver resolver = getContentResolver();
            Cursor cursor = resolver.query(
                    ContactsContract.Contacts.CONTENT_URI,
                    null, null, null, null);

            if (cursor == null) return "读取联系人失败";

            int total = cursor.getCount();
            publishProgress(0, total);

            StringBuilder sb = new StringBuilder();
            int index = 0;

            while (cursor.moveToNext()) {
                @SuppressLint("Range")
                String id = cursor.getString(cursor.getColumnIndex(ContactsContract.Contacts._ID));
                @SuppressLint("Range")
                String name = cursor.getString(cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME));

                sb.append(name != null ? name : "未命名");

                @SuppressLint("Range")
                int hasPhone = cursor.getInt(cursor.getColumnIndex(ContactsContract.Contacts.HAS_PHONE_NUMBER));
                if (hasPhone > 0) {
                    Set<String> phoneSet = new HashSet<>();
                    Cursor pCursor = resolver.query(
                            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                            null,
                            ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?",
                            new String[]{id}, null);
                    while (pCursor != null && pCursor.moveToNext()) {
                        @SuppressLint("Range")
                        String phone = pCursor.getString(
                                pCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER));
                        if (phone != null) {
                            phoneSet.add(phone.replaceAll("[\\s-]", ""));
                        }
                    }
                    if (pCursor != null) pCursor.close();

                    for (String phone : phoneSet) {
                        sb.append(",").append(phone);
                    }
                }
                sb.append("\n");

                index++;
                publishProgress(index, total);
            }
            cursor.close();

            String dataToSave;
            try {
                dataToSave = encrypt(sb.toString());
            } catch (Exception e) {
                return "加密失败: " + e.getMessage();
            }

            try (OutputStream os = getContentResolver().openOutputStream(backupFile.getUri())) {
                os.write(dataToSave.getBytes());
            } catch (IOException e) {
                return "保存文件失败: " + e.getMessage();
            }
            String url = buildFriendlyPath(backupFile);

            return "备份完成，文件保存在: " + url;
        }

        @Override
        protected void onProgressUpdate(Integer... values) {
            int progress = values[0];
            int total = values[1];
            progressBar.setMax(total);
            progressBar.setProgress(progress);
            progressText.setText("正在备份联系人: " + progress + "/" + total);
        }

        @Override
        protected void onPostExecute(String result) {
            progressText.setText(result);
            makeText(ContactBackupActivity.this, result, LENGTH_LONG).show();
        }
    }
    public String buildFriendlyPath(DocumentFile directory) {
        StringBuilder path = new StringBuilder("固态盘根目录");

        // 尝试构建路径
        List<String> pathSegments = new ArrayList<>();
        DocumentFile current = directory;

        // 收集路径段
        while (current != null) {
            String name = current.getName();
            if (name != null && !name.isEmpty()) {
                {
                    pathSegments.add(0, name);
                }
            }
            current = current.getParentFile();

        }

        // 从备份开始显示路径
        int startIndex = -1;
        for (int i = 0; i < pathSegments.size(); i++) {
            if ("test".equals(pathSegments.get(i))) {
                startIndex = i;
                break;
            }
        }

        // 如果找到备份文件夹，显示从备份开始的路径
        if (startIndex >= 0) {
            for (int i = startIndex; i < pathSegments.size(); i++) {
                path.append("/").append(pathSegments.get(i));
            }
        }
        // 如果没找到备份文件夹，但至少有最后一个文件夹名
        else if (!pathSegments.isEmpty()) {
            path.append("/").append(pathSegments.get(pathSegments.size() - 1));
        }

        return path.toString();
    }


}
