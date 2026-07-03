package id.candra.tjeansyapp;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.Locale;

public class VoiceCalculatorActivity extends AppCompatActivity implements TextToSpeech.OnInitListener {
    private TextToSpeech tts;
    private boolean isTtsInitialized = false;
    private SpeechRecognizer speechRecognizer;
    private TextView tvStatus;
    private Button btnRepeat;
    private static final int PERMISSION_REQUEST_AUDIO = 1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_voice_calculator);

        tvStatus = findViewById(R.id.tvStatus);
        btnRepeat = findViewById(R.id.btnRepeat);
        
        tvStatus.setText("Ketuk tombol di bawah dan ucapkan angka (misal: 5 tambah 3)");
        btnRepeat.setText("Mulai Bicara");

        tts = new TextToSpeech(this, this);

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, PERMISSION_REQUEST_AUDIO);
        } else {
            setupSpeechRecognizer();
        }

        btnRepeat.setOnClickListener(v -> startListening());
    }

    private void setupSpeechRecognizer() {
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            speechRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                    tvStatus.setText("Mendengarkan...");
                }
                @Override
                public void onBeginningOfSpeech() {}
                @Override
                public void onRmsChanged(float rmsdB) {}
                @Override
                public void onBufferReceived(byte[] buffer) {}
                @Override
                public void onEndOfSpeech() {}
                @Override
                public void onError(int error) {
                    tvStatus.setText("Gagal mendengar, silakan coba lagi.");
                    speak("Gagal mendengar, silakan coba lagi.");
                }

                @Override
                public void onResults(Bundle results) {
                    ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty()) {
                        String spokenText = matches.get(0).toLowerCase();
                        tvStatus.setText("Anda bilang: " + spokenText);
                        calculate(spokenText);
                    }
                }
                @Override
                public void onPartialResults(Bundle partialResults) {}
                @Override
                public void onEvent(int eventType, Bundle params) {}
            });
        } else {
            tvStatus.setText("Layanan suara bawaan offline tidak tersedia, akan menggunakan pop-up sistem.");
        }
    }

    private void startListening() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID");
        
        if (SpeechRecognizer.isRecognitionAvailable(this) && speechRecognizer != null) {
            speechRecognizer.startListening(intent);
        } else {
            intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Ucapkan perhitungan matematika (misal: lima tambah tiga)");
            try {
                startActivityForResult(intent, 100);
            } catch (Exception e) {
                tvStatus.setText("Fitur pengenal suara benar-benar tidak didukung di perangkat ini.");
                speak("Maaf, fitur ini tidak didukung di handphone Anda.");
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 100 && resultCode == RESULT_OK && data != null) {
            ArrayList<String> matches = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (matches != null && !matches.isEmpty()) {
                String spokenText = matches.get(0).toLowerCase();
                tvStatus.setText("Anda bilang: " + spokenText);
                calculate(spokenText);
            }
        }
    }

    private void calculate(String input) {
        // Simple logic for standard arithmetic in Indonesian
        input = input.replace("tambah", "+").replace("kurang", "-").replace("kali", "*").replace("bagi", "/");
        input = input.replaceAll("[^0-9\\+\\-\\*\\/]", ""); // Remove spaces and non math chars
        
        try {
            double result = eval(input);
            String resultStr = (result == (long) result) ? String.valueOf((long) result) : String.valueOf(result);
            tvStatus.setText("Hasil: " + resultStr);
            speak("Hasilnya adalah " + resultStr);
        } catch (Exception e) {
            tvStatus.setText("Maaf, format tidak dipahami.");
            speak("Maaf, format tidak dipahami.");
        }
    }
    
    // Basic math evaluator
    public double eval(final String str) {
        return new Object() {
            int pos = -1, ch;
            void nextChar() { ch = (++pos < str.length()) ? str.charAt(pos) : -1; }
            boolean eat(int charToEat) {
                while (ch == ' ') nextChar();
                if (ch == charToEat) { nextChar(); return true; }
                return false;
            }
            double parse() {
                nextChar();
                double x = parseExpression();
                if (pos < str.length()) throw new RuntimeException("Unexpected: " + (char)ch);
                return x;
            }
            double parseExpression() {
                double x = parseTerm();
                for (;;) {
                    if (eat('+')) x += parseTerm();
                    else if (eat('-')) x -= parseTerm();
                    else return x;
                }
            }
            double parseTerm() {
                double x = parseFactor();
                for (;;) {
                    if (eat('*')) x *= parseFactor();
                    else if (eat('/')) x /= parseFactor();
                    else return x;
                }
            }
            double parseFactor() {
                if (eat('+')) return parseFactor();
                if (eat('-')) return -parseFactor();
                double x;
                int startPos = this.pos;
                if ((ch >= '0' && ch <= '9') || ch == '.') {
                    while ((ch >= '0' && ch <= '9') || ch == '.') nextChar();
                    x = Double.parseDouble(str.substring(startPos, this.pos));
                } else {
                    throw new RuntimeException("Unexpected: " + (char)ch);
                }
                return x;
            }
        }.parse();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_AUDIO && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            setupSpeechRecognizer();
        } else {
            Toast.makeText(this, "Izin mikrofon diperlukan", Toast.LENGTH_SHORT).show();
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
            speak("Kalkulator suara diaktifkan. Ketuk bagian bawah layar lalu sebutkan perhitungannya.");
        } else {
            Toast.makeText(this, "Text-to-Speech gagal diaktifkan.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (speechRecognizer != null) {
            speechRecognizer.destroy();
        }
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
    }
}
