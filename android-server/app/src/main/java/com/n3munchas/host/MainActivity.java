package com.n3munchas.host;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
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
import android.view.WindowManager;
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
    private Button btnShare;
    private Button btnCopy;
    private Button btnWifi;
    private Button btnBattery;
    private Button btnToggleServer;
    private TextView txtUpdate;
    private Button btnUpdate;

    private AppUpdater updater;
    private AppUpdater.Info pendingUpdate;
    private boolean pendingInstallPermission;
    private HostServerService service;
    private boolean bound;
    private String currentGuestUrl;
    private String lastQrUrl;
    private Bitmap lastQrBitmap;
    private boolean networkRegistered;

    private final AppUpdater.Listener updaterListener = new AppUpdater.Listener() {
        @Override
        public void onChecking(boolean manual) {
            if (!canUpdateUi()) return;
            txtUpdate.setText(manual ? "Verificando atualização..." : "Buscando atualização...");
            setUpdateButton("Verificando...", false, false);
        }

        @Override
        public void onUpToDate(String currentVersionName) {
            if (!canUpdateUi()) return;
            pendingUpdate = null;
            txtUpdate.setText("Você está na versão mais recente (" + currentVersionName + ").");
            setUpdateButton("Verificar atualização", false, true);
        }

        @Override
        public void onUpdateAvailable(AppUpdater.Info info) {
            if (!canUpdateUi()) return;
            pendingUpdate = info;
            String extra = info.notes.isEmpty() ? "" : "\n" + info.notes;
            txtUpdate.setText("Nova versão " + info.versionName + " disponível (você tem "
                    + AppUpdater.installedVersionName(MainActivity.this)
                    + "). Baixe e instale pelo próprio app, sem baixar arquivo manualmente." + extra);
            setUpdateButton("Atualizar para " + info.versionName, true, true);
        }

        @Override
        public void onCheckFailed(String message, boolean manual) {
            if (!canUpdateUi()) return;
            if (manual) {
                txtUpdate.setText("Não foi possível verificar agora (" + message
                        + "). Confira a internet e toque em Verificar atualização.");
            } else {
                txtUpdate.setText("Versão " + AppUpdater.installedVersionName(MainActivity.this)
                        + " · verificação automática indisponível agora (" + message + ").");
            }
            setUpdateButton("Verificar atualização", false, true);
        }

        @Override
        public void onDownloadProgress(int percent, long downloaded, long total) {
            if (!canUpdateUi()) return;
            String progress;
            if (percent >= 0) {
                progress = percent + "%";
                if (total > 0) progress += " (" + formatMegabytes(total) + ")";
            } else {
                progress = formatMegabytes(downloaded);
            }
            txtUpdate.setText("Baixando atualização " + progress
                    + " pelo próprio app. Depois o Android só pede a confirmação de instalação.");
            setUpdateButton(percent >= 0 ? "Baixando... " + percent + "%" : "Baixando...", true, false);
        }

        @Override
        public void onInstallPrompt() {
            if (!canUpdateUi()) return;
            txtUpdate.setText("Download concluído e verificado. Abrindo a confirmação de instalação do Android...");
            setUpdateButton("Abrindo instalador...", true, false);
        }

        @Override
        public void onInstallStatus(String message, boolean success, boolean needsConfirmation) {
            if (!canUpdateUi()) return;
            txtUpdate.setText(message);
            if (success) {
                setUpdateButton("Atualização instalada", false, false);
            } else if (needsConfirmation) {
                setUpdateButton("Aguardando confirmação...", true, false);
            } else if (pendingUpdate != null) {
                setUpdateButton("Atualizar para " + pendingUpdate.versionName, true, true);
            } else {
                setUpdateButton("Verificar atualização", false, true);
            }
        }
    };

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
        btnShare = findViewById(R.id.btnShare);
        btnCopy = findViewById(R.id.btnCopy);
        btnWifi = findViewById(R.id.btnWifi);
        btnBattery = findViewById(R.id.btnBattery);
        btnToggleServer = findViewById(R.id.btnToggleServer);
        txtUpdate = findViewById(R.id.txtUpdate);
        btnUpdate = findViewById(R.id.btnUpdate);

        TextView versionFooter = findViewById(R.id.txtVersionFooter);
        versionFooter.setText("Versão " + AppUpdater.installedVersionName(this)
                + " · Funciona offline, sem serviços externos.");

        updater = new AppUpdater(this, updaterListener);
        updater.registerReceiver();

        btnOpenGame.setOnClickListener(v -> openGame());
        btnShare.setOnClickListener(v -> shareGuestLink());
        btnCopy.setOnClickListener(v -> copyGuestLink());
        btnWifi.setOnClickListener(v -> openWifiSettings());
        btnBattery.setOnClickListener(v -> requestBatteryExemption());
        btnToggleServer.setOnClickListener(v -> toggleServer());
        btnUpdate.setOnClickListener(v -> onUpdateButton());
        findViewById(R.id.qrWrap).setOnClickListener(v -> showQrFullscreen());

        // Facilita a leitura do QR por outro celular enquanto este painel está aberto.
        WindowManager.LayoutParams windowParams = getWindow().getAttributes();
        windowParams.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL;
        getWindow().setAttributes(windowParams);

        btnToggleServer.setEnabled(false);
        txtStatus.setText("Iniciando servidor...");
        requestNotificationPermission();

        if (savedInstanceState == null) {
            startHostService();
        }
        refreshNetwork();
        refreshBatteryUi();
        updater.checkForUpdate(false);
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
        if (pendingInstallPermission) {
            pendingInstallPermission = false;
            if (pendingUpdate != null && updater != null && !updater.isDownloading()) {
                if (canInstallPackages()) {
                    updater.downloadAndInstall(pendingUpdate);
                } else {
                    txtUpdate.setText("Permissão não concedida. Para atualizar, permita instalar apps desconhecidos para o N3 Munchas e toque no botão abaixo.");
                    setUpdateButton("Atualizar para " + pendingUpdate.versionName, true, true);
                }
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (updater != null) {
            updater.cancel();
            updater.unregisterReceiver();
        }
        super.onDestroy();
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
                    lastQrBitmap = qr;
                    imgQr.setImageBitmap(qr);
                    imgQr.setVisibility(View.VISIBLE);
                    txtQrPlaceholder.setVisibility(View.GONE);
                    lastQrUrl = url;
                } else {
                    lastQrBitmap = null;
                    imgQr.setImageBitmap(null);
                    imgQr.setVisibility(View.GONE);
                    txtQrPlaceholder.setVisibility(View.VISIBLE);
                    txtQrPlaceholder.setText("Não foi possível gerar o QR. Digite o endereço acima no navegador.");
                    lastQrUrl = null;
                }
            }
            btnShare.setEnabled(true);
            btnCopy.setEnabled(true);
            txtGuestNote.setText("Os convidados abrem o link no navegador, sem instalar nada. Toque no QR para ampliar ou compartilhe o link. O QR usa o IP real deste celular na Wi-Fi; evite rede de visitantes ou isolamento de clientes.");
        } else {
            currentGuestUrl = null;
            lastQrUrl = null;
            lastQrBitmap = null;
            txtGuestUrl.setText("http://IP_DO_ANFITRIAO:3000");
            imgQr.setImageBitmap(null);
            imgQr.setVisibility(View.GONE);
            txtQrPlaceholder.setVisibility(View.VISIBLE);
            txtQrPlaceholder.setText(info.wifi
                    ? "Wi-Fi conectada, mas sem IP local. Toque em Abrir Wi-Fi e reconecte a rede."
                    : "Conecte este celular a uma rede Wi-Fi para gerar o QR Code.");
            btnShare.setEnabled(false);
            btnCopy.setEnabled(false);
            txtGuestNote.setText("O Android não ativa o roteador Wi-Fi sozinho. Conecte o celular a uma rede Wi-Fi ou ative manualmente o roteador do aparelho e conecte os convidados.");
        }
    }

    private void showQrFullscreen() {
        if (currentGuestUrl == null || lastQrBitmap == null) return;
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        int size = Math.max(480, Math.round(Math.min(width, height) * 0.82f));
        Bitmap big = QrCodeUtils.generate(currentGuestUrl, size);
        if (big == null) big = lastQrBitmap;

        ImageView view = new ImageView(this);
        view.setImageBitmap(big);
        view.setBackgroundColor(Color.WHITE);
        int pad = dp(18);
        view.setPadding(pad, pad, pad, pad);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setContentDescription("QR Code ampliado para os convidados: " + currentGuestUrl);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .setPositiveButton("Fechar", null)
                .setNegativeButton("Copiar link", (d, which) -> copyGuestLink())
                .create();
        dialog.show();
        if (dialog.getWindow() != null) {
            WindowManager.LayoutParams lp = dialog.getWindow().getAttributes();
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL;
            dialog.getWindow().setAttributes(lp);
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.white);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void shareGuestLink() {
        if (currentGuestUrl == null) {
            Toast.makeText(this, "Conecte-se a uma Wi-Fi primeiro.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, "Entre na mesa do N3 Munchas: " + currentGuestUrl);
            startActivity(Intent.createChooser(send, "Compartilhar link da mesa"));
        } catch (Exception e) {
            copyGuestLink();
            Toast.makeText(this, "Link copiado para compartilhar.", Toast.LENGTH_SHORT).show();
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

    private boolean canUpdateUi() {
        return txtUpdate != null && btnUpdate != null && !isFinishing() && !isDestroyed();
    }

    private boolean canInstallPackages() {
        return getPackageManager().canRequestPackageInstalls();
    }

    private void onUpdateButton() {
        if (updater == null || updater.isDownloading()) return;
        AppUpdater.Info info = pendingUpdate;
        if (info == null) {
            updater.checkForUpdate(true);
            return;
        }
        if (!canInstallPackages()) {
            pendingInstallPermission = true;
            txtUpdate.setText("Permita instalar apps desconhecidos para o N3 Munchas. Ao voltar, o download começa automaticamente.");
            setUpdateButton("Abrindo permissão...", true, false);
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                pendingInstallPermission = false;
                txtUpdate.setText("Não foi possível abrir a permissão. Ative \"Instalar apps desconhecidos\" nas configurações do Android para o N3 Munchas e tente de novo.");
                setUpdateButton("Atualizar para " + info.versionName, true, true);
            }
            return;
        }
        updater.downloadAndInstall(info);
    }

    private void setUpdateButton(String label, boolean primary, boolean enabled) {
        if (btnUpdate == null) return;
        btnUpdate.setText(label);
        btnUpdate.setBackgroundResource(primary ? R.drawable.btn_primary : R.drawable.btn_ghost);
        btnUpdate.setTextColor(color(primary ? R.color.ink : R.color.text));
        btnUpdate.setEnabled(enabled);
        btnUpdate.setAlpha(enabled ? 1f : 0.68f);
    }

    private static String formatMegabytes(long bytes) {
        if (bytes <= 0) return "0 MB";
        return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private int color(int resId) {
        return getResources().getColor(resId, getTheme());
    }
}
