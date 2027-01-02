package com.n3munchas.host;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Atualização pelo próprio app: consulta o latest.json publicado no GitHub Pages,
 * baixa o APK e entrega ao PackageInstaller (sem download manual pelo navegador).
 */
public final class AppUpdater {
    public static final String UPDATE_MANIFEST_URL =
            "https://jownasc.github.io/N3-Munchas/download/latest.json";
    public static final String ACTION_INSTALL_STATUS = "com.n3munchas.host.INSTALL_STATUS";

    public interface Listener {
        void onChecking(boolean manual);

        void onUpToDate(String currentVersionName);

        void onUpdateAvailable(Info info);

        void onCheckFailed(String message, boolean manual);

        void onDownloadProgress(int percent, long downloaded, long total);

        /** Download concluído e sessão entregue ao Android; o instalador do sistema vai abrir. */
        void onInstallPrompt();

        /**
         * Resultado do PackageInstaller.
         * needsConfirmation=true quando o Android abriu a tela de confirmação de instalação.
         */
        void onInstallStatus(String message, boolean success, boolean needsConfirmation);
    }

    public static final class Info {
        public final long versionCode;
        public final String versionName;
        public final String apkUrl;
        public final String sha256;
        public final long size;
        public final String notes;

        Info(long versionCode, String versionName, String apkUrl, String sha256, long size, String notes) {
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.apkUrl = apkUrl;
            this.sha256 = sha256;
            this.size = size;
            this.notes = notes;
        }
    }

    private final Context context;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private volatile boolean checking;
    private volatile boolean downloading;
    private volatile boolean cancelled;
    private volatile Thread workerThread;
    private volatile HttpURLConnection activeConnection;
    private boolean receiverRegistered;

    public AppUpdater(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    public void registerReceiver() {
        if (receiverRegistered) return;
        IntentFilter filter = new IntentFilter(ACTION_INSTALL_STATUS);
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(installReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            context.registerReceiver(installReceiver, filter);
        }
        receiverRegistered = true;
    }

    public void unregisterReceiver() {
        if (!receiverRegistered) return;
        try {
            context.unregisterReceiver(installReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        receiverRegistered = false;
    }

    /** Interrompe um download em andamento (ex.: activity fechada). */
    public void cancel() {
        cancelled = true;
        HttpURLConnection conn = activeConnection;
        if (conn != null) {
            try {
                conn.disconnect();
            } catch (Exception ignored) {
            }
        }
        Thread t = workerThread;
        if (t != null) t.interrupt();
    }

    public static String installedVersionName(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return info.versionName == null ? "?" : info.versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    public static long installedVersionCode(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            if (Build.VERSION.SDK_INT >= 28) return info.getLongVersionCode();
            return info.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    public boolean isDownloading() {
        return downloading;
    }

    public void checkForUpdate(final boolean manual) {
        if (checking || downloading) return;
        checking = true;
        post(new Runnable() {
            @Override
            public void run() {
                listener.onChecking(manual);
            }
        });

        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final long installedCode = installedVersionCode(context);
                    final String installedName = installedVersionName(context);
                    final Info info = fetchLatestInfo();
                    if (info.versionCode <= installedCode) {
                        post(new Runnable() {
                            @Override
                            public void run() {
                                listener.onUpToDate(installedName);
                            }
                        });
                    } else {
                        post(new Runnable() {
                            @Override
                            public void run() {
                                listener.onUpdateAvailable(info);
                            }
                        });
                    }
                } catch (final Exception e) {
                    post(new Runnable() {
                        @Override
                        public void run() {
                            listener.onCheckFailed(friendlyError(e), manual);
                        }
                    });
                } finally {
                    checking = false;
                }
            }
        }, "n3-update-check");
        thread.setDaemon(true);
        thread.start();
    }

    private Info fetchLatestInfo() throws Exception {
        URL manifestUrl = new URL(UPDATE_MANIFEST_URL + "?_=" + System.currentTimeMillis());
        HttpURLConnection conn = (HttpURLConnection) manifestUrl.openConnection();
        try {
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setUseCaches(false);
            conn.setRequestProperty("Cache-Control", "no-cache");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "N3MunchasHost/" + installedVersionName(context));
            int code = conn.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + code);

            String body;
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                int total = 0;
                while ((n = in.read(buf)) != -1) {
                    total += n;
                    if (total > 128 * 1024) throw new IOException("Resposta grande demais");
                    out.write(buf, 0, n);
                }
                body = out.toString("UTF-8");
            }

