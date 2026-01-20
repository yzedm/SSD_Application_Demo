package com.example.ssd_test;

import static android.app.PendingIntent.FLAG_UPDATE_CURRENT;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.hardware.usb.UsbRequest;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import android.webkit.MimeTypeMap;
import android.widget.Button;

import android.widget.PopupWindow;

import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.documentfile.provider.DocumentFile;
import androidx.fragment.app.Fragment;
import com.example.fragment.HomeFragment;
import com.example.fragment.PhoneFragment;
import com.example.fragment.SsdFragment;
import com.google.android.material.bottomnavigation.BottomNavigationView;


import java.io.IOException;

import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;


public class MainActivity extends AppCompatActivity {


    private UsbManager usbManager;//用于访问USB设备并请求权限
    public UsbDevice usbDevice; //表示已检测到的USB设备（如SSD固态盘）
    private UsbDeviceConnection connection;//建立与USB设备的通信连接
    private UsbInterface usbInterface;//表示USB设备上的接口，用于数据传输

    private UsbEndpoint endpoint;
    UsbEndpoint inEndpoint = null;
    UsbEndpoint outEndpoint = null;

    private static final int REQUEST_CODE_PICK_PHOTOS = 100;
    private static final int REQUEST_CODE_SELECT_SSD = 101;
    private Uri ssdBackupUri;  // 用户选择的SSD目录Uri
    private Boolean Connectstatus =false;
    private BottomNavigationView bottomNavigationView;

    private SsdFragment SsdFragment;
    private HomeFragment HomeFragment;
    private PhoneFragment PhoneFragment;
    private Fragment activeFragment; // 当前显示的Fragment
    // 存储已创建的 Fragment 实例
    private static final String ACTION_USB_PERMISSION = "com.example.ssd_test.USB_PERMISSION";

    /*一键备份*/
    @SuppressLint("MissingInflatedId")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        /*申请权限*/

