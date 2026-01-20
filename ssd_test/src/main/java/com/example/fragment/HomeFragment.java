package com.example.fragment;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.fragment.app.Fragment;

import com.example.ssd_test.ContactBackupActivity;
import com.example.ssd_test.ContactRecoveryActivity;
import com.example.ssd_test.FileManagerActivity;
import com.example.ssd_test.R;
import com.example.ssd_test.SM4EncDec;

import java.io.File;

public class HomeFragment extends Fragment{

    private byte[] key;
    private byte[] iv;

    private File plainFile;
    private File encryptedFile;
    private File decryptedFile;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {



        View view = inflater.inflate(R.layout.fragment_home, container, false);

        view.findViewById(R.id.btn_images).setOnClickListener(v -> openFileManager("images"));
        view.findViewById(R.id.btn_videos).setOnClickListener(v -> openFileManager("videos"));
        view.findViewById(R.id.btn_music).setOnClickListener(v -> openFileManager("musics"));
        view.findViewById(R.id.btn_docs).setOnClickListener(v -> openFileManager("documents"));
        view.findViewById(R.id.ContactsBackup).setOnClickListener(v -> openContactBack());
        view.findViewById(R.id.ContactsRecovery).setOnClickListener(v -> openContactRecovery());
        view.findViewById(R.id.SM4Test).setOnClickListener(v -> openFileEncDec());

        return view;
    }
    private void openContactBack() {
        Intent intent = new Intent(getContext(), ContactBackupActivity.class);
        startActivity(intent);
    }
    private void openContactRecovery() {
        Intent intent = new Intent(getContext(), ContactRecoveryActivity.class);
        startActivity(intent);
    }

    private void openFileManager(String type) {
        Intent intent = new Intent(getContext(), FileManagerActivity.class);
        intent.putExtra("FILE_TYPE", type);
        startActivity(intent);
    }
    private void openFileEncDec() {
        Intent intent = new Intent(getContext(), SM4EncDec.class);
        startActivity(intent);
    }


}
