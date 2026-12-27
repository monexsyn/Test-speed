package com.contoh.speedtest;

import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import java.io.*;
import java.net.*;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

public class MainActivity extends Activity {
    private static final String SERVER = "https://speed.cloudflare.com/";
    private static final long DURASI = 10000;
    private static final int HITAM = 0xFF0A0A12, KUNING = 0xFFFCEE0A, CYAN = 0xFF00F0FF, PINK = 0xFFFF2A6D;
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
        f.addView(layar);
        setContentView(f);
    }

    private void tes() {
        try {
            atur("PING");
            long terbaik = Long.MAX_VALUE;
            for (int i = 0; i < 5; i++) {
                long mulai = SystemClock.elapsedRealtime();
                habiskan(buka("__down?bytes=0"));
                terbaik = Math.min(terbaik, SystemClock.elapsedRealtime() - mulai);
            }
            layar.ping = String.valueOf(terbaik);
            atur("DOWNLOAD");
            layar.down = format(ukur(false));
            atur("UPLOAD");
            layar.up = format(ukur(true));
            layar.status = "SELESAI";
        } catch (Exception e) {
            atur("GAGAL, CEK KONEKSI");
        }
        layar.jalan = false;
        layar.postInvalidate();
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
            layar.postInvalidate();
        }
        for (Thread t : pekerja) t.join();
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
        volatile String status = "SIAP", ping = "--", down = "--", up = "--";
        volatile boolean jalan;
        private double tampil;
        private float skala = 1, geserX, geserY;
        private final double[] ANGKA = {0, 5, 10, 25, 50, 100, 250, 500, 1000};
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Layar(Context c) { super(c); }

        @Override
        protected void onDraw(Canvas c) {
            skala = Math.min(getWidth() / 340f, getHeight() / 600f);
            geserX = (getWidth() - 340 * skala) / 2;
            geserY = (getHeight() - 600 * skala) / 2;
            c.translate(geserX, geserY);
            c.scale(skala, skala);
            tampil += (target - tampil) * 0.12;

            for (int y = 90; y <= 390; y += 40) garis(c, 0, y, 340, y, 0x1800F0FF, 1);
            for (int x = 20; x <= 320; x += 50) garis(c, x, 80, x, 390, 0x1800F0FF, 1);

            bentuk(c, KUNING, true, 20, 22, 320, 22, 320, 56, 306, 70, 20, 70);
            teks(c, "HYPERPING", 170, 55, 28, HITAM);
            teks(c, "> " + status + "_", 170, 100, 13, CYAN);

            float posisi = 8;
            for (int i = 0; i < 8; i++) {
                if (tampil <= ANGKA[i + 1]) {
                    posisi = i + (float) ((tampil - ANGKA[i]) / (ANGKA[i + 1] - ANGKA[i]));
                    break;
                }
            }
            float sudut = 135 + posisi * 33.75f;

            RectF busur = new RectF(40, 125, 300, 385);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(10);
            p.setColor(0xFF24243A);
            c.drawArc(busur, 135, 270, false, p);
            p.setColor(PINK);
            c.drawArc(busur, 135, sudut - 135, false, p);

            for (int i = 0; i <= 8; i++) {
                double a = Math.toRadians(135 + i * 33.75);
                float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
                garis(c, 170 + cos * 114, 255 + sin * 114, 170 + cos * 124, 255 + sin * 124, CYAN, 3);
                teks(c, String.valueOf((int) ANGKA[i]), 170 + cos * 98, 260 + sin * 98, 13, Color.WHITE);
            }

            c.save();
            c.rotate(sudut, 170, 255);
            bentuk(c, KUNING, true, 170, 249, 254, 255, 170, 261);
            c.restore();
            p.setStyle(Paint.Style.FILL);
            p.setColor(KUNING);
            c.drawCircle(170, 255, 12, p);
            p.setColor(HITAM);
            c.drawCircle(170, 255, 7, p);

            teks(c, format(tampil), 170, 345, 40, Color.WHITE);
            teks(c, "MBPS", 170, 368, 13, KUNING);

            String[] nama = {"PING ms", "↓ DOWN", "↑ UP"};
            String[] nilai = {ping, down, up};
            int[] warna = {KUNING, CYAN, PINK};
            for (int i = 0; i < 3; i++) {
                float x = 14 + i * 107;
                float[] t = {x, 400, x + 98, 400, x + 98, 464, x + 86, 478, x, 478};
                bentuk(c, 0xFF14141F, true, t);
                bentuk(c, warna[i], false, t);
                teks(c, nama[i], x + 49, 424, 11, warna[i]);
                teks(c, nilai[i], x + 49, 456, 20, Color.WHITE);
            }

            bentuk(c, jalan ? 0xFF55552A : KUNING, true, 54, 515, 286, 515, 286, 557, 272, 571, 54, 571);
            teks(c, jalan ? "MENGUKUR..." : "▶ MULAI TES", 170, 549, 18, HITAM);

            if (jalan || Math.abs(target - tampil) > 0.05) postInvalidateOnAnimation();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float x = (e.getX() - geserX) / skala, y = (e.getY() - geserY) / skala;
            if (e.getAction() == MotionEvent.ACTION_UP && !jalan
                    && x > 54 && x < 286 && y > 515 && y < 571) {
                jalan = true;
                ping = down = up = "--";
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
            p.setStrokeWidth(2);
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
