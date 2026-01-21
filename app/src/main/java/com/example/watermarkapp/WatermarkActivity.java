package com.example.watermarkapp;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import android.graphics.drawable.Drawable;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WatermarkActivity extends AppCompatActivity {

    private static final int REQ_PICK_LOGO = 101;
    private static final int REQ_PICK_PHOTOS = 102;

    private Uri logoUri;
    private final List<Uri> photoUris = new ArrayList<>();

    private ImageView imgPreview, imgLogoDrag;
    private View previewContainer;
    private SeekBar seekSize;
    private TextView txtSizeLabel, txtPos, txtStatus;

    private int sizePct = 25;              // 0–100 %
    private final float opacity = 0.9f;

    // posición NORMALIZADA sobre el bitmap real
    private float logoNX = 0.5f;
    private float logoNY = 0.85f;

    private ExecutorService executor;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_watermark);

        executor = Executors.newSingleThreadExecutor();

        imgPreview = findViewById(R.id.imgPreview);
        imgLogoDrag = findViewById(R.id.imgLogoDrag);
        previewContainer = findViewById(R.id.previewContainer);

        seekSize = findViewById(R.id.seekSize);
        txtSizeLabel = findViewById(R.id.txtSizeLabel);
        txtPos = findViewById(R.id.txtPos);
        txtStatus = findViewById(R.id.txtStatus);

        Button btnPickLogo = findViewById(R.id.btnPickLogo);
        Button btnPickPhotos = findViewById(R.id.btnPickPhotos);
        Button btnProcess = findViewById(R.id.btnProcess);

        imgPreview.setScaleType(ImageView.ScaleType.FIT_CENTER);

        // --- Tamaño del logo (hasta 100 %) ---
        seekSize.setMax(100);
        seekSize.setProgress(sizePct);
        txtSizeLabel.setText("Tamaño del logo: " + sizePct + "%");

        seekSize.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean f) {
                if (p < 5) p = 5;
                sizePct = p;
                txtSizeLabel.setText("Tamaño del logo: " + sizePct + "%");
                updateLogoDragSize();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });

        btnPickLogo.setOnClickListener(v -> pickLogo());
        btnPickPhotos.setOnClickListener(v -> pickPhotos());
        btnProcess.setOnClickListener(v -> processAll());

        setupDrag();
        updatePosText();
        txtStatus.setText("Estado: esperando…");
    }

    // ================= PICKERS =================

    private void pickLogo() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/png");
        startActivityForResult(i, REQ_PICK_LOGO);
    }

    private void pickPhotos() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, REQ_PICK_PHOTOS);
    }

    @Override
    protected void onActivityResult(int req, int res, @Nullable Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;

        if (req == REQ_PICK_LOGO) {
            logoUri = data.getData();
            Bitmap logo = loadBitmap(logoUri, 1200);
            imgLogoDrag.setImageBitmap(logo);
            imgLogoDrag.setVisibility(View.VISIBLE);
            updateLogoDragSize();
            placeLogoDefault();
            txtStatus.setText("Logo listo ✅");
        }

        if (req == REQ_PICK_PHOTOS) {
            photoUris.clear();
            if (data.getClipData() != null) {
                for (int i = 0; i < data.getClipData().getItemCount(); i++)
                    photoUris.add(data.getClipData().getItemAt(i).getUri());
            } else {
                photoUris.add(data.getData());
            }

            Bitmap preview = loadBitmap(photoUris.get(0), 1800);
            imgPreview.setImageBitmap(preview);
            imgPreview.post(() -> {
                updateLogoDragSize();
                updateNormalizedPos();
            });

            txtStatus.setText("Fotos seleccionadas: " + photoUris.size() + " ✅");
        }
    }

    // ================= DRAG =================

    private void setupDrag() {
        imgLogoDrag.setOnTouchListener((v, e) -> {
            if (imgPreview.getDrawable() == null) return false;

            switch (e.getAction()) {
                case MotionEvent.ACTION_MOVE:
                    v.setX(e.getRawX() - v.getWidth() / 2f);
                    v.setY(e.getRawY() - v.getHeight() / 2f);
                    updateNormalizedPos();
                    return true;
            }
            return true;
        });
    }

    private void updateNormalizedPos() {
        RectF imgRect = getImageRect();
        float cx = imgLogoDrag.getX() + imgLogoDrag.getWidth() / 2f;
        float cy = imgLogoDrag.getY() + imgLogoDrag.getHeight() / 2f;

        logoNX = (cx - imgRect.left) / imgRect.width();
        logoNY = (cy - imgRect.top) / imgRect.height();

        updatePosText();
    }

    private void updatePosText() {
        txtPos.setText(String.format("Posición: (%.2f, %.2f)", logoNX, logoNY));
    }

    private RectF getImageRect() {
        Drawable d = imgPreview.getDrawable();
        RectF r = new RectF(0, 0, d.getIntrinsicWidth(), d.getIntrinsicHeight());
        imgPreview.getImageMatrix().mapRect(r);
        r.offset(imgPreview.getX(), imgPreview.getY());
        return r;
    }

    private void placeLogoDefault() {
        RectF r = getImageRect();
        imgLogoDrag.setX(r.centerX() - imgLogoDrag.getWidth() / 2f);
        imgLogoDrag.setY(r.bottom - imgLogoDrag.getHeight() - 20);
        updateNormalizedPos();
    }

    private void updateLogoDragSize() {
        RectF r = getImageRect();
        float scale = sizePct / 100f;     // 100% permitido
        int w = Math.round(r.width() * scale);

        Drawable d = imgLogoDrag.getDrawable();
        float ratio = (float) d.getIntrinsicHeight() / d.getIntrinsicWidth();
        int h = Math.round(w * ratio);

        ViewGroup.LayoutParams lp = imgLogoDrag.getLayoutParams();
        lp.width = w;
        lp.height = h;
        imgLogoDrag.setLayoutParams(lp);
    }

    // ================= EXPORT =================

    private void processAll() {
        if (logoUri == null || photoUris.isEmpty()) return;

        executor.execute(() -> {
            Bitmap logo = loadBitmap(logoUri, 2000);
            int ok = 0;

            for (Uri uri : photoUris) {
                Bitmap base = loadBitmap(uri, 4000);
                Bitmap out = applyWatermark(base, logo);
                save(out);
                base.recycle();
                out.recycle();
                ok++;
            }

            int f = ok;
            runOnUiThread(() ->
                    txtStatus.setText("Listo ✅ Guardadas: " + f + "/" + photoUris.size()));
        });
    }

    private Bitmap applyWatermark(Bitmap base, Bitmap logo) {
        Bitmap out = Bitmap.createBitmap(base.getWidth(), base.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawBitmap(base, 0, 0, null);

        float scale = sizePct / 100f;
        int w = Math.round(base.getWidth() * scale);
        int h = Math.round(w * ((float) logo.getHeight() / logo.getWidth()));

        Bitmap sLogo = Bitmap.createScaledBitmap(logo, w, h, true);

        float x = logoNX * base.getWidth() - w / 2f;
        float y = logoNY * base.getHeight() - h / 2f;

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setAlpha((int) (255 * opacity));
        c.drawBitmap(sLogo, x, y, p);

        sLogo.recycle();
        return out;
    }

    private void save(Bitmap bmp) {
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, "IMG_WM_" + System.currentTimeMillis() + ".jpg");
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            v.put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/Watermarked");

            Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            OutputStream os = getContentResolver().openOutputStream(uri);
            bmp.compress(Bitmap.CompressFormat.JPEG, 95, os);
            os.close();
        } catch (Exception ignored) {}
    }

    // ================= UTIL =================

    private Bitmap loadBitmap(Uri uri, int max) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream is = getContentResolver().openInputStream(uri);
            BitmapFactory.decodeStream(is, null, o);
            is.close();

            int s = 1;
            while (Math.max(o.outWidth / s, o.outHeight / s) > max) s *= 2;

            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            return BitmapFactory.decodeStream(
                    getContentResolver().openInputStream(uri), null, o2);
        } catch (Exception e) {
            return null;
        }
    }
}
