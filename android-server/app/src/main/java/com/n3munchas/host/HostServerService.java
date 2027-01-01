package com.n3munchas.host;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import com.n3munchas.host.core.EmbeddedServer;
import com.n3munchas.host.core.GameStore;

import java.net.BindException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Serviço em primeiro plano que mantém o servidor HTTP + WebSocket ativo mesmo
 * com o app em segundo plano ou a tela apagada.
 */
public class HostServerService extends Service {
    public static final int PORT = EmbeddedServer.DEFAULT_PORT;
    public static final String ACTION_START = "com.n3munchas.host.action.START";
    public static final String ACTION_STOP = "com.n3munchas.host.action.STOP";
    public static final String CHANNEL_ID = "n3_munchas_server";
    private static final int NOTIFICATION_ID = 3000;
    private static final String LOCK_TAG = "N3Munchas:Server";

    public interface Listener {
        void onHostStateChanged();
    }

    public class LocalBinder extends Binder {
        public HostServerService getService() {
            return HostServerService.this;
        }
    }

    private final LocalBinder binder = new LocalBinder();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Object lock = new Object();
    private final ExecutorService serverExecutor = Executors.newSingleThreadExecutor();

    private volatile Listener listener;
    private volatile boolean serverRunning;
    private volatile boolean starting;
    private volatile boolean wantRunning;
    private volatile boolean foreground;
    private volatile String lastError;
    private volatile int clients;
    private int generation;
    private EmbeddedServer server;
    private GameStore gameStore;

    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;

    @Override
    public void onCreate() {
        super.onCreate();
        ensureChannel();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    public void setListener(Listener listener) {
        this.listener = listener;
        notifyListener();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null && intent.getAction() != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            stopServerInternal();
            stopForegroundCompat();
            stopSelf();
            notifyListener();
            return START_NOT_STICKY;
        }

        synchronized (lock) {
            wantRunning = true;
        }
        startForegroundCompat(buildNotification(getString(R.string.notification_title),
                getString(serverRunning ? R.string.notification_active : R.string.notification_starting)));
        startServerInternal();
        return START_STICKY;
    }

    /** Chamado pela atividade ao tocar em "Parar servidor" (mantém o binder até a activity parar). */
    public void stopFromUi() {
        stopServerInternal();
        stopForegroundCompat();
        stopSelf();
        notifyListener();
    }

    public boolean isServerRunning() {
        return serverRunning;
    }

    public boolean isStarting() {
        return starting;
    }

    public String getLastError() {
        return lastError;
    }

    public int getClientCount() {
        return clients;
    }

    private void startServerInternal() {
        final int myGen;
        synchronized (lock) {
            if (starting || serverRunning || !wantRunning) return;
            starting = true;
            lastError = null;
            clients = 0;
            myGen = ++generation;
        }
        notifyListener();
        final Context appContext = getApplicationContext();
        serverExecutor.execute(() -> {
            EmbeddedServer created = null;
            try {
                if (gameStore == null) {
                    gameStore = new GameStore(new AndroidStateStore(appContext));
                }
                created = new EmbeddedServer(new AndroidAssetSource(appContext.getAssets()), gameStore, PORT,
                        count -> {
                            clients = count;
                            notifyListener();
                        });
                created.start();
                boolean keep;
                synchronized (lock) {
                    keep = myGen == generation && wantRunning;
                    if (keep) {
                        server = created;
                        serverRunning = true;
                        starting = false;
                        lastError = null;
                    }
                }
                if (!keep) {
                    created.stop();
                    return;
                }
                acquireLocks();
                updateNotification(getString(R.string.notification_title), getString(R.string.notification_active));
                notifyListener();
            } catch (Exception e) {
                if (created != null) {
                    try {
                        created.stop();
                    } catch (RuntimeException ignored) {
                    }
                }
                String message = friendlyError(e);
                boolean current;
                synchronized (lock) {
                    current = myGen == generation;
                    if (current) {
                        starting = false;
                        serverRunning = false;
                        server = null;
                        lastError = message;
                    }
                }
                if (current) {
                    releaseLocks();
                    updateNotification("N3 Munchas — servidor parado", message);
                    notifyListener();
                }
            }
        });
    }

    private void stopServerInternal() {
        EmbeddedServer toStop;
        synchronized (lock) {
            wantRunning = false;
            generation++;
            toStop = server;
            server = null;
            serverRunning = false;
            starting = false;
            clients = 0;
            lastError = null;
        }
        if (toStop != null) {
            try {
                toStop.stop();
            } catch (RuntimeException ignored) {
            }
        }
        releaseLocks();
    }

    private static String friendlyError(Exception e) {
        if (e instanceof BindException) {
            return "A porta 3000 já está em uso. Feche o outro servidor/app e tente novamente.";
        }
        String msg = e.getMessage();
        return "Falha ao iniciar o servidor" + (msg != null && !msg.isEmpty() ? ": " + msg : ".");
    }

    private void notifyListener() {
        final Listener current = listener;
        if (current == null) return;
        mainHandler.post(() -> {
            Listener l = listener;
            if (l != null) l.onHostStateChanged();
        });
    }

    private void acquireLocks() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, LOCK_TAG);
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null && !wakeLock.isHeld()) wakeLock.acquire();
        } catch (RuntimeException ignored) {
        }
        try {
            if (wifiLock == null) {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                if (wm != null) {
                    int mode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                            ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                            : WifiManager.WIFI_MODE_FULL_HIGH_PERF;
                    wifiLock = wm.createWifiLock(mode, LOCK_TAG);
                    wifiLock.setReferenceCounted(false);
                }
            }
            if (wifiLock != null && !wifiLock.isHeld()) wifiLock.acquire();
        } catch (RuntimeException ignored) {
        }
    }

    private void releaseLocks() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (RuntimeException ignored) {
        }
        try {
            if (wifiLock != null && wifiLock.isHeld()) wifiLock.release();
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    public void onDestroy() {
        synchronized (lock) {
            wantRunning = false;
            generation++;
        }
        stopServerInternal();
        stopForegroundCompat();
        serverExecutor.shutdownNow();
        listener = null;
        super.onDestroy();
    }

    // ---------- Notificação em primeiro plano ----------

    private void ensureChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                getString(R.string.notification_channel_name), NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(getString(R.string.notification_channel_desc));
        channel.setShowBadge(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(channel);
    }

    private Notification buildNotification(String title, String text) {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stopIntent = new Intent(this, HostServerService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_server)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(openPi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(R.drawable.ic_stat_server, getString(R.string.notification_stop), stopPi);
        return builder.build();
    }

    private void startForegroundCompat(Notification notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        foreground = true;
    }

    private void stopForegroundCompat() {
        if (!foreground) return;
        stopForeground(STOP_FOREGROUND_REMOVE);
        foreground = false;
    }

    private void updateNotification(String title, String text) {
        if (!foreground) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIFICATION_ID, buildNotification(title, text));
    }
}
