package id.candra.tjeansyapp;

import android.content.Intent;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Locale;

public class MainActivity extends AppCompatActivity implements TextToSpeech.OnInitListener {

    private static final String TAG = "MataAI_Main";
    private TextToSpeech tts;
    private boolean isTtsInitialized = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Inisialisasi Text-to-Speech
        tts = new TextToSpeech(this, this);

        setupButtons();
    }

    private void setupButtons() {
        View btnMoneyReader = findViewById(R.id.btnMoneyReader);
        View btnDocumentReader = findViewById(R.id.btnDocumentReader);
        View btnColorDetection = findViewById(R.id.btnColorDetection);
        View btnLightDetection = findViewById(R.id.btnLightDetection);
        View btnReceiptReader = findViewById(R.id.btnReceiptReader);
        View btnSosButton = findViewById(R.id.btnSosButton);
        View btnVoiceCalculator = findViewById(R.id.btnVoiceCalculator);
        View btnQiblaCompass = findViewById(R.id.btnQiblaCompass);

        setupButtonWithSpeech(btnMoneyReader, "Mendeteksi Uang Rupiah", MoneyReaderActivity.class);
        setupButtonWithSpeech(btnDocumentReader, "Membaca Dokumen", DocumentReaderActivity.class);
        setupButtonWithSpeech(btnColorDetection, "Mendeteksi Warna", ColorDetectionActivity.class);
        setupButtonWithSpeech(btnLightDetection, "Pemandu Cahaya", LightDetectionActivity.class);
        setupButtonWithSpeech(btnReceiptReader, "Membaca Struk Belanja", ReceiptReaderActivity.class);
        setupButtonWithSpeech(btnSosButton, "Tombol SOS Cerdas", SosButtonActivity.class);
        setupButtonWithSpeech(btnVoiceCalculator, "Kalkulator Suara", VoiceCalculatorActivity.class);
        setupButtonWithSpeech(btnQiblaCompass, "Kompas Kiblat", QiblaCompassActivity.class);
    }

    private void setupButtonWithSpeech(View button, String spokenText, Class<?> activityClass) {
        button.setOnLongClickListener(v -> {
            speak(spokenText);
            return true;
        });

        button.setOnClickListener(v -> {
            speak("Membuka " + spokenText);
            Intent intent = new Intent(MainActivity.this, activityClass);
            startActivity(intent);
        });
    }

    private void speak(String text) {
        if (!isTtsInitialized) return;
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "MenuID");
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
            speak("Aplikasi Mata A.I. Menu Utama. Silakan sentuh dan tahan layar untuk mendengar nama fitur, lalu ketuk untuk membuka.");
        } else {
            Log.e(TAG, "Gagal menginisialisasi Text-to-Speech.");
            Toast.makeText(this, "Text-to-Speech gagal diaktifkan.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
    }
}