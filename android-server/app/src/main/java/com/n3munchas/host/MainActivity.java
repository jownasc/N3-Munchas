package com.n3munchas.host;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

/** Painel do anfitrião: status do servidor, QR Code/IP real da Wi-Fi e atalhos. */
public class MainActivity extends Activity {
    private static final int REQ_NOTIFICATIONS = 4101;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private TextView txtStatusDot;
    private TextView txtStatus;
    private TextView txtGuestUrl;
    private TextView txtQrPlaceholder;
    private TextView txtGuestNote;
    private TextView txtBattery;
    private ImageView imgQr;
    private Button btnOpenGame;
    private Button btnCopy;
    private Button btnWifi;
    private Button btnBattery;
    private Button btnToggleServer;

    private HostServerService service;
    private boolean bound;
    private String currentGuestUrl;
    private String lastQrUrl;
    private boolean networkRegistered;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            HostServerService.LocalBinder local = (HostServerService.LocalBinder) binder;
            service = local.getService();
            service.setListener(MainActivity.this::refreshServiceUi);
            refreshServiceUi();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            service = null;
            refreshServiceUi();
        }
    };

    private final ConnectivityManager.NetworkCallback networkCallback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(Network network) {
            refreshNetwork();
        }

        @Override
        public void onLost(Network network) {
            refreshNetwork();
        }

        @Override
        public void onCapabilitiesChanged(Network network, android.net.NetworkCapabilities caps) {
            refreshNetwork();
        }

        @Override
        public void onLinkPropertiesChanged(Network network, android.net.LinkProperties lp) {
            refreshNetwork();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        txtStatusDot = findViewById(R.id.txtStatusDot);
        txtStatus = findViewById(R.id.txtStatus);
        txtGuestUrl = findViewById(R.id.txtGuestUrl);
        txtQrPlaceholder = findViewById(R.id.txtQrPlaceholder);
        txtGuestNote = findViewById(R.id.txtGuestNote);
        txtBattery = findViewById(R.id.txtBattery);
        imgQr = findViewById(R.id.imgQr);
        btnOpenGame = findViewById(R.id.btnOpenGame);
        btnCopy = findViewById(R.id.btnCopy);
        btnWifi = findViewById(R.id.btnWifi);
        btnBattery = findViewById(R.id.btnBattery);
        btnToggleServer = findViewById(R.id.btnToggleServer);

        btnOpenGame.setOnClickListener(v -> openGame());
        btnCopy.setOnClickListener(v -> copyGuestLink());
        btnWifi.setOnClickListener(v -> openWifiSettings());
        btnBattery.setOnClickListener(v -> requestBatteryExemption());
        btnToggleServer.setOnClickListener(v -> toggleServer());

        btnToggleServer.setEnabled(false);
        txtStatus.setText("Iniciando servidor...");
        requestNotificationPermission();

        if (savedInstanceState == null) {
            startHostService();
        }
        refreshNetwork();
        refreshBatteryUi();
    }

    @Override
    protected void onStart() {
        super.onStart();
        Intent bind = new Intent(this, HostServerService.class);
        bound = bindService(bind, connection, Context.BIND_AUTO_CREATE);
        registerNetworkCallback();
        refreshNetwork();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshNetwork();
        refreshBatteryUi();
        refreshServiceUi();
    }

    @Override
    protected void onStop() {
        unregisterNetworkCallback();
        if (bound) {
            if (service != null) service.setListener(null);
            try {
                unbindService(connection);
            } catch (IllegalArgumentException ignored) {
            }
            bound = false;
            service = null;
        }
        super.onStop();
    }

    private void startHostService() {
        Intent intent = new Intent(this, HostServerService.class).setAction(HostServerService.ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
    }

    private void toggleServer() {
        HostServerService s = service;
        if (s == null) {
            startHostService();
            return;
        }
        if (s.isServerRunning() || s.isStarting()) {
            s.stopFromUi();
            mainHandler.postDelayed(this::refreshServiceUi, 60);
        } else {
            startHostService();
        }
    }

    private void openGame() {
        HostServerService s = service;
        if (s == null || !s.isServerRunning()) {
            Toast.makeText(this, "Aguarde o servidor iniciar.", Toast.LENGTH_SHORT).show();
            return;
        }
        startActivity(new Intent(this, GameActivity.class));
    }

    private void refreshServiceUi() {
        HostServerService s = service;
        boolean running = s != null && s.isServerRunning();
        boolean starting = s != null && s.isStarting();
        String error = s != null ? s.getLastError() : null;
        int clients = s != null ? s.getClientCount() : 0;

        if (running) {
            txtStatusDot.setTextColor(color(R.color.green));
            txtStatus.setText("Servidor ativo · " + clientsText(clients));
            btnToggleServer.setText("Parar servidor");
        } else if (starting) {
            txtStatusDot.setTextColor(color(R.color.gold));
            txtStatus.setText("Iniciando servidor...");
            btnToggleServer.setText("Parar servidor");
        } else if (error != null) {
            txtStatusDot.setTextColor(color(R.color.red));
            txtStatus.setText("Servidor parado · " + error);
            btnToggleServer.setText("Tentar novamente");
        } else {
            txtStatusDot.setTextColor(color(R.color.text_dim));
            txtStatus.setText(s == null ? "Conectando ao serviço..." : "Servidor parado");
            btnToggleServer.setText("Iniciar servidor");
        }
        btnToggleServer.setEnabled(s != null);
        btnOpenGame.setEnabled(running);
        btnOpenGame.setAlpha(running ? 1f : 0.55f);
    }

    private static String clientsText(int clients) {
        if (clients <= 0) return "nenhum convidado conectado";
        if (clients == 1) return "1 convidado conectado";
        return clients + " convidados conectados";
    }

    private void refreshNetwork() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(this::refreshNetwork);
            return;
        }
        if (isFinishing() || isDestroyed()) return;
        NetworkUtils.WifiInfo info = NetworkUtils.getWifiInfo(this);
        String ip = info.ipv4;
        if (ip != null && !ip.isEmpty()) {
            String url = "http://" + ip + ":" + HostServerService.PORT + "/";
            currentGuestUrl = url;
            txtGuestUrl.setText(url);
            if (!url.equals(lastQrUrl)) {
                Bitmap qr = QrCodeUtils.generate(url, 720);
                if (qr != null) {
                    imgQr.setImageBitmap(qr);
                    imgQr.setVisibility(View.VISIBLE);
                    txtQrPlaceholder.setVisibility(View.GONE);
                    lastQrUrl = url;
                } else {
                    imgQr.setImageBitmap(null);
                    imgQr.setVisibility(View.GONE);
                    txtQrPlaceholder.setVisibility(View.VISIBLE);
                    txtQrPlaceholder.setText("Não foi possível gerar o QR. Digite o endereço acima no navegador.");
                    lastQrUrl = null;
                }
            }
            btnCopy.setEnabled(true);
            txtGuestNote.setText("Os convidados abrem o link no navegador, sem instalar nada. O QR foi gerado com o IP real deste celular na Wi-Fi. Evite rede de visitantes ou isolamento de clientes.");
        } else {
            currentGuestUrl = null;
            lastQrUrl = null;
            txtGuestUrl.setText("http://IP_DO_ANFITRIAO:3000");
            imgQr.setImageBitmap(null);
            imgQr.setVisibility(View.GONE);
            txtQrPlaceholder.setVisibility(View.VISIBLE);
            txtQrPlaceholder.setText(info.wifi
                    ? "Wi-Fi conectada, mas sem IP local. Toque em Abrir Wi-Fi e reconecte a rede."
                    : "Conecte este celular a uma rede Wi-Fi para gerar o QR Code.");
            btnCopy.setEnabled(false);
            txtGuestNote.setText("O Android não ativa o roteador Wi-Fi sozinho. Conecte o celular a uma rede Wi-Fi ou ative manualmente o roteador do aparelho e conecte os convidados.");
        }
    }

    private void copyGuestLink() {
        if (currentGuestUrl == null) {
            Toast.makeText(this, "Conecte-se a uma Wi-Fi primeiro.", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("N3 Munchas", currentGuestUrl));
            Toast.makeText(this, "Link copiado.", Toast.LENGTH_SHORT).show();
        }
    }

    private void openWifiSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
            } catch (Exception e2) {
                Toast.makeText(this, "Abra as configurações de Wi-Fi do aparelho.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void refreshBatteryUi() {
        boolean ignoring = NetworkUtils.isIgnoringBatteryOptimizations(this);
        if (ignoring) {
            txtBattery.setText(R.string.battery_ignored_hint);
            btnBattery.setText("Bateria liberada");
            btnBattery.setAlpha(0.7f);
        } else {
            txtBattery.setText(R.string.battery_optimized_hint);
            btnBattery.setText("Liberar bateria");
            btnBattery.setAlpha(1f);
        }
    }

    private void requestBatteryExemption() {
        if (NetworkUtils.isIgnoringBatteryOptimizations(this)) {
            Toast.makeText(this, "A isenção de bateria já está ativa.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception e2) {
                Toast.makeText(this, "Abra as configurações de bateria do aparelho e escolha \"Sem restrições\" para o N3 Munchas.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
        }
    }

    private void registerNetworkCallback() {
        if (networkRegistered) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                cm.registerDefaultNetworkCallback(networkCallback);
                networkRegistered = true;
            }
        } catch (RuntimeException ignored) {
        }
    }

    private void unregisterNetworkCallback() {
        if (!networkRegistered) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) cm.unregisterNetworkCallback(networkCallback);
        } catch (RuntimeException ignored) {
        }
        networkRegistered = false;
    }

    private int color(int resId) {
        return getResources().getColor(resId, getTheme());
    }
}
