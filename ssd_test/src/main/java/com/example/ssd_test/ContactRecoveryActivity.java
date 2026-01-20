package com.example.ssd_test;

import static android.widget.Toast.LENGTH_LONG;
import static android.widget.Toast.LENGTH_SHORT;
import static android.widget.Toast.makeText;


import android.Manifest;
import android.content.ContentProviderOperation;
import android.content.OperationApplicationException;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;

import com.google.android.material.snackbar.Snackbar;

import androidx.appcompat.app.AppCompatActivity;

import android.os.RemoteException;
import android.provider.ContactsContract;
import android.util.Base64;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.documentfile.provider.DocumentFile;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.security.MessageDigest;
import java.util.ArrayList;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

public class ContactRecoveryActivity extends AppCompatActivity {


    private static final int REQUEST_CONTACT_PERMISSION = 101;
    private static final String PREFS_NAME = "BackupPrefs";
    private static final String SSD_URI_KEY = "ssd_uri";
    // AES Key，必须是 16/24/32 字节
    private static final String SECRET_KEY = "12345qwert";
    private static final String AES_MODE = "AES/ECB/PKCS5Padding";


    private ProgressBar progressBar;
    private TextView progressText;
    private Button backButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setContentView(R.layout.activity_contact_recovery);

        progressBar = findViewById(R.id.backupProgressBar);
        progressText = findViewById(R.id.progressText);
        backButton = findViewById(R.id.finish);
        backButton.setOnClickListener(v -> {
            // 3. 结束当前 Activity，返回上一个界面
            finish();
        });
        super.onCreate(savedInstanceState);
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_CONTACTS)
                != PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, android.Manifest.permission.WRITE_CONTACTS)
                        != PackageManager.PERMISSION_GRANTED) {

            ActivityCompat.requestPermissions(this,
                    new String[]{android.Manifest.permission.READ_CONTACTS,
                            Manifest.permission.WRITE_CONTACTS},
                    REQUEST_CONTACT_PERMISSION);
        } else {
            new RestoreTask().execute();
        }
    }
    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CONTACT_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                new RestoreTask().execute();
            } else {
                makeText(this, "权限被拒绝，无法操作联系人", LENGTH_SHORT).show();
            }
        }
    }

    private static SecretKeySpec generateKey(String password) throws Exception {
        final MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] bytes = password.getBytes("UTF-8");
        digest.update(bytes, 0, bytes.length);
        byte[] key = digest.digest(); // 32字节
        return new SecretKeySpec(key, "AES");
    }
    private String decrypt(String base64Data) throws Exception {
        SecretKeySpec keySpec = generateKey(SECRET_KEY);
        Cipher cipher = Cipher.getInstance(AES_MODE);
        cipher.init(Cipher.DECRYPT_MODE, keySpec);
        byte[] decoded = Base64.decode(base64Data, Base64.DEFAULT);
        byte[] decrypted = cipher.doFinal(decoded);
        return new String(decrypted);
    }



    // ========== 恢复任务 ==========
    private class RestoreTask extends AsyncTask<Void, Integer, String> {
        @Override
        protected void onPreExecute() {
            progressBar.setProgress(0);
            progressText.setText("正在准备恢复联系人...");
        }

        @Override
        protected String doInBackground(Void... voids) {
            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            String savedUri = prefs.getString(SSD_URI_KEY, null);
            if (savedUri == null) {
                return "未设置备份路径";
            }
            Uri ssdUri = Uri.parse(savedUri);

            DocumentFile pickedDir = DocumentFile.fromTreeUri(ContactRecoveryActivity.this, ssdUri);
            if (pickedDir == null) {
                return "无法访问存储目录";
            }

            DocumentFile backupFile = pickedDir.findFile("备份").findFile("contacts_backup.txt");
            if (backupFile == null) {
                return "未找到备份文件";
            }

            StringBuilder encryptedContent = new StringBuilder();
            try (InputStream is = getContentResolver().openInputStream(backupFile.getUri());
                 BufferedReader br = new BufferedReader(new InputStreamReader(is))) {
                String line;
                while ((line = br.readLine()) != null) {
                    encryptedContent.append(line);
                }
            } catch (IOException e) {
                return "读取备份文件失败: " + e.getMessage();
            }

            String decryptedData;
            try {
                decryptedData = decrypt(encryptedContent.toString());
            } catch (Exception e) {
                return "解密失败: " + e.getMessage();
            }

            String[] contactLines = decryptedData.split("\n");
            int total = contactLines.length;
            int index = 0;

            for (String contactLine : contactLines) {
                if (contactLine.trim().isEmpty()) continue;

                String[] parts = contactLine.split(",");
                String name = parts[0];
                String phone = parts.length > 1 ? parts[1] : null;

                ArrayList<ContentProviderOperation> ops = new ArrayList<>();

                ops.add(ContentProviderOperation.newInsert(
                                ContactsContract.RawContacts.CONTENT_URI)
                        .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                        .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                        .build());

                ops.add(ContentProviderOperation.newInsert(
                                ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(ContactsContract.Data.MIMETYPE,
                                ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
                        .build());

                if (phone != null) {
                    ops.add(ContentProviderOperation.newInsert(
                                    ContactsContract.Data.CONTENT_URI)
                            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                            .withValue(ContactsContract.Data.MIMETYPE,
                                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                            .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
                            .withValue(ContactsContract.CommonDataKinds.Phone.TYPE,
                                    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
                            .build());
                }

                try {
                    getContentResolver().applyBatch(ContactsContract.AUTHORITY, ops);
                } catch (RemoteException | OperationApplicationException e) {
                    return "恢复失败: " + e.getMessage();
                }

                index++;
                publishProgress(index, total);
            }

            return "联系人恢复完成！";
        }

        @Override
        protected void onProgressUpdate(Integer... values) {
            int progress = values[0];
            int total = values[1];
            progressBar.setMax(total);
            progressBar.setProgress(progress);
            progressText.setText("正在恢复联系人: " + progress + "/" + total);
        }

        @Override
        protected void onPostExecute(String result) {
            progressText.setText(result);
            makeText(ContactRecoveryActivity.this, result, LENGTH_LONG).show();
        }
    }


}