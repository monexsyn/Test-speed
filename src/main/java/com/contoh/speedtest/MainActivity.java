package com.contoh.speedtest;

import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

public class MainActivity extends Activity {
    private static final String SERVER = "https://speed.cloudflare.com/";
    private static final long DURASI = 10000;
    private static final int HITAM = 0xFF0A0A12, KOTAK = 0xFF14141F, KUNING = 0xFFFCEE0A,
            CYAN = 0xFF00F0FF, PINK = 0xFFFF2A6D, HIJAU = 0xFF39FF88;
    private Layar layar;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(HITAM);
        getWindow().setNavigationBarColor(HITAM);
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(HITAM);
        f.setFitsSystemWindows(true);
        layar = new Layar(this);
        layar.riwayat = getPreferences(MODE_PRIVATE).getString("riwayat", "");
        f.addView(layar);
        setContentView(f);
    }

    @Override
    public void onWindowFocusChanged(boolean fokus) {
        super.onWindowFocusChanged(fokus);
        layar.jaringan = jenisJaringan();
        layar.invalidate();
    }

    private String jenisJaringan() {
        ConnectivityManager m = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        NetworkCapabilities n = m.getNetworkCapabilities(m.getActiveNetwork());
        if (n == null) return "OFFLINE";
        if (n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "WI-FI";
        if (n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "SELULER";
        return "LAINNYA";
    }

    private void tes() {
        try {
            layar.jaringan = jenisJaringan();
            atur("MENCARI SERVER");
            String kode = "?";
            HttpURLConnection t = buka("cdn-cgi/trace");
            cekKode(t);
            try (BufferedReader r = new BufferedReader(new InputStreamReader(t.getInputStream()))) {
                String baris;
                while ((baris = r.readLine()) != null)
                    if (baris.startsWith("colo=")) kode = baris.substring(5);
            }
            layar.server = "CLOUDFLARE • " + kota(kode);

            atur("PING");
            habiskan(buka("__down?bytes=0"));
            long terbaik = Long.MAX_VALUE, lama = -1, selisih = 0;
            for (int i = 0; i < 10; i++) {
                long mulai = SystemClock.elapsedRealtime();
                habiskan(buka("__down?bytes=0"));
                long ms = SystemClock.elapsedRealtime() - mulai;
                terbaik = Math.min(terbaik, ms);
                if (lama >= 0) selisih += Math.abs(ms - lama);
                lama = ms;
            }
            layar.ping = String.valueOf(terbaik);
            layar.jitter = String.valueOf(Math.round(selisih / 9.0));
            atur("DOWNLOAD");
            double d = ukur(false);
            layar.down = format(d);
            atur("UPLOAD");
            layar.up = format(ukur(true));
            layar.status = "SELESAI";
            layar.nilaiKoneksi = d >= 25 ? "✓ LANCAR UNTUK VIDEO 4K"
                    : d >= 5 ? "✓ LANCAR UNTUK VIDEO HD"
                    : d >= 2 ? "CUKUP UNTUK BROWSING" : "KONEKSI LAMBAT";

            String jam = new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date());
            String semua = jam + " ↓" + layar.down + " ↑" + layar.up + " " + layar.ping + "ms "
                    + layar.jaringan + "\n" + layar.riwayat;
            String[] baris = semua.split("\n");
            layar.riwayat = String.join("\n", Arrays.copyOf(baris, Math.min(3, baris.length)));
            getPreferences(MODE_PRIVATE).edit().putString("riwayat", layar.riwayat).apply();
        } catch (Exception e) {
            atur("GAGAL, CEK KONEKSI");
            layar.nilaiKoneksi = "TES GAGAL";
        }
        layar.jalan = false;
        layar.postInvalidate();
    }

    private static String kota(String k) {
        switch (k) {
            case "CGK": return "JAKARTA";
            case "SUB": return "SURABAYA";
            case "DPS": return "DENPASAR";
            case "JOG": return "YOGYAKARTA";
            case "SIN": return "SINGAPURA";
            case "KUL": return "KUALA LUMPUR";
            default: return k;
        }
    }

    private void atur(String status) {
        layar.status = status;
        layar.target = 0;
        layar.postInvalidate();
    }

    private double ukur(boolean upload) throws Exception {
        AtomicLong total = new AtomicLong();
        long mulai = SystemClock.elapsedRealtime();
        long batas = mulai + DURASI;
        long awal = layar.terpakai;
        Thread[] pekerja = new Thread[4];
        for (int i = 0; i < pekerja.length; i++) {
            pekerja[i] = new Thread(() -> {
                byte[] data = new byte[16384];
                try {
                    while (SystemClock.elapsedRealtime() < batas) {
                        if (upload) {
                            HttpURLConnection c = buka("__up");
                            c.setDoOutput(true);
                            c.setFixedLengthStreamingMode(data.length * 32);
                            try (OutputStream o = c.getOutputStream()) {
                                for (int k = 0; k < 32; k++) o.write(data);
                            }
                            habiskan(c);
                            total.addAndGet(data.length * 32);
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
            Thread.sleep(200);
            layar.target = mbps(total.get(), mulai);
            layar.terpakai = awal + total.get();
            (upload ? layar.grafikUp : layar.grafikDown).add((float) layar.target);
            layar.postInvalidate();
        }
        for (Thread t : pekerja) t.join();
        layar.terpakai = awal + total.get();
        if (total.get() == 0) throw new IOException("tidak ada data");
        layar.target = mbps(total.get(), mulai);
        return layar.target;
    }

    private static double mbps(long byteTotal, long mulai) {
        return byteTotal * 8.0 / Math.max(1, SystemClock.elapsedRealtime() - mulai) / 1000.0;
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

    class Layar extends View {
        volatile double target;
        volatile long terpakai;
        volatile String status = "SIAP", ping = "--", jitter = "--", down = "--", up = "--";
        volatile String server = "CLOUDFLARE", jaringan = "", nilaiKoneksi = "BELUM DITES", riwayat = "";
        volatile boolean jalan;
        final List<Float> grafikDown = new CopyOnWriteArrayList<>();
        final List<Float> grafikUp = new CopyOnWriteArrayList<>();
        private double tampil;
        private float skala = 1, geserX, geserY;
        private final double[] ANGKA = {0, 5, 10, 25, 50, 100, 250, 500, 1000};
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Layar(Context c) { super(c); }

        @Override
        protected void onDraw(Canvas c) {
            skala = Math.min(getWidth() / 340f, getHeight() / 750f);
            geserX = (getWidth() - 340 * skala) / 2;
            geserY = (getHeight() - 750 * skala) / 2;
            c.translate(geserX, geserY);
            c.scale(skala, skala);
            tampil += (target - tampil) * 0.12;

            bentuk(c, KUNING, true, 20, 12, 320, 12, 320, 42, 308, 54, 20, 54);
            teks(c, "HYPERPING", 170, 42, 25, HITAM);
            teks(c, "SERVER: " + server, 170, 70, 11, CYAN);
            bentuk(c, HIJAU, false, 112, 78, 228, 78, 228, 98, 112, 98);
            teks(c, "● " + jaringan, 170, 92, 11, HIJAU);
            c.translate(0, 40);

            float posisi = 8;
            for (int i = 0; i < 8; i++) {
                if (tampil <= ANGKA[i + 1]) {
                    posisi = i + (float) ((tampil - ANGKA[i]) / (ANGKA[i + 1] - ANGKA[i]));
                    break;
                }
            }
            float sudut = 135 + posisi * 33.75f;
            RectF busur = new RectF(67, 67, 273, 273);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(9);
            p.setColor(0xFF24243A);
            c.drawArc(busur, 135, 270, false, p);
            p.setColor(PINK);
            c.drawArc(busur, 135, sudut - 135, false, p);
            for (int i = 0; i <= 8; i++) {
                double a = Math.toRadians(135 + i * 33.75);
                float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
                garis(c, 170 + cos * 90, 170 + sin * 90, 170 + cos * 97, 170 + sin * 97, CYAN, 2);
                teks(c, String.valueOf((int) ANGKA[i]), 170 + cos * 76, 174 + sin * 76, 11, Color.WHITE);
            }
            c.save();
            c.rotate(sudut, 170, 170);
            bentuk(c, KUNING, true, 170, 165, 234, 170, 170, 175);
            c.restore();
            p.setStyle(Paint.Style.FILL);
            p.setColor(KUNING);
            c.drawCircle(170, 170, 9, p);
            teks(c, status, 170, 215, 11, CYAN);
            teks(c, format(tampil), 170, 245, 30, Color.WHITE);
            teks(c, "MBPS", 170, 261, 11, KUNING);

            String[] nama = {"PING ms", "JITTER ms", "↓ DOWN", "↑ UP"};
            String[] nilai = {ping, jitter, down, up};
            int[] warna = {KUNING, HIJAU, CYAN, PINK};
            for (int i = 0; i < 4; i++) {
                float x = 12 + i * 81;
                float[] t = {x, 270, x + 73, 270, x + 73, 318, x + 65, 326, x, 326};
                bentuk(c, KOTAK, true, t);
                bentuk(c, warna[i], false, t);
                teks(c, nama[i], x + 36, 288, 10, warna[i]);
                teks(c, nilai[i], x + 36, 314, 16, Color.WHITE);
            }

            bentuk(c, KOTAK, true, 14, 336, 326, 336, 326, 362, 14, 362);
            teks(c, "KUOTA TERPAKAI: ± " + Math.round(terpakai / 1e6) + " MB", 170, 354, 12, KUNING);
            c.translate(0, 30);

            bentuk(c, HIJAU, false, 14, 338, 326, 338, 326, 372, 14, 372);
            teks(c, nilaiKoneksi, 170, 360, 13, HIJAU);

            teks(c, "// GRAFIK LANGSUNG", 74, 394, 11, CYAN);
            bentuk(c, KOTAK, true, 14, 402, 326, 402, 326, 474, 14, 474);
            float puncak = 1;
            for (float v : grafikDown) puncak = Math.max(puncak, v);
            for (float v : grafikUp) puncak = Math.max(puncak, v);
            grafik(c, grafikDown, 18, puncak, CYAN);
            grafik(c, grafikUp, 172, puncak, PINK);

            teks(c, "// RIWAYAT TES", 62, 496, 11, KUNING);
            String[] baris = riwayat.split("\n");
            for (int i = 0; i < 3; i++) {
                float y = 504 + i * 30;
                bentuk(c, KOTAK, true, 14, y, 326, y, 326, y + 26, 14, y + 26);
                if (i < baris.length) teks(c, baris[i], 170, y + 17, 10, Color.WHITE);
            }

            bentuk(c, jalan ? 0xFF55552A : KUNING, true, 54, 620, 286, 620, 286, 656, 272, 670, 54, 670);
            teks(c, jalan ? "MENGUKUR..." : "▶ MULAI TES", 170, 651, 17, HITAM);

            if (jalan || Math.abs(target - tampil) > 0.05) postInvalidateOnAnimation();
        }

        private void grafik(Canvas c, List<Float> data, float x, float puncak, int warna) {
            float lebar = 150f / (DURASI / 200);
            for (int i = 1; i < data.size() && i < DURASI / 200; i++) {
                garis(c, x + (i - 1) * lebar, 468 - data.get(i - 1) / puncak * 58,
                        x + i * lebar, 468 - data.get(i) / puncak * 58, warna, 2.5f);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float x = (e.getX() - geserX) / skala, y = (e.getY() - geserY) / skala;
            if (e.getAction() == MotionEvent.ACTION_UP && !jalan
                    && x > 54 && x < 286 && y > 690 && y < 740) {
                jalan = true;
                ping = jitter = down = up = "--";
                terpakai = 0;
                nilaiKoneksi = "MENGUJI...";
                grafikDown.clear();
                grafikUp.clear();
                invalidate();
                new Thread(MainActivity.this::tes).start();
            }
            return true;
        }

        private void garis(Canvas c, float x1, float y1, float x2, float y2, int warna, float tebal) {
            p.setStyle(Paint.Style.STROKE);
            p.setColor(warna);
            p.setStrokeWidth(tebal);
            c.drawLine(x1, y1, x2, y2, p);
        }

        private void bentuk(Canvas c, int warna, boolean penuh, float... t) {
            Path path = new Path();
            path.moveTo(t[0], t[1]);
            for (int i = 2; i < t.length; i += 2) path.lineTo(t[i], t[i + 1]);
            path.close();
            p.setStyle(penuh ? Paint.Style.FILL : Paint.Style.STROKE);
            p.setStrokeWidth(1.5f);
            p.setColor(warna);
            c.drawPath(path, p);
        }

        private void teks(Canvas c, String s, float x, float y, float ukuran, int warna) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(warna);
            p.setTextSize(ukuran);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            c.drawText(s, x, y, p);
        }
    }
}
