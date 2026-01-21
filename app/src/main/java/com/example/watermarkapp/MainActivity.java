package com.example.watermarkapp;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;

import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Button btnOpenWatermark = findViewById(R.id.btnOpenWatermark);

        btnOpenWatermark.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, WatermarkActivity.class))
        );
    }
}
