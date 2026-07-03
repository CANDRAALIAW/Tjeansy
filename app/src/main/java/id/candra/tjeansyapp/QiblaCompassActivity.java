package id.candra.tjeansyapp;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.Locale;

public class QiblaCompassActivity extends AppCompatActivity implements TextToSpeech.OnInitListener, SensorEventListener {
    private TextToSpeech tts;
    private boolean isTtsInitialized = false;
    private TextView tvStatus;
    
    private SensorManager sensorManager;
    private Sensor rotationVectorSensor;
    private Sensor accelerometerSensor;
    private Sensor magnetometerSensor;
    private float[] gravityValues;
    private float[] magneticValues;
    
    private float qiblaBearing = 293.0f; // Default bearing for Indonesia (approximate)
    private long lastSpeakTime = 0;
    
    private static final int PERMISSION_REQUEST_LOC = 3;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_qibla_compass);

        tvStatus = findViewById(R.id.tvStatus);
        tvStatus.setText("Memulai Kompas Kiblat...");

        tts = new TextToSpeech(this, this);

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            rotationVectorSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            if (rotationVectorSensor == null) {
                accelerometerSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                magnetometerSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
            }
        }

        if (rotationVectorSensor == null && (accelerometerSensor == null || magnetometerSensor == null)) {
            tvStatus.setText("Sensor kompas tidak didukung di perangkat ini (tidak ada Magnetometer).");
        }

        Button btnRepeat = findViewById(R.id.btnRepeat);
        btnRepeat.setText("Ulangi Petunjuk");
        btnRepeat.setOnClickListener(v -> speak("Putar perlahan perangkat Anda. Aplikasi akan berbunyi saat arah kiblat sudah tepat."));
        
        checkLocationPermission();
    }
    
    private void checkLocationPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, PERMISSION_REQUEST_LOC);
        } else {
            calculateExactQibla();
        }
    }
    
    private void calculateExactQibla() {
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            Location loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (loc == null) loc = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
            
            if (loc != null) {
                Location mecca = new Location("");
                mecca.setLatitude(21.4225);
                mecca.setLongitude(39.8262);
                float bearing = loc.bearingTo(mecca);
                if (bearing < 0) bearing += 360;
                qiblaBearing = bearing;
            }
        } catch (SecurityException e) {
            e.printStackTrace();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (rotationVectorSensor != null) {
            sensorManager.registerListener(this, rotationVectorSensor, SensorManager.SENSOR_DELAY_UI);
        } else if (accelerometerSensor != null && magnetometerSensor != null) {
            sensorManager.registerListener(this, accelerometerSensor, SensorManager.SENSOR_DELAY_UI);
            sensorManager.registerListener(this, magnetometerSensor, SensorManager.SENSOR_DELAY_UI);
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
        float azimuth = -1f;
        
        if (event.sensor.getType() == Sensor.TYPE_ROTATION_VECTOR) {
            float[] rotationMatrix = new float[9];
            SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values);
            float[] orientation = new float[3];
            SensorManager.getOrientation(rotationMatrix, orientation);
            azimuth = (float) Math.toDegrees(orientation[0]);
        } else if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            gravityValues = event.values.clone();
        } else if (event.sensor.getType() == Sensor.TYPE_MAGNETIC_FIELD) {
            magneticValues = event.values.clone();
        }
        
        if (gravityValues != null && magneticValues != null && event.sensor.getType() != Sensor.TYPE_ROTATION_VECTOR) {
            float[] rotationMatrix = new float[9];
            boolean success = SensorManager.getRotationMatrix(rotationMatrix, null, gravityValues, magneticValues);
            if (success) {
                float[] orientation = new float[3];
                SensorManager.getOrientation(rotationMatrix, orientation);
                azimuth = (float) Math.toDegrees(orientation[0]);
            }
        }
        
        if (azimuth != -1f) {
            if (azimuth < 0) azimuth += 360;
            
            float difference = Math.abs(azimuth - qiblaBearing);
            if (difference > 180) difference = 360 - difference;
            
            if (difference < 5.0f) {
                tvStatus.setText("Arah Kiblat Tepat!");
                long currentTime = System.currentTimeMillis();
                if (currentTime - lastSpeakTime > 3000) { // Speak every 3 seconds if held at Qibla
                    speak("Arah Kiblat Tepat.");
                    lastSpeakTime = currentTime;
                }
            } else {
                tvStatus.setText(String.format(Locale.getDefault(), "Derajat Anda: %.0f\nDerajat Kiblat: %.0f", azimuth, qiblaBearing));
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_LOC && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            calculateExactQibla();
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
            speak("Kompas kiblat diaktifkan. Putar perlahan perangkat Anda.");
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