            JSONObject obj = new JSONObject(body);
            long versionCode = obj.optLong("versionCode", 0);
            String versionName = obj.optString("versionName", "").trim();
            String apkUrlRaw = obj.optString("apkUrl", "").trim();
            String sha256 = obj.optString("sha256", "").trim().toLowerCase(Locale.US);
            long size = obj.optLong("size", 0);
            String notes = obj.optString("notes", "").trim();
            if (versionCode <= 0 || versionName.isEmpty() || apkUrlRaw.isEmpty()
                    || size <= 0 || !sha256.matches("[0-9a-f]{64}")) {
                throw new IOException("Manifesto de atualização inválido");
            }
            URL apkUrl = new URL(manifestUrl, apkUrlRaw);
            if (!"https".equalsIgnoreCase(apkUrl.getProtocol())) {
                throw new IOException("Atualização precisa usar HTTPS");
            }
            return new Info(versionCode, versionName, apkUrl.toString(), sha256, size, notes);
        } finally {
            conn.disconnect();
        }
    }

    public void downloadAndInstall(final Info info) {
        if (downloading || checking) return;
        downloading = true;
        cancelled = false;
        post(new Runnable() {
            @Override
            public void run() {
                listener.onDownloadProgress(0, 0, info.size);
            }
        });

        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                runDownload(info);
            }
        }, "n3-update-download");
        workerThread = thread;
        thread.setDaemon(true);
        thread.start();
    }

    private void runDownload(final Info info) {
        try {
            PackageInstaller installer = context.getPackageManager().getPackageInstaller();
            if (installer == null) throw new IOException("Instalador do Android indisponível");

            HttpURLConnection conn = (HttpURLConnection) new URL(info.apkUrl).openConnection();
            activeConnection = conn;
            try {
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setInstanceFollowRedirects(true);
                conn.setUseCaches(false);
                conn.setRequestProperty("Cache-Control", "no-cache");
                conn.setRequestProperty("User-Agent", "N3MunchasHost/" + installedVersionName(context));
                int code = conn.getResponseCode();
                if (code != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + code);

                long contentLength = conn.getContentLengthLong();
                long total = contentLength > 0 ? contentLength : info.size;
                if (total < 0) total = 0;
                final long finalTotal = total;

                PackageInstaller.SessionParams params =
                        new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                if (finalTotal > 0) params.setSize(finalTotal);
                final int sessionId = installer.createSession(params);
                boolean committed = false;
                try {
                    PackageInstaller.Session session = installer.openSession(sessionId);
                    try {
                        MessageDigest digest = MessageDigest.getInstance("SHA-256");
                        long downloaded = 0;
                        int lastPercent = -1;
                        try (InputStream in = new BufferedInputStream(conn.getInputStream());
                             OutputStream out = session.openWrite("base.apk", 0,
                                     finalTotal > 0 ? finalTotal : -1)) {
                            byte[] buf = new byte[16384];
                            int n;
                            while ((n = in.read(buf)) != -1) {
                                if (cancelled || Thread.currentThread().isInterrupted()) {
                                    throw new IOException("Download cancelado");
                                }
                                out.write(buf, 0, n);
                                digest.update(buf, 0, n);
                                downloaded += n;
                                if (finalTotal > 0) {
                                    int percent = (int) Math.min(100, downloaded * 100 / finalTotal);
                                    if (percent != lastPercent) {
                                        lastPercent = percent;
                                        final int pct = percent;
                                        final long done = downloaded;
                                        post(new Runnable() {
                                            @Override
                                            public void run() {
                                                listener.onDownloadProgress(pct, done, finalTotal);
                                            }
                                        });
                                    }
                                } else {
                                    final long done = downloaded;
                                    post(new Runnable() {
                                        @Override
                                        public void run() {
                                            listener.onDownloadProgress(-1, done, 0);
                                        }
                                    });
                                }
                            }
                            session.fsync(out);
                        }

                        if (cancelled || Thread.currentThread().isInterrupted()) {
                            throw new IOException("Download cancelado");
                        }
                        String actual = toHex(digest.digest());
                        if (!info.sha256.equals(actual)) {
                            throw new IOException("O APK baixado não confere com o hash de segurança");
                        }
                        if (info.size > 0 && downloaded != info.size) {
                            throw new IOException("Tamanho do APK diferente do publicado");
                        }

                        Intent statusIntent = new Intent(ACTION_INSTALL_STATUS)
                                .setPackage(context.getPackageName());
                        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                                | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                        PendingIntent pending = PendingIntent.getBroadcast(context, sessionId, statusIntent, flags);
                        session.commit(pending.getIntentSender());
                        committed = true;
                        post(new Runnable() {
                            @Override
                            public void run() {
                                listener.onInstallPrompt();
                            }
                        });
                    } finally {
                        try {
                            session.close();
                        } catch (Exception ignored) {
                        }
                    }
                } finally {
                    if (!committed) {
                        try {
                            installer.abandonSession(sessionId);
                        } catch (Exception ignored) {
                        }
                    }
                }
            } finally {
                if (activeConnection == conn) activeConnection = null;
                conn.disconnect();
            }
        } catch (final Exception e) {
            final boolean wasCancelled = cancelled;
            post(new Runnable() {
                @Override
                public void run() {
                    if (wasCancelled) {
                        listener.onInstallStatus("Atualização cancelada.", false, false);
                    } else {
                        listener.onInstallStatus("Falha ao baixar/instalar: " + friendlyError(e), false, false);
                    }
                }
            });
        } finally {
            downloading = false;
            workerThread = null;
        }
    }

    private final BroadcastReceiver installReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context ctx, Intent intent) {
            if (intent == null || !ACTION_INSTALL_STATUS.equals(intent.getAction())) return;
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            String detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);

            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = getConfirmIntent(intent);
                if (confirm == null) {
                    postInstallStatus("Não foi possível abrir a confirmação de instalação.", false, false);
                    return;
                }
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    context.startActivity(confirm);
                    postInstallStatus("Confirme a instalação na tela do Android.", false, true);
                } catch (Exception e) {
                    postInstallStatus("Não foi possível abrir a confirmação de instalação.", false, false);
                }
                return;
            }

            if (status == PackageInstaller.STATUS_SUCCESS) {
                postInstallStatus("Atualização instalada. O app será reiniciado.", true, false);
                return;
            }

            String reason;
            if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
                reason = "instalação cancelada";
            } else if (status == PackageInstaller.STATUS_FAILURE_BLOCKED) {
                reason = "instalação bloqueada (permita instalar apps desconhecidos para o N3 Munchas)";
            } else if (status == PackageInstaller.STATUS_FAILURE_CONFLICT) {
                reason = "conflito com a versão instalada";
            } else if (status == PackageInstaller.STATUS_FAILURE_STORAGE) {
                reason = "sem espaço suficiente";
            } else if (status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE) {
                reason = "atualização incompatível com este aparelho";
            } else if (status == PackageInstaller.STATUS_FAILURE_INVALID) {
                reason = "APK inválido";
            } else if (status == PackageInstaller.STATUS_FAILURE_TIMEOUT) {
                reason = "tempo esgotado";
            } else {
                reason = detail != null && !detail.trim().isEmpty() ? detail.trim() : ("código " + status);
            }
            postInstallStatus("Instalação não concluída: " + reason + ".", false, false);
        }
    };

    @SuppressWarnings("deprecation")
    private static Intent getConfirmIntent(Intent intent) {
        if (Build.VERSION.SDK_INT >= 33) {
            return intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
        }
        return intent.getParcelableExtra(Intent.EXTRA_INTENT);
    }

    private void postInstallStatus(final String message, final boolean success, final boolean needsConfirmation) {
        post(new Runnable() {
            @Override
            public void run() {
                listener.onInstallStatus(message, success, needsConfirmation);
            }
        });
    }

    private void post(Runnable runnable) {
        mainHandler.post(runnable);
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format(Locale.US, "%02x", b & 0xff));
        }
        return sb.toString();
    }

    private static String friendlyError(Exception e) {
        if (e instanceof UnknownHostException || e instanceof ConnectException) return "sem conexão com a internet";
        if (e instanceof SocketTimeoutException) return "tempo esgotado";
        String msg = e.getMessage();
        if (msg == null || msg.trim().isEmpty()) return "erro de rede";
        return msg.trim();
    }
}