        // 初始化所有Fragment
        if (savedInstanceState == null) {
            // 只在第一次创建时初始化Fragment
            HomeFragment = new HomeFragment();
            SsdFragment = new SsdFragment();
            PhoneFragment = new PhoneFragment();
            // SsdFragment
            getSupportFragmentManager().beginTransaction()
                    .add(R.id.fragment_container, HomeFragment, "HOME")
                    .hide(HomeFragment)
                    .add(R.id.fragment_container, SsdFragment, "SSD")
                    .hide(SsdFragment)
                    .add(R.id.fragment_container, PhoneFragment, "PHONE")
                    .hide(PhoneFragment)
                    .show(SsdFragment)
                    .commit();
            activeFragment = SsdFragment;
        }
        bottomNavigationView = findViewById(R.id.bottomNavigationView);
        // 底部导航设置
        bottomNavigationView.setSelectedItemId(R.id.nav_ssd); // 设置默认选中SSD界面
        bottomNavigationView.setOnItemSelectedListener(item -> {
            // 根据点击的菜单项ID切换相应的Fragment
            int itemId = item.getItemId();
            if (itemId == R.id.nav_home) {
                switchFragment(HomeFragment);
                return true;
            } else if (itemId == R.id.nav_ssd) {
                switchFragment(SsdFragment);
                return true;
            } else if (itemId == R.id.nav_phone) {
                switchFragment(PhoneFragment);
                return true;
            }
            return false;
        });
        Log.d("TAG-ONCREATE", "onCreate: 主界面加载成功");
        /*获取usb管理类*/
        usbManager = (UsbManager) getSystemService(Context.USB_SERVICE);
        if (usbManager != null){
            Log.d("TAG-ONCREATE", "onCreate: 获取usb管理类成功");
        }
        /*注册插拔设备监听器(插入，拔出，获取权限)*/
        registerUsbReceiver();
        Log.d("TAG-ONCREATE", "onCreate: 监听器初始化成功");
        /*检测到插入设备,初始化Device对象*/
        if(detectDevice()){
            Log.d("TAG-ONCREATE", "onCreate: 检测到输入设备");
            if(!usbManager.hasPermission(usbDevice)){
                Log.d("TAG-ONCREATE", "检测到固态盘，并未获取权限");
                    requestSsdPermission(usbDevice);
                Log.d("TAG-ONCREATE", "获取权限成功");
            }else{
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                   connectToDevice(usbDevice);
                    Log.d("TAG-ONCREATE", "获取权限成功，连接固态盘");
                }, 500);//延迟展示连接动画
            }
        }
    }

    // 切换Fragment的方法
    private void switchFragment(Fragment fragment) {
        if (fragment != null && fragment != activeFragment) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .hide(activeFragment)
                    .show(fragment)
                    .commit();
            activeFragment = fragment;
        }
    }
    /**
     * 检查当前设备是否为小米设备
     */
    private boolean isXiaomiDevice() {
        String manufacturer = android.os.Build.MANUFACTURER;
        return "xiaomi".equalsIgnoreCase(manufacturer);
    }
    private void initForMIUI() {
        try {




        } catch (Exception e) {
            Log.e("App", "MIUI initialization failed", e);
        }
    }
    @Override
    protected void onDestroy() {
        super.onDestroy();
        unregisterUsbReceiver();

    }
        /*检测安卓手机是否外接本SSD设备*/
    private Boolean detectDevice() {
        //查找设备数量
        HashMap<String, UsbDevice> deviceList = usbManager.getDeviceList();
        if (deviceList.isEmpty()) {
            ToastUtils.show(this,"请先连接SSD固态盘");
            Log.d("ON CREATE", "detectDevice() 设备为空");
            return false;
        } else {
            // 4.遍历查找usb设备
            for (UsbDevice devices : deviceList.values()) {
                // 检查是否为SSD设备（需要根据实际SSD特征调整）
                if (isSSDDevice(devices)) {
                    ToastUtils.show(this,"检测到SSD固态盘连接");
                    Log.d("ON CREATE", "detectDevice() 检测到SSD固态盘连接");
                    usbDevice = devices;
                }else {
                    return false;
                }
            }
            return true;
        }
    }
    /*查看设备信息，是否为指定设备*/
    private boolean isSSDDevice(UsbDevice device) {
        if (device == null) {
            Log.w("ON CREATE", "isSSDDevice() 设备为空");
            return false;
        }

        int vendorId = device.getVendorId(); // 设备厂商ID
        int productId = device.getProductId(); // 设备产品ID
        String deviceName = device.getDeviceName(); // 系统分配的设备名
        String manufacturerName = device.getManufacturerName(); // 厂商名（部分设备可能为null）
        String productName = device.getProductName(); // 产品名（部分设备可能为null）
        int interfaceCount = device.getInterfaceCount();

        // 打印格式化信息
        @SuppressLint("DefaultLocale") String logInfo = String.format(
                "🔌 USB 设备信息：\n" +
                        "  📦 Device Name      : %s\n" +
                        "  🏭 Manufacturer     : %s\n" +
                        "  📄 Product Name     : %s\n" +
                        "  🆔 Vendor ID        : 0x%04x\n" +
                        "  🆔 Product ID       : 0x%04x\n" +
                        "  🔗 Interface Count  : %d",
                deviceName,
                manufacturerName != null ? manufacturerName : "Unknown",
                productName != null ? productName : "Unknown",
                vendorId,
                productId,
                interfaceCount
        );

        Log.d("ON CREATE", "isSSDDevice()"+logInfo);

        // 示例判断：根据你自己的 SSD 设备 Vendor 和 Product ID 判断
        return vendorId == 0x152d & productId == 0x0583;
    }




    /*为已检测到的SSD设备请求访问权限（弹出授权对话框）*/
    public void requestSsdPermission(UsbDevice device) {
        SsdFragment.updateProgress(0);
        if (usbDevice == null) {
            ToastUtils.show(this, "未检测到SSD设备");
            return;
        }
        SsdFragment.updateProgress(20);

        // 检查是否为小米设备
        boolean isXiaomiDevice = isXiaomiDevice();


        // 创建用于权限请求的Intent
        Intent intent = new Intent(ACTION_USB_PERMISSION);
        @SuppressLint("MutableImplicitPendingIntent") PendingIntent pendingIntent = PendingIntent.getBroadcast(
                this,
                0,
                intent,
                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
        );

        if (isXiaomiDevice) {
            // 小米设备上需要确保权限请求不会被系统拦截
            try {
                // 针对MIUI的特殊处理
                miuiPreRequestPermission();
            } catch (Exception e) {
                Log.e("SSD", "MIUI permission pre-request failed", e);
            }
        }

        SsdFragment.updateProgress(40);
        // 3. 正确发起权限请求
        if (device != null && isSSDDevice(device)) {
            if (isXiaomiDevice) {
                // 在小米设备上，先尝试检查是否已授权
                if (usbManager.hasPermission(device)) {
                    handleSsdPermissionGranted(device);
                } else {
                    // 异步向用户获取权限
                    usbManager.requestPermission(device, pendingIntent);
                    // 在小米设备上显示更明确的提示
                    ToastUtils.show(this, "请在弹出的对话框中授予USB设备访问权限");
                }
            } else {
                /*异步向用户获取权限*/
                usbManager.requestPermission(device, pendingIntent);
            /*usbManager.requestPermission(device, pendingIntent) 是一个 异步操作，
            它会弹出系统对话框请求用户授权（如果之前没有授权过），
            或者自动授权（如果用户设置了“总是允许”）。*/
            }
        }
        SsdFragment.updateProgress(50);
        ToastUtils.show(this, "检测到SSD设备");

    }
    /**
     * 针对MIUI系统的预处理
     */
    private void miuiPreRequestPermission() {
        try {
            // 尝试获取MIUI版本
            Class<?> systemProperties = Class.forName("android.os.SystemProperties");
            Method getMethod = systemProperties.getDeclaredMethod("get", String.class);
            String miuiVersion = (String) getMethod.invoke(null, "ro.miui.ui.version.name");

            if (miuiVersion != null && !miuiVersion.isEmpty()) {
                Log.d("SSD", "MIUI Version: " + miuiVersion);

                // 根据MIUI版本执行不同的处理
                // 为了确保USB设备权限请求能在MIUI上正常工作，
                // 在某些情况下可能需要引导用户手动设置

                // 检查是否有自启动权限和后台运行权限
                boolean needsSpecialPermission = Integer.parseInt(miuiVersion.replaceAll("[^0-9]", "")) >= 12;

                if (needsSpecialPermission) {
                    // 对于MIUI 12及以上版本，可能需要特殊处理
                    // 这里可以添加一个提示对话框，引导用户手动设置权限
                    promptUserForMiuiSettings();
                }
            }
        } catch (Exception e) {
            Log.e("SSD", "Error checking MIUI version", e);
        }
    }
    /**
     * 提示用户进行MIUI特殊设置
     */
    private void promptUserForMiuiSettings() {
        // 可以创建一个对话框，指导用户进行必要的设置
        // 例如打开"设置 > 应用管理 > 您的应用 > 权限"
        // 并启用USB调试相关权限

        new AlertDialog.Builder(this)
                .setTitle("权限设置")
                .setMessage("在小米设备上，可能需要额外设置才能访问USB设备。请前往设置>应用管理>找到本应用>权限，并确保所有权限都已开启。")
                .setPositiveButton("去设置", (dialog, which) -> {
                    try {
                        Intent intent = new Intent();
                        intent.setAction(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        intent.setData(android.net.Uri.parse("package:" + getPackageName()));
                        startActivity(intent);
                    } catch (Exception e) {
                        Log.e("SSD", "Cannot open app settings", e);
                    }
                })
                .setNegativeButton("稍后", null)
                .show();
    }
    /**
     * 处理SSD权限已授予的情况
     */
    private void handleSsdPermissionGranted(UsbDevice device) {
        // 权限已获取，可以继续进行SSD操作
        SsdFragment.updateProgress(60);
        ToastUtils.show(this, "USB权限已获取，开始与SSD设备通信");
        // 这里可以添加与SSD通信的逻辑
    }
    /*广播接收器：注册的广播接收器在触发某些操作时会回调这个方法*/
    private final BroadcastReceiver usbReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(action)) {
                Log.d("USB-Listener", "检测到SSD设备接入");
                UsbDevice device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                // 设备插入
                if (device != null) {
                    usbDevice = device;
                    ToastUtils.show(context, "检测到SSD设备接入");
                    //如果启动app没有插入ssd设备
                    if (detectDevice() && isSSDDevice(usbDevice)) {
                        /*如果已经授权访问权限，直接连接*/
                        if(usbManager.hasPermission(usbDevice)){
                            ToastUtils.show(context, "授权成功");
                            connectToDevice(usbDevice);
                        }else{
                            requestSsdPermission(device);
                        }

                    }
                }
            } else if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(action)) {
                // 设备拔出
                Log.d("USB-Listener", "检测到SSD设备拔出");
                /*之前连接的Device设备的引用，由系统在Intent中传递*/
                UsbDevice device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);

                if (device != null) {
                    usbDevice = device;
                    Log.d("USB-Listener", "SSD 已拔出: " + device.getDeviceName());
                    // 在这里清理资源
                    releaseSsdResources(); // 你自己写的释放资源方法
                }
            } else if (ACTION_USB_PERMISSION.equals(action)) {
                Log.d("USB-Listener", "获取权限");
                UsbDevice device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                usbDevice = device;
                // 处理权限申请结果
                if (device != null) {
                    ToastUtils.show(context, "权限:" + intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false));
                }
                if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                    ToastUtils.show(context, "SSD权限授予成功");
                    connectToDevice(usbDevice);
                } else {
                    ToastUtils.show(context, "SSD权限被拒绝");
                }
            }
        }
    };
    private void releaseSsdResources() {
        Log.d("USB", "释放SSD资源中...");

        // 关闭 USB 连接
        if (connection != null) {
            try {
                connection.close();
                Log.d("USB", "✅ USB 连接已关闭");
            } catch (Exception e) {
                Log.e("USB", "关闭连接出错: " + e.getMessage());
            }
            connection = null;
        }

        // 清空设备引用
        if (usbDevice != null) {
            Log.d("USB", "✅ 清除设备引用: " + usbDevice.getDeviceName());
            usbDevice = null;
        }
        // 更新 UI（例如：进度条、按钮、文本）
        Connectstatus = false;
        SsdFragment.updateProgress(0);
        runOnUiThread(() -> {
            ToastUtils.show(this, "🔌 SSD 资源已释放");
            // 例如禁用某些按钮
            SsdFragment.setButtonsEnabled(false);
        });

        Log.d("USB", "✅ SSD资源释放完成");
    }
    // 4. 注册Receiver
    private void registerUsbReceiver() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED); // 监听设备接入
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED); // 监听设备拔出
        filter.addAction(ACTION_USB_PERMISSION); //监听获取usb权限

        // 修改后（Android 13+ 兼容写法）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED); // 或 RECEIVER_EXPORTED
        } else {
            registerReceiver(usbReceiver, filter);
        }
    }

    // 5. 注销Receiver
    private void unregisterUsbReceiver() {
        unregisterReceiver(usbReceiver);
    }


    public void BackupButtonClick(View view) {
        if (Connectstatus) {
            Intent intent = new Intent(this, MediaBackupActivity.class);
            startActivity(intent);
        } else {
            ToastUtils.show(this, "请先连接usb设备");
        }

    }

    public void reloadPhotoButtonClick(View view) {
        if (Connectstatus) {
            reloadPhoto();
        } else {
            ToastUtils.show(this, "请先连接usb设备");
           // Toast.makeText(this, "请先连接usb设备", Toast.LENGTH_SHORT).show();
        }
    }

    private void reloadPhoto() {
        if (ssdBackupUri == null) {
            ToastUtils.show(this, "请先选择备份路径");
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            startActivityForResult(intent, REQUEST_CODE_SELECT_SSD);
            return;
        }
        openGalleryToPickPhotos();
    }

    // 跳转图库选择照片
    private void openGalleryToPickPhotos() {
        Intent intent = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
        intent.setType("image/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true); // 允许多选
        startActivityForResult(intent, REQUEST_CODE_PICK_PHOTOS);

    }

    private void showSSDInfoDialog() {
        // 加载弹窗的布局文件（假设对话框布局为 dialog_ssd_info.xml）
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_ssd_info, null);
        PopupWindow popupWindow = new PopupWindow(dialogView,                        // 内容视图
                ViewGroup.LayoutParams.MATCH_PARENT, // 宽度
                ViewGroup.LayoutParams.MATCH_PARENT, // 高度
                true);
        // 允许焦点（如弹窗内有输入框时需要）
        popupWindow.setAnimationStyle(android.R.style.Animation_Translucent);

        popupWindow.setOutsideTouchable(true); // 允许点击外部关闭
        View rootView = getWindow().getDecorView();
        popupWindow.showAtLocation(rootView, Gravity.CENTER, 0, 0);

//        byte [] smartinfo = SendataSmart();
//        byte overallHealthStatus = smartinfo[2];
//        boolean isHealthy = (overallHealthStatus == 0x00);
//        Log.d("SMART", "健康状态: " + (isHealthy ? "正常" : "警告"));
//        for (int i = 0; i < 30; i++) {
//            int offset = 362 + i * 12; // 每条属性起始位置
//            byte attributeId = smartinfo[offset];
//            if (attributeId == 0x09) { // 匹配通电次数属性ID
//                // 提取rawValue（小端模式，字节0为最低有效位）
//                long powerOnHours = ((smartinfo[offset + 7] & 0xFFL) << 0) |
//                        ((smartinfo[offset + 6] & 0xFFL) << 8) |
//                        ((smartinfo[offset + 5] & 0xFFL) << 16) |
//                        ((smartinfo[offset + 4] & 0xFFL) << 24);
//                Log.d("SMART", "通电次数: " + powerOnHours + " 小时");
//                break;
//            }
//        }
//        for (int i = 0; i < 30; i++) {
//            int offset = 362 + i * 12;
//            byte attributeId = smartinfo[offset];
//            if (attributeId == (byte)0xC2 || attributeId == (byte)0xAE) { // 温度属性ID
//                int temperature = (smartinfo[offset + 7] & 0xFF); // 直接读第一个字节（摄氏度）
//                Log.d("SMART", "温度: " + temperature + " °C");
//                break;
//            }
//        }
        Log.d("HOME", "MESSAGE SSD");
        // 设置关闭按钮（布局中需有 btn_close）
        Button btnClose = dialogView.findViewById(R.id.btn_close);
        btnClose.setOnClickListener(v -> popupWindow.dismiss());
    }

    /*连接到SSD设备，没有获取权限*/
    private Boolean connectToDevice(UsbDevice device) {
        SsdFragment.updateProgress(60);
        usbInterface = device.getInterface(0);
        //USB端点获取
        int endpointCount = usbInterface.getEndpointCount();
        for (int j = 0; j < endpointCount; j++) {
            endpoint = usbInterface.getEndpoint(j);
            if (endpoint.getDirection() == UsbConstants.USB_DIR_IN &&
                    endpoint.getType() == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                inEndpoint = endpoint;
                Log.d("USB-CONNECT", "获取到输入端点(in)" + inEndpoint);
            } else if (endpoint.getDirection() == UsbConstants.USB_DIR_OUT &&
                    endpoint.getType() == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                outEndpoint = endpoint;
                Log.d("USB-CONNECT", "获取到输出端点(out)" + outEndpoint);
            }
        }
        SsdFragment.updateProgress(80);
        /*1.建立连接 声明占用接口*/
        connection = usbManager.openDevice(device);
       if(connection!=null) {
          // boolean claimed = connection.claimInterface(usbInterface, true);

           if (connection != null ) {
               Connectstatus = true;
               Log.d("USB-CONNECT", "连接建立成功");
               SsdFragment.updateProgress(100);
               SsdFragment.setButtonsEnabled(true);
               ToastUtils.show(this, "连接到SSD硬盘成功");
               return true;
           } else {
               Connectstatus = false;
               Log.d("USB-CONNECT", "连接建立失败");
               connection.close();
               connection = null;
               SsdFragment.updateProgress(80);
               ToastUtils.show(this, "无法连接到USB设备");
               return false;
           }

    }
       return false;
    }

    // 处理返回结果
    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        if (requestCode == REQUEST_CODE_SELECT_SSD) {
            // 用户选择SSD目录
            ssdBackupUri = data.getData();
            getContentResolver().takePersistableUriPermission(ssdBackupUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } else if (requestCode == REQUEST_CODE_PICK_PHOTOS) {
            // 用户选择照片
            ClipData clipData = data.getClipData();
            List<Uri> selectedUris = new ArrayList<>();
            if (clipData != null) {
                for (int i = 0; i < clipData.getItemCount(); i++) {
                    selectedUris.add(clipData.getItemAt(i).getUri());
                }
            } else if (data.getData() != null) {
                selectedUris.add(data.getData());
            }
            if (!selectedUris.isEmpty()) {
                new BackupTask().execute(selectedUris); // 启动异步备份
            }
        }
    }

    private class BackupTask extends AsyncTask<List<Uri>, Integer, Boolean> {


        // 定义更小的缓冲区和批处理常量
        private static final int BUFFER_SIZE = 8192; // 8KB缓冲区，减少内存占用
        @Override
        protected void onPreExecute() {
            SsdFragment.updateProgress(0);

        }
        @Override
        protected Boolean doInBackground(List<Uri>... urisList) {
            List<Uri> selectedUris = urisList[0];
            int total = selectedUris.size();
            int current = 0;

            try {
                DocumentFile ssdDir = DocumentFile.fromTreeUri(MainActivity.this, ssdBackupUri);
                if (ssdDir == null || !ssdDir.exists()) {
                    return false;
                }

                // 每5张图片处理一批
                for (int i = 0; i < selectedUris.size(); i += 5) {
                    // 获取当前批次的图片
                    int endIndex = Math.min(i + 5, selectedUris.size());
                    for (int j = i; j < endIndex; j++) {
                        Uri uri = selectedUris.get(j);
                        current++;
                        publishProgress((current * 100) / total);

                        try (InputStream in = getContentResolver().openInputStream(uri)) {
                            if (in == null) continue;

                            // 生成文件名
                            String fileName = "backup_" + System.currentTimeMillis() + "_" + current + getFileExtension(uri);
                            DocumentFile newFile = ssdDir.createFile(getMimeType(uri), fileName);

                            // 写入SSD
                            try (OutputStream out = getContentResolver().openOutputStream(newFile.getUri())) {
                                if (out == null) continue;

                                byte[] buffer = new byte[BUFFER_SIZE]; // 使用更小的缓冲区
                                int read;
                                while ((read = in.read(buffer)) != -1) {
                                    out.write(buffer, 0, read);
                                }
                            }
                        } catch (IOException e) {
                            Log.e("Backup", "Error copying file: " + e.getMessage());
                        }

                        // 每个文件后短暂延迟
                        try {
                            Thread.sleep(50);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }

                    // 每批次后主动GC
                    System.gc();

                    // 批次间延迟
                    try {
                        Thread.sleep(200);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }

                return true;
            } catch (Exception e) {
                Log.e("Backup", "Backup failed: ", e);
                return false;
            }
        }
        @Override
        protected void onProgressUpdate(Integer... progress) {
            SsdFragment.updateProgress(progress[0]);
        }
        @Override
        protected void onPostExecute(Boolean success) {
            SsdFragment.updateProgress(100);
            Toast.makeText(MainActivity.this, success ? "备份完成" : "备份失败", Toast.LENGTH_SHORT).show();
        }
        // 获取文件扩展名
        private String getFileExtension(Uri uri) {
            String mimeType = getContentResolver().getType(uri);
            return MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType);
        }
        // 获取MIME类型
        private String getMimeType(Uri uri) {
            return getContentResolver().getType(uri);
        }
    }

    /**
     * 断开与SSD固态盘的连接
     * 此方法会关闭USB连接，释放接口，并通知系统该设备已被释放
     *
     * @return 断开是否成功
     */
    private Boolean disconnectFromDevice() {
        boolean disconnectSuccess = true;
        try {

            if (Connectstatus == false) {
                ToastUtils.show(this,"未连接SDD");
                Log.d("USB-DISCONNECT", "未连接SDD");
                return true;
            }
            // 1. 先检查连接是否存在
            if (connection == null) {
                ToastUtils.show(this,"连接已经不存在，无需断开");
                Log.d("USB-DISCONNECT", "连接已经不存在，无需断开");
                return true;
            }
            //
            // 3. 释放接口 - 必须先释放接口才能正确关闭连接
            if (usbInterface != null) {

                try {
                    // 释放USB接口
                    boolean releaseSuccess = connection.releaseInterface(usbInterface);

                    if (releaseSuccess) {

                        Log.d("USB-DISCONNECT", "USB接口释放成功");
                    } else {
                        Log.e("USB-DISCONNECT", "USB接口释放失败");
                        disconnectSuccess = false;
                    }
                } catch (Exception e) {
                    Log.e("USB-DISCONNECT", "释放接口时出错: " + e.getMessage());
                    disconnectSuccess = false;
                }
            }

            // 3. 关闭连接
            try {
                connection.close();
                Log.d("USB-DISCONNECT", "USB连接关闭成功");
            } catch (Exception e) {
                Log.e("USB-DISCONNECT", "关闭连接时出错: " + e.getMessage());
                disconnectSuccess = false;
            }

            // 4. 清空所有引用
            connection = null;
            usbInterface = null;
            inEndpoint = null;
            outEndpoint = null;
            endpoint = null;

            // 5. 强制进行垃圾回收（可选，但对USB连接释放有帮助）
            System.gc();

            // 6. 更新UI状态
            SsdFragment.updateProgress(0);
            SsdFragment.setButtonsEnabled(false);

            // 7. 通知用户
            if (disconnectSuccess) {
                Connectstatus = false;
                ToastUtils.show(this, "SSD硬盘已安全断开");
            } else {
                ToastUtils.show(this, "SSD硬盘断开过程中出现问题，建议重启应用");
            }

            return disconnectSuccess;

        } catch (Exception e) {
            Log.e("USB-DISCONNECT", "断开设备时发生错误: " + e.getMessage());
            e.printStackTrace();
            ToastUtils.show(this, "断开SSD失败，请尝试重启应用");
            return false;
        }
    }


    // 按钮点击事件：连接SSD
    public void onConnectButtonClick(View view) {
        if(detectDevice()){
            requestSsdPermission(usbDevice);
            runOnUiThread(() -> {
                ToastUtils.show(this, "🔌获取权限成功，正在连接...");
            });
            ToastUtils.show(this, "获取权限成功，正在连接...");
        }else {
            ToastUtils.show(this, "未检测到SSD设备");

        }

    }

    // 按钮点击事件：断开连接
    public void onDisconnectButtonClick(View view) {
       disconnectFromDevice();


    }
    public long getSsdDeviceStorage(){
        HashMap<String, UsbDevice> deviceList = usbManager.getDeviceList();
        UsbDevice ssdDevice = null;
        // 查找大容量存储设备（Class 8, Subclass 6, Protocol 80）
        for (UsbDevice device : deviceList.values()) {
            if (device.getInterface(0).getInterfaceClass() == UsbConstants.USB_CLASS_MASS_STORAGE) {
                ssdDevice = device;
                break;
            }
        }
        byte[] cbw = buildCBW(0x25); // 0x25 是 READ CAPACITY 的 SCSI 操作码
        connection.bulkTransfer(outEndpoint, cbw, cbw.length, 5000);
        byte[] data = new byte[8]; // 响应数据为8字节
        int received = connection.bulkTransfer(inEndpoint, data, data.length, 5000);
        // 解析响应数据（大端序）
        if (received == 8) {
            int lastBlockNumber = ((data[0] & 0xFF) << 24) | ((data[1] & 0xFF) << 16)
                    | ((data[2] & 0xFF) << 8) | (data[3] & 0xFF);
            int blockSize = ((data[4] & 0xFF) << 24) | ((data[5] & 0xFF) << 16)
                    | ((data[6] & 0xFF) << 8) | (data[7] & 0xFF);

            long totalBytes = (lastBlockNumber + 1L) * blockSize; // +1 是因为块号从0开始
            Log.d("SSD RAW容量", "Total Size: " + totalBytes + " bytes");
            return totalBytes;
        }
        else {
            return 0;
        }
    }
    public byte[] SendataSmart() {

        if (connection != null && inEndpoint != null && outEndpoint != null) {


            if (connection == null) {
                Log.e("USB", "Failed to open device connection");

            }
            if (connection.claimInterface(usbInterface, true)) {
                Log.d("USB", "成功声明接口");

            } else {
                Log.d("USB", "声明接口失败");
            }
            Log.d("USB", "端点详情" + outEndpoint);
            //在发送 CBW 前尝试清空端点

            // 发送命令到 OUT 端点
            byte[] cbw  = buildIdentifySmartCBW(); // 构造好的命令块
            // 打印发送的CBW（HEX格式校验）
            StringBuilder hexCBW = new StringBuilder();
            for (byte b : cbw) {
                hexCBW.append(String.format("%02X ", b));
            }
            Log.d("CBW", hexCBW.toString());
            int sent = connection.bulkTransfer(outEndpoint, cbw , cbw.length, 5000);
            if (sent != cbw.length) {
                Log.e("USB", "CBW发送失败");
                return null;
            }
            // 从 IN 端点接收数据
            byte[] smartData  = new byte[512]; // SMART返回的数据通常为512字节
            int received = connection.bulkTransfer(inEndpoint, smartData , smartData .length, 5000);
            if (received != 512) {
                Log.e("USB", "数据接收不完整: " + received);

            }
            // 4. 读取CSW（Command Status Wrapper）
            byte[] csw = new byte[13];
            int cswReceived = connection.bulkTransfer(inEndpoint, csw, csw.length, 5000);
            if (cswReceived != 13) {
                Log.e("USB", "CSW接收失败");

            }
            boolean success = (csw[12] == 0x00);
            if (!success) {
                Log.e("USB", "命令执行失败，状态码: " + csw[12]);

            }
            // 6. 解析SMART数据
            Utils.parseSmartData(smartData);
        }
        return null;
    }
    public byte[] buildATASmartCBW() {
        ByteBuffer buffer = ByteBuffer.allocate(31); // CBW 总长度 31 字节
        buffer.order(ByteOrder.LITTLE_ENDIAN); // 小端格式
        // 1. dCBWSignature: 固定值 "USBC" -> 0x43425355（小端存储为 55 53 42 43）
        buffer.putInt(0x43425355);
        // 2. dCBWTag: 事务标识（任意唯一值，例如0x01020304）
        buffer.putInt(0x07);
        // 3. dCBWDataLength: 期望接收的数据长度（512字节，转为小端格式）
        buffer.putInt(512);
        // 4. bmCBWFlags: 0x80（主机接收数据）
        buffer.put((byte) 0x80);
        // 5. bCBWLUN: 默认为0
        buffer.put((byte) 0x00);
        // 6. bCBWCBLength: SCSI命令块长度（12字节）
        buffer.put((byte) 0x0C);
        // 7. SCSI命令块 CBWCB（填写 ATA PASS-THROUGH 12 的16字节）
        // --- SCSI ATA PASS-THROUGH 12 命令构造 ---
        byte[] scsiCmd = new byte[16]; // SCSI命令块固定16字节 (12实际内容 + 4 padding)
        scsiCmd[0] = (byte) 0xA1;      // Operation Code: ATA PASSTHROUGH 12
        scsiCmd[1] = (byte) 0x0E;             // Protocol: PIO Data-In (0x04)
        scsiCmd[2] = (byte) 0x00;             // Flags: Check Condition (0x0E)
        scsiCmd[3] = (byte) 0xD0;      // ATA Features Reg: SMART功能 (0xD0)
        scsiCmd[4] = (byte) 0x01;             // Sector Count: 1 sector (512 bytes)
        scsiCmd[5] = (byte) 0x4F;             // LBA_Low: SMART参数1
        scsiCmd[6] = (byte) 0xC2;      // LBA_Mid: SMART参数2
        scsiCmd[7] = (byte) 0xB0;      // LBA_High: SMART参数3
        scsiCmd[8] = (byte) 0xE0;      // Device Reg: LBA mode
        scsiCmd[9] = (byte) 0xD0;      // ATA Command: SMART READ DATA (0xD0)
        // 其他字段填0
        for (int i = 10; i < 16; i++) {
            scsiCmd[i] = 0x00;
        }
        buffer.put(scsiCmd);
        return buffer.array();
    }
    public byte[] buildIdentifySmartCBW() {
        ByteBuffer buffer = ByteBuffer.allocate(31); // CBW固定31字节
        buffer.order(ByteOrder.LITTLE_ENDIAN);

        // CBW标准头部
        buffer.put(new byte[]{'U','S','B','C'});   // dCBWSignature: "USBC"
        buffer.putInt(0x08);          // dCBWTag: 任选唯一序列（例如0x08）
        buffer.putInt(4096);           // dCBWDataTransferLength: 512字节（IDENTIFY返回512字节数据）
        buffer.put((byte) 0x80);      // bmCBWFlags: 主机接收数据（IN方向）
        buffer.put((byte) 0x00);      // bCBWLUN: 默认为0
        buffer.put((byte) 0x0C);      // bCBWCBLength: SCSI命令块长度（12字节）


        buffer.put(BuildIndetify_CBD());
        // 填充完整的16字节
        return buffer.array();
    }
    public byte[] BuildIndetify_CBD(){
        return new byte[]{
                (byte) 0xA1, (byte) 0x0E,
                0x00, 0x01,
                0x00, 0x00,
                0x00, 0x00,
                (byte) 0xE0, (byte) 0xEC,
                0x00, 0x00  // 保留位填充 0
        };
    }
    @RequiresApi(api = Build.VERSION_CODES.O)
    public void onConnectToDeviceSendDataClick_C9_CA(View view) throws InterruptedException, IOException {

        try {
            SendIdentifyCode();
            SendC9Code();
            SendCACode();
            Toast.makeText(this, "C9 -> CA success ", Toast.LENGTH_SHORT).show();

        } catch (SecurityException e) {
            Log.e("USB", "权限异常:", e);

        } finally {
            if (connection != null) {
                disconnectFromDevice();
            }

        }
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    public void onConnectToDeviceSendDataClick(View view) throws InterruptedException, IOException {

        try {
            SendIdentifyCode();
            Toast.makeText(this, "Indentify success ", Toast.LENGTH_SHORT).show();

        } catch (SecurityException e) {
            Log.e("USB", "权限异常:", e);

        } finally {
            if (connection != null) {
                disconnectFromDevice();
            }

        }
    }
    private static final int CBW_LENGTH = 31;
    // 构建 CBW：传入操作码，返回符合格式的字节数组
    public byte[] buildCBW(int scsiOpcode) {
        ByteBuffer buffer = ByteBuffer.allocate(CBW_LENGTH)
                .order(ByteOrder.LITTLE_ENDIAN); // 小端序模式
        // ------ 固定值部分 ------
        buffer.putInt(0x43425355);    // dCBWSignature: 'USBC'（小端序：0x55 0x53 0x42 0x43）
        buffer.putInt(0x12345678);    // dCBWTag（示例值，可自定义唯一标识）
        buffer.putInt(8);             // dCBWDataTransferLength: READ CAPACITY 返回 8 字节数据

        // ------ 可变部分 ------
        byte bmCBWFlags = (byte) 0x80; // 数据传输方向（Host → Device）
        buffer.put(bmCBWFlags);         // bmCBWFlags
        buffer.put((byte) 0x00);        // bCBWLUN (LUN 0)
        buffer.put((byte) 0x06);        // bCBWCBLength（SCSI 命令块有效长度 6 字节）
        // ------ SCSI 命令块 CBWCB ------
        byte[] cbwcb = new byte[16];    // 总长度 16 字节，无效部分填零
        cbwcb[0] = (byte) scsiOpcode;   // 操作码（如 0x25 = READ CAPACITY）
        cbwcb[1] = 0x00;                // Service Action (0x00)
        for (int i = 2; i < 6; i++) {   // 字节 2-5
            cbwcb[i] = 0x00;            // 保留位填 0
        }
        buffer.put(cbwcb);              // 写入 CBWCB

        return buffer.array();
    }
    public byte[] buildCDB_Step1() {
        // CDB 必须是 12 字节，前 8 字节固定为 JMS583 格式
        return new byte[]{
                (byte) 0xA1, (byte) 0x80,
                0x00, 0x00,
                0x02, 0x00,
                0x00, 0x00,
                0x00, 0x00, 0x00, 0x00  // 保留位填充 0
        };
    }
    public byte[] buildCDB_Step2() {
        // CDB 必须是 12 字节，前 8 字节固定为 JMS583 格式
        return new byte[]{
                (byte) 0xA1, (byte) 0x82,
                0x00, 0x00,
                0x02, 0x00,
                0x00, 0x00,
                0x00, 0x00, 0x00, 0x00  // 保留位填充 0
        };
    }
    public byte[] buildCDB_Step2_0xC9() {
        // CDB 必须是 12 字节，前 8 字节固定为 JMS583 格式
        return new byte[]{
                (byte) 0xA1, (byte) 0x83,
                0x00, 0x00,
                0x02, 0x00,
                0x00, 0x00,
                0x00, 0x00, 0x00, 0x00  // 保留位填充 0
        };
    }
    public byte[] buildCDB_Step3() {
        // CDB 必须是 12 字节，前 8 字节固定为 JMS583 格式
        return new byte[]{
                (byte) 0xA1, (byte) 0x8F,
                0x00, 0x00,
                0x02, 0x00,
                0x00, 0x00,
                0x00, 0x00, 0x00, 0x00  // 保留位填充 0
        };
    }
    public byte[] buildCDB_Step2_0xCA() {
        // CDB 必须是 12 字节，前 8 字节固定为 JMS583 格式
        return new byte[]{
                (byte) 0xA1, (byte) 0x82,
                0x00, 0x00,
                0x02, 0x00,
                0x00, 0x00,
                0x00, 0x00, 0x00, 0x00  // 保留位填充 0
        };
    }
    //--------------- 数据阶段传输内容 0X06---------------
    public byte[] buildDataBuffer_Step1_0x06() {
        ByteBuffer dataBuf = ByteBuffer.allocate(4096) // 示例假设数据长度 72 字节
                .order(ByteOrder.LITTLE_ENDIAN);

        // 填充数据内容（参考原 C# 代码）
        // 'N' 'V' 'M' 'E' (0x4E, 0x56, 0x4D, 0x45)
        dataBuf.put(new byte[]{0x4E, 0x56, 0x4D, 0x45});
        // 0x04-0x07: 预留 (填充0x00)
        // 2. NVME 命令头剩余部分可能需要填充（可能固定为 0）
        dataBuf.position(4);
        for (int i = 0; i < 4; i++) {
            dataBuf.put((byte) 0x00);
        }

        // 3. 设置 OPCODE（偏移 8）
        dataBuf.position(8);
        dataBuf.put((byte) 0x06);  //

        // 4. 设置 CDW10（偏移 48-51）
        dataBuf.position(48);
        dataBuf.put((byte) 0x01); // 小端序写入 0x00 04 00 00 --> CDW10=0x00000400

        // 5. 填充至 4096 字节（JMS583 要求）
        while (dataBuf.remaining() > 0) {
            dataBuf.put((byte) 0x00);
        }
        return dataBuf.array();
    }
    public void SendIdentifyCode(){
        SsdFragment.updateProgress(0);
        if (connection != null && inEndpoint != null && outEndpoint != null) {

            // 发送数据
            if (!usbManager.hasPermission(usbDevice)) {
                PendingIntent permissionIntent = PendingIntent.getBroadcast(this, 0, new Intent(UsbManager.ACTION_USB_DEVICE_DETACHED), Intent.FILL_IN_ACTION | FLAG_UPDATE_CURRENT);
                usbManager.requestPermission(usbDevice, permissionIntent);
            }
            if (connection == null) {
                Log.e("USB", "Failed to open device connection");
                return;
            }
            if (connection.claimInterface(usbInterface, true)) {
                Log.d("USB","成功声明接口");

            } else {
                Log.d("USB","声明接口失败");
            }
            Log.d("USB","端点详情"+outEndpoint);
            SsdFragment.updateProgress(30);
            byte[] cbw = buildCustomCBW(1,1);
            int sent = connection.bulkTransfer(outEndpoint, cbw, cbw.length, 5000);

            if (sent != cbw.length) {
                Log.d("USB", "CBW step1 发送失败");
            }else{
                Log.d("USB", "CBW step1 发送成功");
            }

            // 发送数据阶段（若数据长度 > 0）
            SsdFragment.updateProgress(50);
            byte[] data = buildDataBuffer_Step1_0x06();
            sent = connection.bulkTransfer(outEndpoint, data, data.length, 5000);

            if (sent != data.length) {
                Log.d("USB", "step1 数据发送失败");

            }else{
                Log.d("USB", "CBW DATA step1 发送成功");
            }
            Utils.checkDataConsistency(data);
            // 接收 CSW (Device → Host)
            byte[] csw = new byte[13];
            int cswReceived = connection.bulkTransfer(inEndpoint, csw , csw.length, 5000);

            if (cswReceived != csw.length || csw[12] != 0x00) {

                Log.d("USB", "step1 命令执行异常");

            }else if(cswReceived>0){
                Log.d("USB", "step1 命令执行成功");
            }
            //todo step-2
            SsdFragment.updateProgress(70);
            byte[] cbw2 = buildCustomCBW(2,2);
            int sent2 = connection.bulkTransfer(outEndpoint, cbw2, cbw2.length, 5000);

            if (sent2 != cbw2.length) {
                Log.d("USB", "CBW step2 发送失败");
            }else{
                Log.d("USB", "CBW step2 发送成功");
            }
            // 接受数据阶段（若数据长度 > 0）
            byte[] data2 = new byte[4096];
            sent = connection.bulkTransfer(inEndpoint, data2, data2.length, 5000);

            if (sent < 512) {
                Log.d("USB", "step2 数据接受失败");

            }else{
                Log.d("USB", "CBW DATA step2 接受成功");
                Log.d("USB", Utils.bytesToHex(data2));
            }
            SsdFragment.updateProgress(80);
            byte[] csw2 = new byte[13];
            int cswReceived2 = connection.bulkTransfer(inEndpoint, csw2, csw2.length, 5000);

            if (cswReceived2 != csw2.length || csw2[12] != 0x00) {

                Log.d("USB", "step2 命令执行异常");

            }else if(cswReceived>0){
                Log.d("USB", "step2 命令执行成功");
            }

            //todo step-3
            SsdFragment.updateProgress(90);
            byte[] cbw3 = buildCustomCBW(2,3);
            int sent3 = connection.bulkTransfer(outEndpoint, cbw3, cbw3.length, 5000);

            if (sent3 != cbw3.length) {
                Log.d("USB", "CBW step3 发送失败");
            }else{
                Log.d("USB", "CBW step3 发送成功");
            }
            // 发送数据阶段（若数据长度 > 0）
            byte[] data3   = new byte[512];
            sent = connection.bulkTransfer(inEndpoint, data3, data3.length, 5000);

            if (sent < 512) {
                Log.d("USB", "step3 数据接受失败");

            }else{
                Log.d("USB", "CBW DATA step3 接受成功");
            }

            byte[] csw3 = new byte[13];
            int cswReceived3 = connection.bulkTransfer(inEndpoint, csw3, csw3.length, 5000);

            if (cswReceived3!= csw3.length || csw3[12] != 0x00) {

                Log.d("USB", "step3 命令执行异常");

            }else if(cswReceived>0){

                Log.d("USB", "step3 命令执行成功");
            }


        } else {
            Log.e("USB", "Connection or endpoint is null. Cannot send data.");
        }
    }
    // CBW 拼接
    public byte[] buildCustomCBW(int tag,int flag) {
        ByteBuffer cbw = ByteBuffer.allocate(31)
                .order(ByteOrder.LITTLE_ENDIAN);

        cbw.put(new byte[]{'U', 'S', 'B', 'C'}); // dCBWSignature
        cbw.putInt(flag);
        // dCBWTag
        if (flag == 3 || flag == 29 || flag == 67){
            cbw.putInt(512);
        }else{
            cbw.putInt(4096);
        }
        // dCBWDataTransferLength=4096（必须 4096 对齐）
        switch (tag) {
            case 1:
                cbw.put((byte) 0x00); // 主机到设备   Host --> Device
                break;
            case 2:
                cbw.put((byte) 0x80); // 设备到主机   Device --> Host
                break;
        }
        cbw.put((byte) 0x00);                   // bCBWLUN
        cbw.put((byte) 0x0C);                   // bCBWCBLength: CDB 长度 12

        // CDB（必须为 12 字节）
        switch (flag){
            case 1:
                cbw.put(buildCDB_Step1());
                break;
            case 2:
                cbw.put(buildCDB_Step2());
                break;
            case 3:
                cbw.put(buildCDB_Step3());
                break;

            case 9:
                cbw.put(buildCDB_Step1());
                break;
            case 19:
                cbw.put(buildCDB_Step2_0xC9());
                break;
            case 29:
                cbw.put(buildCDB_Step3());
                break;

            case 65:
                cbw.put(buildCDB_Step1());
                break;
            case 66:
                cbw.put(buildCDB_Step2_0xCA());
                break;
            case 67:
                cbw.put(buildCDB_Step3());
                break;
        }
        return cbw.array();
    }
    //--------------- 数据阶段传输内容 0xC9---------------
    public byte[] buildDataBuffer_Step1_0xCA() {
        ByteBuffer dataBuf = ByteBuffer.allocate(4096) // 示例假设数据长度 72 字节
                .order(ByteOrder.LITTLE_ENDIAN);

        // 填充数据内容（参考原 C# 代码）
        // 'N' 'V' 'M' 'E' (0x4E, 0x56, 0x4D, 0x45)
        dataBuf.put(new byte[]{0x4E, 0x56, 0x4D, 0x45});
        // 0x04-0x07: 预留 (填充0x00)
        // 2. NVME 命令头剩余部分可能需要填充（可能固定为 0）
        dataBuf.position(4);
        for (int i = 0; i < 4; i++) {
            dataBuf.put((byte) 0x00);
        }

        // 3. 设置 OPCODE（偏移 8）
        dataBuf.position(8);
        dataBuf.put((byte) 0xCA);  // OPCODE

        // 4. 设置 CDW10（偏移 48-51）
        dataBuf.position(48);
        dataBuf.put((byte) 0x00); // 小端序写入 0x00 04 00 00 --> CDW10=0x 00 00 04 00
        dataBuf.put((byte) 0x04);
        dataBuf.put((byte) 0x00);
        dataBuf.put((byte) 0x00);
        // 5. 填充至 4096 字节（JMS583 要求）
        while (dataBuf.remaining() > 0) {
            dataBuf.put((byte) 0x00);
        }
        return dataBuf.array();
    }
    //--------------- 数据阶段传输内容 0xC9---------------
    public byte[] buildDataBuffer_Step1_0xC9() {
        ByteBuffer dataBuf = ByteBuffer.allocate(4096) // 示例假设数据长度 72 字节
                .order(ByteOrder.LITTLE_ENDIAN);

        // 填充数据内容（参考原 C# 代码）
        // 'N' 'V' 'M' 'E' (0x4E, 0x56, 0x4D, 0x45)
        dataBuf.put(new byte[]{0x4E, 0x56, 0x4D, 0x45});
        // 0x04-0x07: 预留 (填充0x00)
        // 2. NVME 命令头剩余部分可能需要填充（可能固定为 0）
        dataBuf.position(4);
        for (int i = 0; i < 4; i++) {
            dataBuf.put((byte) 0x00);
        }

        // 3. 设置 OPCODE（偏移 8）
        dataBuf.position(8);
        dataBuf.put((byte) 0xC9);  // OPCODE

        // 4. 设置 CDW10（偏移 48-51）
        dataBuf.position(48);
        dataBuf.put((byte) 0x00); // 小端序写入 0x00 04 00 00 --> CDW10=0x 00 00 04 00
        dataBuf.put((byte) 0x04);
        dataBuf.put((byte) 0x00);
        dataBuf.put((byte) 0x00);
        // 5. 填充至 4096 字节（JMS583 要求）
        while (dataBuf.remaining() > 0) {
            dataBuf.put((byte) 0x00);
        }
        return dataBuf.array();
    }
    public void SendC9Code(){

        if (connection != null && inEndpoint != null && outEndpoint != null) {

            // 发送数据
            if (!usbManager.hasPermission(usbDevice)) {
                PendingIntent permissionIntent = PendingIntent.getBroadcast(this, 0, new Intent(UsbManager.ACTION_USB_DEVICE_DETACHED), Intent.FILL_IN_ACTION | FLAG_UPDATE_CURRENT);
                usbManager.requestPermission(usbDevice, permissionIntent);
            }
            if (connection == null) {
                Log.e("USB", "Failed to open device connection");
                return;
            }
            if (connection.claimInterface(usbInterface, true)) {
                Log.d("USB","成功声明接口");

            } else {
                Log.d("USB","声明接口失败");
            }
            Log.d("USB","端点详情"+outEndpoint);

            byte[] cbw = buildCustomCBW(1,9);
            int sent = connection.bulkTransfer(outEndpoint, cbw, cbw.length, 5000);

            if (sent != cbw.length) {
                Log.d("USB", "CBW step1 发送失败");
            }else{
                Log.d("USB", "CBW step1 发送成功");
            }

            // 发送数据阶段（若数据长度 > 0）
            byte[] data = buildDataBuffer_Step1_0xC9();
            sent = connection.bulkTransfer(outEndpoint, data, data.length, 5000);

            if (sent != data.length) {
                Log.d("USB", "step1 数据发送失败");

            }else{
                Log.d("USB", "CBW DATA step1 发送成功");
            }
            Utils.checkDataConsistency(data);
            // 接收 CSW (Device → Host)
            byte[] csw = new byte[13];
            int cswReceived = connection.bulkTransfer(inEndpoint, csw , csw.length, 5000);

            if (cswReceived != csw.length || csw[12] != 0x00) {

                Log.d("USB", "step1 命令执行异常");

            }else if(cswReceived>0){
                Log.d("USB", "step1 命令执行成功");
            }

            //todo step-2
            byte[] cbw2 = buildCustomCBW(2,19);
            int sent2 = connection.bulkTransfer(outEndpoint, cbw2, cbw2.length, 5000);

            if (sent2 != cbw2.length) {
                Log.d("USB", "CBW step2 发送失败");
            }else{
                Log.d("USB", "CBW step2 发送成功");
            }
            //
            // byte[] data2 = new byte[512];


            byte[] databytes = buildDataBuffer_Step2_0xC9();
            sent = connection.bulkTransfer(outEndpoint, databytes, databytes.length, 5000);

            if (sent < 512) {
                Log.d("USB", "step2 数据接受失败");

            }else{
                Log.d("USB", "CBW DATA step2 接受成功");

            }

            byte[] csw2 = new byte[4096];
            int cswReceived2 = connection.bulkTransfer(inEndpoint, csw2, csw2.length, 5000);
            if (cswReceived2 != csw2.length || csw2[12] != 0x00) {
                Log.d("USB", "step2 命令执行异常");
            }else if(cswReceived2>0){
                Log.d("USB", "step2 命令执行成功");
            }

            //todo step-3
            byte[] cbw3 = buildCustomCBW(2,29);
            int sent3 = connection.bulkTransfer(outEndpoint, cbw3, cbw3.length, 5000);

            if (sent3 != cbw3.length) {
                Log.d("USB", "CBW step3 发送失败");
            }else{
                Log.d("USB", "CBW step3 发送成功");
            }
            // 发送数据阶段（若数据长度 > 0）
            byte[] data3   = new byte[512];
            sent = connection.bulkTransfer(inEndpoint, data3, data3.length, 5000);

            if (sent < 512) {
                Log.d("USB", "step3 数据接受失败");

            }else{
                Log.d("USB", "CBW DATA step3 接受成功");
            }
            byte[] csw3 = new byte[13];
            int cswReceived3 = connection.bulkTransfer(inEndpoint, csw3, csw3.length, 5000);

            if (cswReceived3!= csw3.length || csw3[12] != 0x00) {

                Log.d("USB", "step3 命令执行异常");

            }else if(cswReceived3>0){
                Log.d("USB", "step3 命令执行成功");
            }

        } else {
            Log.e("USB", "Connection or endpoint is null. Cannot send data.");
        }
    }
    private byte[] buildDataBuffer_Step2_0xC9() {

        ByteBuffer dataBuf = ByteBuffer.allocate(512) // 示例假设数据长度 72 字节
                .order(ByteOrder.LITTLE_ENDIAN);
        long[] data2 =new long[]{26,
                207,
                252,
                29,
                0,
                0,
                0,
                0,
                0,
                59,
                3,
                2,
                85,
                170,
                90,
                165,
                0,
                0,
                0,
                48,
                9,
                124,
                34,
                222,
                150,
                181,
                13,
                246,
                172,
                247,
                75,
                213,
                87,
                119,
                199,
                130,
                28,
                96,
                184,
                43,
                71,
                90,
                121,
                231,
                100,
                121,
                194,
                232,
                182,
                237,
                132,
                67,
                189,
                202,
                48,
                173,
                186,
                59,
                253,
                132,
                121,
                85,
                167,
                57,
                10,
                241,
                33,
                199,
                68};
        byte databytes [] = Utils.intArrayToByteArray(data2);
        dataBuf.put(databytes);
        // 5. 填充至 4096 字节（JMS583 要求）
        while (dataBuf.remaining() > 0) {
            dataBuf.put((byte) 0x00);
        }
        return dataBuf.array();
    }
    // CA
    public void SendCACode(){

        if (connection != null && inEndpoint != null && outEndpoint != null) {

            // 发送数据
            if (!usbManager.hasPermission(usbDevice)) {
                PendingIntent permissionIntent = PendingIntent.getBroadcast(this, 0, new Intent(UsbManager.ACTION_USB_DEVICE_DETACHED), Intent.FILL_IN_ACTION | FLAG_UPDATE_CURRENT);
                usbManager.requestPermission(usbDevice, permissionIntent);
            }
            if (connection == null) {
                Log.e("USB", "Failed to open device connection");
                return;
            }
            if (connection.claimInterface(usbInterface, true)) {
                Log.d("USB","成功声明接口");

            } else {
                Log.d("USB","声明接口失败");
            }
            Log.d("USB","端点详情"+outEndpoint);

            byte[] cbw = buildCustomCBW(1,65);
            int sent = connection.bulkTransfer(outEndpoint, cbw, cbw.length, 5000);

            if (sent != cbw.length) {
                Log.d("USB", "CBW step1 发送失败");
            }else{
                Log.d("USB", "CBW step1 发送成功");
            }

            // 发送数据阶段（若数据长度 > 0）
            byte[] data = buildDataBuffer_Step1_0xCA();
            sent = connection.bulkTransfer(outEndpoint, data, data.length, 5000);

            if (sent != data.length) {
                Log.d("USB", "step1 数据发送失败");

            }else{
                Log.d("USB", "CBW DATA step1 发送成功");
            }
            Utils.checkDataConsistency(data);
            // 接收 CSW (Device → Host)
            byte[] csw = new byte[13];
            int cswReceived = connection.bulkTransfer(inEndpoint, csw , csw.length, 5000);

            if (cswReceived != csw.length || csw[12] != 0x00) {

                Log.d("USB", "step1 命令执行异常");

            }else if(cswReceived>0){
                Log.d("USB", "step1 命令执行成功");
            }

            //todo step-2
            byte[] cbw2 = buildCustomCBW(2,66);
            int sent2 = connection.bulkTransfer(outEndpoint, cbw2, cbw2.length, 5000);

            if (sent2 != cbw2.length) {
                Log.d("USB", "CBW step2 发送失败");
            }else{
                Log.d("USB", "CBW step2 发送成功");
            }

            byte[] data2 = new byte[512];
            sent = connection.bulkTransfer(inEndpoint, data2, data2.length, 5000);

            if (sent < 512) {
                Log.d("USB", "step2 数据接受失败");

            }else{
                Log.d("USB", "CBW DATA step2 接受成功");
               // receicveData.setText(Utils.bytesToHex(data2));
            }

            byte[] csw2 = new byte[13];
            int cswReceived2 = connection.bulkTransfer(inEndpoint, csw2, csw2.length, 5000);
            if (cswReceived2 != csw2.length || csw2[12] != 0x00) {
                Log.d("USB", "step2 命令执行异常");
            }else if(cswReceived2>0){
                Log.d("USB", "step2 命令执行成功");
            }

            //todo step-3
            byte[] cbw3 = buildCustomCBW(2,67);
            int sent3 = connection.bulkTransfer(outEndpoint, cbw3, cbw3.length, 5000);

            if (sent3 != cbw3.length) {
                Log.d("USB", "CBW step3 发送失败");
            }else{
                Log.d("USB", "CBW step3 发送成功");
            }
            // 发送数据阶段（若数据长度 > 0）
            byte[] data3   = new byte[512];
            sent = connection.bulkTransfer(inEndpoint, data3, data3.length, 5000);

            if (sent < 512) {
                Log.d("USB", "step3 数据接受失败");

            }else{
                Log.d("USB", "CBW DATA step3 接受成功");
            }
            byte[] csw3 = new byte[13];
            int cswReceived3 = connection.bulkTransfer(inEndpoint, csw3, csw3.length, 5000);

            if (cswReceived3!= csw3.length || csw3[12] != 0x00) {

                Log.d("USB", "step3 命令执行异常");

            }else if(cswReceived3>0){
                Log.d("USB", "step3 命令执行成功");
            }

        } else {
            Log.e("USB", "Connection or endpoint is null. Cannot send data.");
        }
    }
}
