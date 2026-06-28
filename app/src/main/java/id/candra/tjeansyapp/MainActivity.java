package id.candra.tjeansyapp;

import android.Manifest;
import android.content.pm.PackageManager;
import android.media.Image;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.util.Size;
import android.view.View;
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

import com.google.android.material.tabs.TabLayout;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity implements TextToSpeech.OnInitListener {

    private static final String TAG = "MataAI";
    private static final int CAMERA_PERMISSION_CODE = 101;

    private PreviewView viewFinder;
    private TextView tvStatus;
    private Button btnRepeat;
    private Button btnAction;
    private TabLayout modeTabLayout;

    private TextToSpeech tts;
    private boolean isTtsInitialized = false;
    private String lastSpokenText = "";

    private ExecutorService cameraExecutor;
    private ProcessCameraProvider cameraProvider;
    private ImageAnalysis imageAnalysis;

    // Mode Selector: 0 = Teks, 1 = Dokumen, 2 = Uang
    private int currentMode = 0;
    private boolean isAnalysisEnabled = true;

    // ML Kit Clients
    private TextRecognizer textRecognizer;

    private long lastAnalysisTime = 0;
    private static final long ANALYSIS_THROTTLE_MS = 1500; // Analisis setiap 1.5 detik agar hemat CPU & baterai

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Bind Views
        viewFinder = findViewById(R.id.viewFinder);
        tvStatus = findViewById(R.id.tvStatus);
        btnRepeat = findViewById(R.id.btnRepeat);
        btnAction = findViewById(R.id.btnAction);
        modeTabLayout = findViewById(R.id.modeTabLayout);

        // Inisialisasi Text-to-Speech
        tts = new TextToSpeech(this, this);

        // Inisialisasi ML Kit Clients
        textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);

        cameraExecutor = Executors.newSingleThreadExecutor();

        // Setup Mode TabLayout
        setupTabLayout();

        // Setup Button Listeners
        btnRepeat.setOnClickListener(v -> speak(lastSpokenText, true));

        btnAction.setOnClickListener(v -> {
            if (currentMode == 1) { // Mode Dokumen
                speak("Memindai dokumen...", true);
                isAnalysisEnabled = true; // Trigger satu kali analisis
            } else {
                speak("Tombol aksi hanya digunakan untuk mode dokumen.", false);
            }
        });

        // Request Permissions
        if (allPermissionsGranted()) {
            startCamera();
        } else {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, CAMERA_PERMISSION_CODE);
        }
    }

    private void setupTabLayout() {
        modeTabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                currentMode = tab.getPosition();
                isAnalysisEnabled = (currentMode != 1); // Mode dokumen nunggu tombol "Ambil Foto"

                String modeName = "";
                switch (currentMode) {
                    case 0:
                        modeName = "Mode Teks Pendek diaktifkan. Arahkan kamera ke teks untuk membacanya.";
                        btnAction.setVisibility(View.GONE);
                        break;
                    case 1:
                        modeName = "Mode Dokumen diaktifkan. Letakkan dokumen di depan kamera dan tekan tombol Ambil Foto untuk membaca.";
                        btnAction.setVisibility(View.VISIBLE);
                        break;
                    case 2:
                        modeName = "Mode Uang Rupiah diaktifkan. Arahkan kamera ke uang kertas.";
                        btnAction.setVisibility(View.GONE);
                        break;
                }
                tvStatus.setText(tab.getText());
                speak(modeName, true);
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                // Suarakan kembali petunjuk mode
                onTabSelected(tab);
            }
        });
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

        // Preview Use Case
        Preview preview = new Preview.Builder().build();
        preview.setSurfaceProvider(viewFinder.getSurfaceProvider());

        // ImageAnalysis Use Case
        imageAnalysis = new ImageAnalysis.Builder()
                .setTargetResolution(new Size(1280, 720))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build();

        imageAnalysis.setAnalyzer(cameraExecutor, this::analyzeImage);

        // Bind to lifecycle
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

        long currentTime = System.currentTimeMillis();
        // Cek jika belum waktunya menganalisis frame baru (throttling)
        if (currentMode != 1 && (currentTime - lastAnalysisTime < ANALYSIS_THROTTLE_MS)) {
            imageProxy.close();
            return;
        }
        lastAnalysisTime = currentTime;

        InputImage image = InputImage.fromMediaImage(mediaImage, imageProxy.getImageInfo().getRotationDegrees());

        switch (currentMode) {
            case 0: // Teks Pendek
                processShortText(image, imageProxy);
                break;
            case 1: // Dokumen
                processDocumentText(image, imageProxy);
                break;
            case 2: // Uang Rupiah
                processIndonesianCurrency(image, imageProxy);
                break;
            default:
                imageProxy.close();
        }
    }

    private void processShortText(InputImage image, ImageProxy imageProxy) {
        textRecognizer.process(image)
                .addOnSuccessListener(result -> {
                    String text = result.getText().trim();
                    if (!text.isEmpty()) {
                        // Ambil baris pertama atau teks pendek untuk mode ini
                        String[] lines = text.split("\n");
                        StringBuilder shortTextBuilder = new StringBuilder();
                        for (int i = 0; i < Math.min(lines.length, 3); i++) {
                            shortTextBuilder.append(lines[i]).append(" ");
                        }
                        String spokenResult = shortTextBuilder.toString().trim();
                        runOnUiThread(() -> tvStatus.setText(spokenResult));
                        speak(spokenResult, false);
                    }
                })
                .addOnFailureListener(e -> Log.e(TAG, "OCR gagal: " + e.getMessage()))
                .addOnCompleteListener(task -> imageProxy.close());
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

    private void processIndonesianCurrency(InputImage image, ImageProxy imageProxy) {
        textRecognizer.process(image)
                .addOnSuccessListener(result -> {
                    String text = result.getText().toLowerCase().replaceAll("[^a-zA-Z0-9\\s.]", "");
                    String detectedCurrency = null;

                    // 1. Pecah teks berdasarkan spasi untuk mencocokkan nominal secara tepat
                    String[] tokens = text.split("\\s+");
                    for (String token : tokens) {
                        // Hilangkan titik desimal untuk standardisasi (misal "100.000" -> "100000")
                        String cleanToken = token.replace(".", "");
                        if (cleanToken.equals("100000")) {
                            detectedCurrency = "Seratus Ribu Rupiah";
                            break;
                        } else if (cleanToken.equals("50000")) {
                            detectedCurrency = "Lima Puluh Ribu Rupiah";
                            break;
                        } else if (cleanToken.equals("20000")) {
                            detectedCurrency = "Dua Puluh Ribu Rupiah";
                            break;
                        } else if (cleanToken.equals("10000")) {
                            detectedCurrency = "Sepuluh Ribu Rupiah";
                            break;
                        } else if (cleanToken.equals("5000")) {
                            detectedCurrency = "Lima Ribu Rupiah";
                            break;
                        } else if (cleanToken.equals("2000")) {
                            detectedCurrency = "Dua Ribu Rupiah";
                            break;
                        } else if (cleanToken.equals("1000")) {
                            detectedCurrency = "Seribu Rupiah";
                            break;
                        }
                    }

                    // 2. Jika nominal angka tidak ditemukan, coba periksa tulisan huruf nominalnya
                    if (detectedCurrency == null) {
                        if (text.contains("seratus ribu") || text.contains("seratusribu")) {
                            detectedCurrency = "Seratus Ribu Rupiah";
                        } else if (text.contains("lima puluh ribu") || text.contains("limapuluhribu")) {
                            detectedCurrency = "Lima Puluh Ribu Rupiah";
                        } else if (text.contains("dua puluh ribu") || text.contains("duapuluhribu")) {
                            detectedCurrency = "Dua Puluh Ribu Rupiah";
                        } else if (text.contains("sepuluh ribu") || text.contains("sepuluhribu")) {
                            detectedCurrency = "Sepuluh Ribu Rupiah";
                        } else if (text.contains("lima ribu") || text.contains("limaribu")) {
                            detectedCurrency = "Lima Ribu Rupiah";
                        } else if (text.contains("dua ribu") || text.contains("duaribu")) {
                            detectedCurrency = "Dua Ribu Rupiah";
                        } else if (text.contains("seribu") || text.contains("se ribu")) {
                            detectedCurrency = "Seribu Rupiah";
                        }
                    }

                    if (detectedCurrency != null) {
                        String finalCurrency = detectedCurrency;
                        runOnUiThread(() -> tvStatus.setText(finalCurrency));
                        speak(finalCurrency, true);
                    } else {
                        runOnUiThread(() -> tvStatus.setText("Mencari Uang Rupiah..."));
                    }
                })
                .addOnFailureListener(e -> Log.e(TAG, "Ocr Rupiah gagal: " + e.getMessage()))
                .addOnCompleteListener(task -> imageProxy.close());
    }



    private void speak(String text, boolean interrupt) {
        if (!isTtsInitialized || text == null || text.trim().isEmpty()) return;

        // Hindari mengucapkan teks yang sama berulang-ulang kecuali jika di-interrupt atau ditekan manual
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
                Log.e(TAG, "Bahasa Indonesia tidak didukung, menggunakan bahasa default.");
                tts.setLanguage(Locale.getDefault());
            }

            isTtsInitialized = true;
            speak("Selamat datang di Mata A.I. Aplikasi siap digunakan. Silakan arahkan kamera Anda.", true);
        } else {
            Log.e(TAG, "Gagal menginisialisasi Text-to-Speech.");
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
                Toast.makeText(this, "Izin kamera diperlukan untuk menjalankan aplikasi.", Toast.LENGTH_LONG).show();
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