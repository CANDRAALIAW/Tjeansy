package id.candra.tjeansyapp;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Locale;

public class LightDetectionActivity extends AppCompatActivity implements TextToSpeech.OnInitListener, SensorEventListener {

    private TextToSpeech tts;
    private boolean isTtsInitialized = false;
    private SensorManager sensorManager;
    private Sensor lightSensor;
    
    private TextView tvStatus;
    private String currentStateStr = "";
    private long lastSpeakTime = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_light_detection);

        tvStatus = findViewById(R.id.tvStatus);
        tvStatus.setText("Mendeteksi cahaya...");

        tts = new TextToSpeech(this, this);

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);
        }

        if (lightSensor == null) {
            tvStatus.setText("Sensor Cahaya tidak tersedia di perangkat ini.");
        }

        Button btnRepeat = findViewById(R.id.btnRepeat);
        btnRepeat.setOnClickListener(v -> speak(currentStateStr.isEmpty() ? "Belum mendeteksi cahaya" : currentStateStr));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (lightSensor != null) {
            sensorManager.registerListener(this, lightSensor, SensorManager.SENSOR_DELAY_NORMAL);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_LIGHT) {
            float lux = event.values[0];
            String newState;
            
            if (lux < 20) {
                newState = "Ruangan Gelap";
            } else if (lux < 100) {
                newState = "Ruangan Redup";
            } else {
                newState = "Ruangan Terang";
            }

            if (!newState.equals(currentStateStr)) {
                currentStateStr = newState;
                tvStatus.setText("Status: " + currentStateStr + " (" + lux + " lux)");
                
                long currentTime = System.currentTimeMillis();
                // Speak only if 3 seconds have passed to avoid spam
                if (currentTime - lastSpeakTime > 3000) {
                    speak(currentStateStr);
                    lastSpeakTime = currentTime;
                }
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // Not needed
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
            speak("Pemandu cahaya diaktifkan.");
        } else {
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
