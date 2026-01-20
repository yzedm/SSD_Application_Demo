package com.example.ssd_test;

import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class Utils {

    public static void checkDataConsistency(byte[] data) {
        // 打印 OPCODE 和 CDW10 位置
        String opcodeHex = String.format("0x%02X", data[8]);
        String cdw10Hex = String.format("%02X %02X %02X %02X", data[48], data[49], data[50], data[51]);
        Log.d("JMS583", "OPCODE at [8]: " + opcodeHex);      // 预期 0xC9
        Log.d("JMS583", "CDW10[48-51]: " + cdw10Hex);        // 预期 00 04 00 00
    }

    public static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(String.format("%02X ", b));
        }
        return sb.toString().trim();
    }

    public static byte[] intArrayToByteArray(long[] intArray) {
        byte[] result = new byte[512];
        int length = Math.min(intArray.length, 512);
        for (int i = 0; i < length; i++) {
            result[i] = (byte) (intArray[i] & 0xFF);
        }
        // 其余位置保留默认的0值
        byte signedByte = (byte) 0xCF; // 等价于 -49（有符号）
        int unsignedInt = signedByte & 0xFF; // 转换为无符号：207
        System.out.println(unsignedInt);
        return result;

    }

    public static void parseSmartData(byte[] smartData) {
        // 参考 SMART 规范解析字段（示例获取通电时间）
        // 例如：通电时间（小时）- 字节150 至 153 (LBA 偏移位置可能会不同)
        int powerOnHours = (smartData[151] & 0xFF) << 24
                | (smartData[150] & 0xFF) << 16
                | (smartData[149] & 0xFF) << 8
                | (smartData[148] & 0xFF);
        Log.d("SMART", "通电时间（小时）: " + powerOnHours);

    }
    public static byte[] buildCustomCBW(int tag,int flag) {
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
    public static byte[] buildCDB_Step1() {
        // CDB 必须是 12 字节，前 8 字节固定为 JMS583 格式
        return new byte[]{
                (byte) 0xA1, (byte) 0x80,
                0x00, 0x00,
                0x02, 0x00,
                0x00, 0x00,
                0x00, 0x00, 0x00, 0x00  // 保留位填充 0
        };
    }
    public static byte[] buildCDB_Step2() {
        // CDB 必须是 12 字节，前 8 字节固定为 JMS583 格式
        return new byte[]{
                (byte) 0xA1, (byte) 0x82,
                0x00, 0x00,
                0x02, 0x00,
                0x00, 0x00,
                0x00, 0x00, 0x00, 0x00  // 保留位填充 0
        };
    }
    public static byte[] buildCDB_Step2_0xC9() {
        // CDB 必须是 12 字节，前 8 字节固定为 JMS583 格式
        return new byte[]{
                (byte) 0xA1, (byte) 0x83,
                0x00, 0x00,
                0x02, 0x00,
                0x00, 0x00,
                0x00, 0x00, 0x00, 0x00  // 保留位填充 0
        };
    }
    public static byte[] buildCDB_Step3() {
        // CDB 必须是 12 字节，前 8 字节固定为 JMS583 格式
        return new byte[]{
                (byte) 0xA1, (byte) 0x8F,
                0x00, 0x00,
                0x02, 0x00,
                0x00, 0x00,
                0x00, 0x00, 0x00, 0x00  // 保留位填充 0
        };
    }
    public static byte[] buildCDB_Step2_0xCA() {
        // CDB 必须是 12 字节，前 8 字节固定为 JMS583 格式
        return new byte[]{
                (byte) 0xA1, (byte) 0x82,
                0x00, 0x00,
                0x02, 0x00,
                0x00, 0x00,
                0x00, 0x00, 0x00, 0x00  // 保留位填充 0
        };
    }

}
