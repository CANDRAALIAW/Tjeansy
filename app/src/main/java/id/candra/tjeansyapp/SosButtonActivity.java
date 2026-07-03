package id.candra.tjeansyapp;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.telephony.SmsManager;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.Locale;

public class SosButtonActivity extends AppCompatActivity implements TextToSpeech.OnInitListener {
    private TextToSpeech tts;
    private boolean isTtsInitialized = false;
    private TextView tvStatus;
    
    private static final int PERMISSION_REQUEST_SOS = 2;
    private LocationManager locationManager;
    
    // Ganti dengan nomor darurat yang sebenarnya
    private static final String EMERGENCY_NUMBER = "081234567890"; 

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sos_button);

        tvStatus = findViewById(R.id.tvStatus);
        tvStatus.setText("Ketuk tombol di bawah untuk memancarkan SOS darurat");

        tts = new TextToSpeech(this, this);
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);

        Button btnRepeat = findViewById(R.id.btnRepeat);
        btnRepeat.setText("Kirim Pesan Darurat (SOS)");
        btnRepeat.setBackgroundColor(0xFFD32F2F); // Red
        
        btnRepeat.setOnClickListener(v -> checkPermissionsAndSendSOS());
    }

    private void checkPermissionsAndSendSOS() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            
            ActivityCompat.requestPermissions(this, new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.SEND_SMS
            }, PERMISSION_REQUEST_SOS);
        } else {
            sendSOS();
        }
    }

    @SuppressLint("MissingPermission")
    private void sendSOS() {
        tvStatus.setText("Mencari lokasi...");
        speak("Mencari lokasi Anda. Mohon tunggu.");

        Location location = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
        if (location == null) {
            location = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
        }

        if (location != null) {
            sendSmsWithLocation(location.getLatitude(), location.getLongitude());
        } else {
            // Request single update
            locationManager.requestSingleUpdate(LocationManager.GPS_PROVIDER, new LocationListener() {
                @Override
                public void onLocationChanged(@NonNull Location loc) {
                    sendSmsWithLocation(loc.getLatitude(), loc.getLongitude());
                }
                @Override
                public void onStatusChanged(String provider, int status, Bundle extras) {}
                @Override
                public void onProviderEnabled(@NonNull String provider) {}
                @Override
                public void onProviderDisabled(@NonNull String provider) {}
            }, null);
        }
    }

    private void sendSmsWithLocation(double lat, double lng) {
        try {
            String mapsLink = "https://maps.google.com/?q=" + lat + "," + lng;
            String message = "DARURAT! Saya butuh bantuan. Lokasi saya: " + mapsLink;
            
            SmsManager smsManager = SmsManager.getDefault();
            smsManager.sendTextMessage(EMERGENCY_NUMBER, null, message, null, null);
            
            tvStatus.setText("Pesan SOS terkirim ke " + EMERGENCY_NUMBER);
            speak("Pesan darurat beserta lokasi Anda telah terkirim.");
        } catch (Exception e) {
            tvStatus.setText("Gagal mengirim SOS.");
            speak("Gagal mengirim pesan darurat. Pastikan Anda memiliki pulsa.");
            e.printStackTrace();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_SOS) {
            boolean allGranted = true;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    allGranted = false;
                    break;
                }
            }
            if (allGranted && grantResults.length > 0) {
                sendSOS();
            } else {
                Toast.makeText(this, "Izin Lokasi & SMS diperlukan untuk fitur SOS", Toast.LENGTH_SHORT).show();
                speak("Izin ditolak. Fitur SOS tidak dapat digunakan.");
            }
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
            speak("Tombol SOS cerdas siap. Ketuk bagian bawah layar untuk meminta bantuan darurat.");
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
