package com.tgproxy.lan;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.Html;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.EnumMap;
import java.util.Map;
import java.util.regex.Pattern;

public class MainActivity extends Activity {

    private static final Pattern HEX_SECRET = Pattern.compile("^[0-9a-fA-F]{16,}$");
    private static final int CONNECT_TIMEOUT_MS = 1500;

    private EditText etServer;
    private EditText etPort;
    private EditText etSecret;
    private TextView tvStatus;
    private TextView tvInstr;
    private LinearLayout warningCard;
    private ScrollView scroll;
    private Button btnToggle;
    private boolean instrExpanded = false;

    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences("tglan", MODE_PRIVATE);

        etServer = findViewById(R.id.et_server);
        etPort = findViewById(R.id.et_port);
        etSecret = findViewById(R.id.et_secret);
        tvStatus = findViewById(R.id.tv_status);
        tvInstr = findViewById(R.id.tv_instr);
        warningCard = findViewById(R.id.warning_card);
        btnToggle = findViewById(R.id.btn_toggle);
        scroll = (ScrollView) findViewById(R.id.scroll);

        // Restore saved values; on first run use build-time prefills
        // (empty in the public build, filled in a personal build).
        etServer.setText(restore("server", R.string.prefill_server));
        etPort.setText(restore("port", R.string.prefill_port));
        etSecret.setText(restore("secret", R.string.prefill_secret));

        tvInstr.setText(Html.fromHtml(getString(R.string.instr_html)));

        etServer.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { updateWarning(); }
        });
        updateWarning();

        findViewById(R.id.btn_check).setOnClickListener(v -> checkReachability());
        findViewById(R.id.btn_connect).setOnClickListener(v -> connectTelegram());
        findViewById(R.id.btn_qr).setOnClickListener(v -> showQr());
        findViewById(R.id.btn_copy).setOnClickListener(v -> copyLink());
        btnToggle.setOnClickListener(v -> toggleInstruction());
    }

    private String restore(String key, int prefillRes) {
        String v = prefs.getString(key, null);
        if (v == null || v.isEmpty()) {
            v = getString(prefillRes);
        }
        return v;
    }

    private void updateWarning() {
        String s = etServer.getText().toString().trim();
        boolean local = s.equals("127.0.0.1") || s.equalsIgnoreCase("localhost") || s.equals("::1");
        warningCard.setVisibility(local ? View.VISIBLE : View.GONE);
    }

    private boolean validateForCheck() {
        String host = etServer.getText().toString().trim();
        if (host.isEmpty()) {
            toast(R.string.toast_empty_server);
            return false;
        }
        if (parsePort() == -1) {
            toast(R.string.toast_bad_port);
            return false;
        }
        return true;
    }

    private boolean validateForConnect() {
        if (!validateForCheck()) {
            return false;
        }
        String secret = etSecret.getText().toString().trim();
        if (secret.isEmpty()) {
            toast(R.string.toast_empty_secret);
            return false;
        }
        if (!HEX_SECRET.matcher(secret).matches()) {
            toast(R.string.toast_bad_secret);
            return false;
        }
        return true;
    }

    private int parsePort() {
        try {
            int p = Integer.parseInt(etPort.getText().toString().trim());
            if (p >= 1 && p <= 65535) {
                return p;
            }
        } catch (NumberFormatException ignored) { }
        return -1;
    }

    private void checkReachability() {
        if (!validateForCheck()) {
            return;
        }
        final String host = etServer.getText().toString().trim();
        final int port = parsePort();

        tvStatus.setTextColor(Color.parseColor("#8E9BA8"));
        tvStatus.setText(R.string.status_checking);
        toast(R.string.toast_checking);

        new Thread(() -> {
            long t0 = SystemClock.elapsedRealtime();
            boolean ok = false;
            Socket s = null;
            try {
                s = new Socket();
                s.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
                ok = true;
            } catch (Exception ignored) {
            } finally {
                if (s != null) {
                    try { s.close(); } catch (Exception ignored) { }
                }
            }
            final long ms = SystemClock.elapsedRealtime() - t0;
            final boolean okFinal = ok;
            runOnUiThread(() -> {
                if (okFinal) {
                    tvStatus.setTextColor(Color.parseColor("#6AC579"));
                    tvStatus.setText(getString(R.string.status_ok_fmt, (int) ms));
                } else {
                    tvStatus.setTextColor(Color.parseColor("#E0605A"));
                    tvStatus.setText(R.string.status_fail);
                }
            });
        }).start();
    }

    private void connectTelegram() {
        if (!validateForConnect()) {
            return;
        }
        savePrefs();
        Uri link = buildLink("tg://proxy");
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, link));
            return;
        } catch (Exception ignored) { }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, buildLink("https://t.me/proxy")));
        } catch (Exception ignored) {
            toast(R.string.toast_no_telegram);
        }
    }

    private Uri buildLink(String scheme) {
        return Uri.parse(scheme).buildUpon()
                .appendQueryParameter("server", etServer.getText().toString().trim())
                .appendQueryParameter("port", String.valueOf(parsePort()))
                .appendQueryParameter("secret", etSecret.getText().toString().trim())
                .build();
    }

    private void showQr() {
        if (!validateForConnect()) {
            return;
        }
        savePrefs();
        try {
            Bitmap qr = makeQr(buildLink("tg://proxy").toString());
            View v = getLayoutInflater().inflate(R.layout.dialog_qr, null);
            ImageView iv = v.findViewById(R.id.iv_qr);
            iv.setImageBitmap(qr);
            new AlertDialog.Builder(this)
                    .setTitle(R.string.qr_dialog_title)
                    .setView(v)
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
        } catch (Exception e) {
            toast(R.string.status_fail);
        }
    }

    private Bitmap makeQr(String content) throws Exception {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.H);
        hints.put(EncodeHintType.MARGIN, 2);
        BitMatrix m = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 720, 720, hints);
        int w = m.getWidth();
        int h = m.getHeight();
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                px[y * w + x] = m.get(x, y) ? 0xFF000000 : 0xFFFFFFFF;
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
    }

    private void copyLink() {
        if (!validateForConnect()) {
            return;
        }
        savePrefs();
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("tg-proxy-link",
                    buildLink("tg://proxy").toString()));
            toast(R.string.toast_copied);
        }
    }

    private void toggleInstruction() {
        instrExpanded = !instrExpanded;
        tvInstr.setVisibility(instrExpanded ? View.VISIBLE : View.GONE);
        btnToggle.setText(instrExpanded ? R.string.btn_hide : R.string.btn_show);
        if (instrExpanded) {
            scroll.postDelayed(() -> scroll.smoothScrollTo(0, tvInstr.getTop()), 150);
        }
    }

    private void savePrefs() {
        prefs.edit()
                .putString("server", etServer.getText().toString().trim())
                .putString("port", etPort.getText().toString().trim())
                .putString("secret", etSecret.getText().toString().trim())
                .apply();
    }

    @Override
    protected void onPause() {
        super.onPause();
        savePrefs();
    }

    private void toast(int resId) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show();
    }
}
