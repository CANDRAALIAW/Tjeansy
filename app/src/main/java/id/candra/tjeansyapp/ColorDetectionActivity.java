package id.candra.tjeansyapp;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.util.Size;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ColorDetectionActivity extends AppCompatActivity implements TextToSpeech.OnInitListener {
    private TextToSpeech tts;
    private boolean isTtsInitialized = false;
    private PreviewView viewFinder;
    private TextView tvStatus;
    
    private ExecutorService cameraExecutor;
    private String lastSpokenColor = "";
    private long lastSpeakTime = 0;
    
    private static final int PERMISSION_REQUEST_CAMERA = 4;
    private Map<String, int[]> knownColors;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_color_detection);

        viewFinder = findViewById(R.id.viewFinder);
        tvStatus = findViewById(R.id.tvStatus);
        
        tvStatus.setText("Mendeteksi Warna...");
        
        initKnownColors();

        tts = new TextToSpeech(this, this);
        cameraExecutor = Executors.newSingleThreadExecutor();

        Button btnRepeat = findViewById(R.id.btnRepeat);
        btnRepeat.setText("Ulangi Suara");
        btnRepeat.setOnClickListener(v -> speak(lastSpokenColor.isEmpty() ? "Warna belum terdeteksi" : lastSpokenColor));

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, PERMISSION_REQUEST_CAMERA);
        }
    }
    
    private void initKnownColors() {
        knownColors = new HashMap<>();
        knownColors.put("Merah", new int[]{255, 0, 0});
        knownColors.put("Hijau", new int[]{0, 255, 0});
        knownColors.put("Biru", new int[]{0, 0, 255});
        knownColors.put("Kuning", new int[]{255, 255, 0});
        knownColors.put("Putih", new int[]{255, 255, 255});
        knownColors.put("Hitam", new int[]{0, 0, 0});
        knownColors.put("Abu-abu", new int[]{128, 128, 128});
        knownColors.put("Jingga", new int[]{255, 165, 0});
        knownColors.put("Cokelat", new int[]{139, 69, 19});
        knownColors.put("Ungu", new int[]{128, 0, 128});
        knownColors.put("Merah Muda", new int[]{255, 192, 203});
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture = ProcessCameraProvider.getInstance(this);

        cameraProviderFuture.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = cameraProviderFuture.get();

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(viewFinder.getSurfaceProvider());

                ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                        .setTargetResolution(new Size(640, 480))
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();

                imageAnalysis.setAnalyzer(cameraExecutor, this::analyzeImage);

                CameraSelector cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA;

                cameraProvider.unbindAll();
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalysis);

            } catch (ExecutionException | InterruptedException e) {
                Log.e("ColorDetection", "Use case binding failed", e);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void analyzeImage(ImageProxy image) {
        try {
            android.graphics.Bitmap bitmap = image.toBitmap();
            if (bitmap != null) {
                int centerX = bitmap.getWidth() / 2;
                int centerY = bitmap.getHeight() / 2;
                
                long rSum = 0, gSum = 0, bSum = 0;
                int count = 0;
                
                for (int y = centerY - 5; y < centerY + 5; y++) {
                    for (int x = centerX - 5; x < centerX + 5; x++) {
                        if (x >= 0 && x < bitmap.getWidth() && y >= 0 && y < bitmap.getHeight()) {
                            int pixel = bitmap.getPixel(x, y);
                            rSum += android.graphics.Color.red(pixel);
                            gSum += android.graphics.Color.green(pixel);
                            bSum += android.graphics.Color.blue(pixel);
                            count++;
                        }
                    }
                }
                
                if (count > 0) {
                    int r = (int) (rSum / count);
                    int g = (int) (gSum / count);
                    int b = (int) (bSum / count);
                    
                    String colorName = getNearestColorName(r, g, b);
                    
                    runOnUiThread(() -> {
                        tvStatus.setText("Warna: " + colorName);
                        
                        long currentTime = System.currentTimeMillis();
                        if (!colorName.equals(lastSpokenColor) || (currentTime - lastSpeakTime > 4000)) {
                            lastSpokenColor = colorName;
                            lastSpeakTime = currentTime;
                            speak(colorName);
                        }
                    });
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            image.close();
        }
    }
    
    private String getNearestColorName(int r, int g, int b) {
        String closest = "Tidak diketahui";
        double minDistance = Double.MAX_VALUE;
        
        for (Map.Entry<String, int[]> entry : knownColors.entrySet()) {
            int[] rgb = entry.getValue();
            double distance = Math.pow(r - rgb[0], 2) + Math.pow(g - rgb[1], 2) + Math.pow(b - rgb[2], 2);
            if (distance < minDistance) {
                minDistance = distance;
                closest = entry.getKey();
            }
        }
        return closest;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CAMERA && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            Toast.makeText(this, "Izin kamera diperlukan", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void speak(String text) {
        if (!isTtsInitialized) return;
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "UtteranceID");
    }

    @Override
    public void onInit(int status) {
        if (status == TextToSpeech.SUCCESS) {
            Locale locale = new Locale("id", "ID");
            int result = tts.setLanguage(locale);
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.getDefault());
            }
            isTtsInitialized = true;
            speak("Kamera aktif. Arahkan benda ke tengah layar untuk mendeteksi warna.");
        } else {
            Toast.makeText(this, "Text-to-Speech gagal diaktifkan.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cameraExecutor.shutdown();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
    }
}
