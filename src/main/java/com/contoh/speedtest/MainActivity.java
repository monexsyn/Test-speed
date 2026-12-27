package com.contoh.speedtest;

import android.app.Activity;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

public class MainActivity extends Activity {
    private static final String SERVER = "https://speed.cloudflare.com/";
    private static final long DURASI = 10000;
    private TextView angka, status, hasil;
    private Button tombol;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setFitsSystemWindows(true);
        status = teks(l, "Tekan Mulai", 18);
        angka = teks(l, "0.0", 72);
        teks(l, "Mbps", 18);
        hasil = teks(l, "", 20);
        tombol = new Button(this);
        tombol.setText("Mulai");
        tombol.setOnClickListener(v -> {
            tombol.setEnabled(false);
            hasil.setText("");
            new Thread(this::tes).start();
        });
        l.addView(tombol, new LinearLayout.LayoutParams(-2, -2));
        setContentView(l);
    }

    private TextView teks(LinearLayout l, String s, int ukuran) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(ukuran);
        t.setGravity(Gravity.CENTER);
        t.setPadding(24, 16, 24, 16);
        l.addView(t);
        return t;
    }

    private void tes() {
        try {
            tulis(status, "Mengukur ping...");
            long terbaik = Long.MAX_VALUE;
            for (int i = 0; i < 5; i++) {
                long mulai = SystemClock.elapsedRealtime();
                HttpURLConnection c = buka("__down?bytes=0");
                habiskan(c);
                terbaik = Math.min(terbaik, SystemClock.elapsedRealtime() - mulai);
            }
            String ping = "Ping: " + terbaik + " ms";
            tulis(hasil, ping);

            tulis(status, "Mengukur download...");
            String down = ping + "\nDownload: " + format(ukur(false)) + " Mbps";
            tulis(hasil, down);

            tulis(status, "Mengukur upload...");
            tulis(hasil, down + "\nUpload: " + format(ukur(true)) + " Mbps");
            tulis(status, "Selesai");
        } catch (Exception e) {
            tulis(status, "Gagal. Periksa koneksi internet.");
        }
        runOnUiThread(() -> tombol.setEnabled(true));
    }

    // 4 koneksi sekaligus selama 10 detik
    private double ukur(boolean upload) throws Exception {
        AtomicLong total = new AtomicLong();
        long mulai = SystemClock.elapsedRealtime();
        long batas = mulai + DURASI;
        Thread[] pekerja = new Thread[4];
        for (int i = 0; i < pekerja.length; i++) {
            pekerja[i] = new Thread(() -> {
                byte[] data = new byte[16384];
                try {
                    while (SystemClock.elapsedRealtime() < batas) {
                        if (upload) {
                            HttpURLConnection c = buka("__up");
                            int ukuran = data.length * 32;
                            c.setDoOutput(true);
                            c.setFixedLengthStreamingMode(ukuran);
                            try (OutputStream o = c.getOutputStream()) {
                                for (int k = 0; k < 32; k++) o.write(data);
                            }
                            habiskan(c);
                            total.addAndGet(ukuran);
                        } else {
                            HttpURLConnection c = buka("__down?bytes=10000000");
                            cekKode(c);
                            try (InputStream in = c.getInputStream()) {
                                int n;
                                while (SystemClock.elapsedRealtime() < batas
                                        && (n = in.read(data)) != -1) total.addAndGet(n);
                            }
                        }
                    }
                } catch (IOException ignored) { }
            });
            pekerja[i].start();
        }
        while (SystemClock.elapsedRealtime() < batas) {
            Thread.sleep(300);
            tulis(angka, format(mbps(total.get(), mulai)));
        }
        for (Thread t : pekerja) t.join();
        if (total.get() == 0) throw new IOException("tidak ada data");
        double akhir = mbps(total.get(), mulai);
        tulis(angka, format(akhir));
        return akhir;
    }

    private static double mbps(long byteTotal, long mulai) {
        long ms = Math.max(1, SystemClock.elapsedRealtime() - mulai);
        return byteTotal * 8.0 / ms / 1000.0;
    }

    private static HttpURLConnection buka(String path) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(SERVER + path).openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(5000);
        c.setUseCaches(false);
        return c;
    }

    private static void cekKode(HttpURLConnection c) throws IOException {
        if (c.getResponseCode() != 200) throw new IOException("server menolak");
    }

    private static void habiskan(HttpURLConnection c) throws IOException {
        cekKode(c);
        try (InputStream in = c.getInputStream()) {
            byte[] buang = new byte[1024];
            while (in.read(buang) != -1) { }
        }
    }

    private static String format(double v) {
        return String.format(Locale.US, "%.1f", v);
    }

    private void tulis(TextView t, String s) {
        runOnUiThread(() -> t.setText(s));
    }
}
