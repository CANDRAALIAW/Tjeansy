package id.candra.tjeansyapp;

import android.Manifest;
import android.content.pm.PackageManager;
import android.media.Image;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.util.Size;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class DocumentReaderActivity extends AppCompatActivity implements TextToSpeech.OnInitListener {

    private static final String TAG = "DocumentReader";
    private static final int CAMERA_PERMISSION_CODE = 101;

    private PreviewView viewFinder;
    private TextView tvStatus;
    private Button btnRepeat;
    private Button btnAction;

    private TextToSpeech tts;
    private boolean isTtsInitialized = false;
    private String lastSpokenText = "";

    private ExecutorService cameraExecutor;
    private ProcessCameraProvider cameraProvider;
    private ImageAnalysis imageAnalysis;

    private TextRecognizer textRecognizer;

    private boolean isAnalysisEnabled = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_document_reader);

        viewFinder = findViewById(R.id.viewFinder);
        tvStatus = findViewById(R.id.tvStatus);
        btnRepeat = findViewById(R.id.btnRepeat);
        btnAction = findViewById(R.id.btnAction);

        tts = new TextToSpeech(this, this);
        textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        cameraExecutor = Executors.newSingleThreadExecutor();

        btnRepeat.setOnClickListener(v -> speak(lastSpokenText, true));
        btnAction.setOnClickListener(v -> {
            speak("Memindai dokumen...", true);
            isAnalysisEnabled = true; // Trigger satu kali analisis
        });

        if (allPermissionsGranted()) {
            startCamera();
        } else {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, CAMERA_PERMISSION_CODE);
        }
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture = ProcessCameraProvider.getInstance(this);
        cameraProviderFuture.addListener(() -> {
            try {
                cameraProvider = cameraProviderFuture.get();
                bindCameraUseCases();
            } catch (ExecutionException | InterruptedException e) {
                Log.e(TAG, "Gagal menginisialisasi kamera: " + e.getMessage());
                speak("Gagal membuka kamera.", true);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void bindCameraUseCases() {
        if (cameraProvider == null) return;
        Preview preview = new Preview.Builder().build();
        preview.setSurfaceProvider(viewFinder.getSurfaceProvider());

        imageAnalysis = new ImageAnalysis.Builder()
                .setTargetResolution(new Size(1280, 720))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build();

        imageAnalysis.setAnalyzer(cameraExecutor, this::analyzeImage);
        CameraSelector cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA;
        try {
            cameraProvider.unbindAll();
            cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalysis);
        } catch (Exception e) {
            Log.e(TAG, "Gagal binding CameraX use cases: " + e.getMessage());
        }
    }

    @OptIn(markerClass = ExperimentalGetImage.class)
    private void analyzeImage(@NonNull ImageProxy imageProxy) {
        Image mediaImage = imageProxy.getImage();
        if (mediaImage == null || !isAnalysisEnabled) {
            imageProxy.close();
            return;
        }

        InputImage image = InputImage.fromMediaImage(mediaImage, imageProxy.getImageInfo().getRotationDegrees());
        processDocumentText(image, imageProxy);
    }

    private void processDocumentText(InputImage image, ImageProxy imageProxy) {
        isAnalysisEnabled = false; // Matikan analisis setelah dipicu satu kali
        textRecognizer.process(image)
                .addOnSuccessListener(result -> {
                    String fullText = result.getText().trim();
                    if (fullText.isEmpty()) {
                        runOnUiThread(() -> tvStatus.setText("Tidak ada teks terdeteksi di dokumen."));
                        speak("Teks tidak ditemukan. Coba posisikan dokumen lebih dekat dan stabil.", true);
                    } else {
                        runOnUiThread(() -> tvStatus.setText(fullText));
                        speak("Membacakan dokumen: " + fullText, true);
                    }
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "OCR Dokumen gagal: " + e.getMessage());
                    speak("Gagal membaca dokumen.", true);
                })
                .addOnCompleteListener(task -> imageProxy.close());
    }

    private void speak(String text, boolean interrupt) {
        if (!isTtsInitialized || text == null || text.trim().isEmpty()) return;
        if (!interrupt && text.equals(lastSpokenText)) return;

        lastSpokenText = text;
        int queueMode = interrupt ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD;
        tts.speak(text, queueMode, null, "UtteranceID");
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
            speak("Mode Dokumen diaktifkan. Letakkan dokumen di depan kamera dan tekan tombol Ambil Foto untuk membaca.", true);
        } else {
            Toast.makeText(this, "Text-to-Speech gagal diaktifkan.", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean allPermissionsGranted() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == CAMERA_PERMISSION_CODE) {
            if (allPermissionsGranted()) {
                startCamera();
            } else {
                speak("Izin kamera ditolak. Aplikasi membutuhkan akses kamera untuk bekerja.", true);
                finish();
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        if (cameraExecutor != null) {
            cameraExecutor.shutdown();
        }
        if (textRecognizer != null) {
            textRecognizer.close();
        }
    }
}
