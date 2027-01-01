package com.n3munchas.host.core;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Servidor local em Java puro: arquivos estáticos da PWA, /health e WebSocket
 * (RFC 6455) com o mesmo protocolo de server/server.js.
 *
 * Não depende de Android para poder ser testado na JVM do desktop.
 */
public final class EmbeddedServer {
    public static final int DEFAULT_PORT = 3000;
    private static final String WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private static final int MAX_HEADER_LINE = 8192;
    private static final int MAX_HEADERS = 100;
    private static final int MAX_BODY = 1024 * 1024;
    private static final int MAX_WS_MESSAGE = 1024 * 1024;
    private static final int SOCKET_READ_TIMEOUT_MS = 30000;
    private static final long HEARTBEAT_MS = 30000;

    public interface Listener {
        void onClientsChanged(int clients);
        default void onServerError(String message) {
        }
    }

    private final AssetSource assets;
    private final GameStore game;
    private final int port;
    private final Listener listener;

    private final Object stateLock = new Object();
    private final Set<WsConn> wsClients = ConcurrentHashMap.newKeySet();
    private final Set<Socket> openSockets = ConcurrentHashMap.newKeySet();
    private final ExecutorService workers = Executors.newCachedThreadPool(daemonFactory("n3-http-"));
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(daemonFactory("n3-heartbeat-"));

    private volatile boolean running;
    private volatile ServerSocket serverSocket;
    private Thread acceptThread;

    public EmbeddedServer(AssetSource assets, GameStore game, int port, Listener listener) {
        this.assets = assets;
        this.game = game;
        this.port = port;
        this.listener = listener;
    }

    public void start() throws IOException {
        if (running) return;
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress("0.0.0.0", port), 50);
        serverSocket = ss;
        running = true;
        acceptThread = new Thread(() -> acceptLoop(ss), "n3-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
        heartbeat.scheduleAtFixedRate(this::heartbeatTick, HEARTBEAT_MS, HEARTBEAT_MS, TimeUnit.MILLISECONDS);
    }

    public void stop() {
        running = false;
        ServerSocket ss = serverSocket;
        serverSocket = null;
        if (ss != null) {
            try {
                ss.close();
            } catch (IOException ignored) {
            }
        }
        for (WsConn c : new ArrayList<>(wsClients)) {
            c.terminate();
        }
        for (Socket s : new ArrayList<>(openSockets)) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
        openSockets.clear();
        heartbeat.shutdownNow();
        workers.shutdownNow();
        Thread t = acceptThread;
        if (t != null && t != Thread.currentThread()) {
            try {
                t.join(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public boolean isRunning() {
        return running;
    }

    public int getClientCount() {
        return wsClients.size();
    }

    private void acceptLoop(ServerSocket ss) {
        while (running) {
            try {
                Socket socket = ss.accept();
                socket.setTcpNoDelay(true);
                openSockets.add(socket);
                workers.execute(() -> handleConnection(socket));
            } catch (IOException e) {
                if (running) {
                    // Erro transitório de accept não deve encerrar o servidor.
                } else {
                    break;
                }
            } catch (RuntimeException e) {
                if (!running) break;
            }
        }
    }

    private void handleConnection(Socket socket) {
        try (Socket s = socket) {
            s.setSoTimeout(SOCKET_READ_TIMEOUT_MS);
            InputStream in = new BufferedInputStream(s.getInputStream(), 8192);
            OutputStream out = new BufferedOutputStream(s.getOutputStream(), 8192);
            while (running && !s.isClosed()) {
                HttpRequest req;
                try {
                    req = readRequest(in);
                } catch (SocketTimeoutException e) {
                    break;
                } catch (BadRequest e) {
                    try {
                        writeSimpleResponse(out, 400, "Bad Request", "Bad request", false, false);
                    } catch (IOException ignored) {
                    }
                    break;
                }
                if (req == null) break;

                if (req.isWebSocketUpgrade()) {
                    if (!"GET".equals(req.method)) {
                        writeSimpleResponse(out, 405, "Method Not Allowed", "Method not allowed", false, false);
                        break;
                    }
                    if (!runWebSocketHandshake(s, in, out, req)) break;
                    return;
                }

                boolean keepAlive = wantsKeepAlive(req);
                handleHttp(req, out, keepAlive);
                if (!keepAlive) break;
            }
        } catch (IOException ignored) {
        } catch (RuntimeException ignored) {
        } finally {
            openSockets.remove(socket);
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    private boolean runWebSocketHandshake(Socket s, InputStream in, OutputStream out, HttpRequest req) throws IOException {
        String key = req.headers.get("sec-websocket-key");
        if (key == null || key.trim().isEmpty()) {
            writeSimpleResponse(out, 400, "Bad Request", "Missing Sec-WebSocket-Key", false, false);
            return false;
        }
        String accept;
        try {
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            byte[] digest = sha1.digest((key.trim() + WS_GUID).getBytes(StandardCharsets.ISO_8859_1));
            accept = Base64.getEncoder().encodeToString(digest);
        } catch (Exception e) {
            writeSimpleResponse(out, 500, "Internal Server Error", "Handshake error", false, false);
            return false;
        }
        String response = "HTTP/1.1 101 Switching Protocols\r\n"
                + "Upgrade: websocket\r\n"
                + "Connection: Upgrade\r\n"
                + "Sec-WebSocket-Accept: " + accept + "\r\n"
                + "\r\n";
        out.write(response.getBytes(StandardCharsets.ISO_8859_1));
        out.flush();
        try {
            s.setSoTimeout(0);
        } catch (IOException ignored) {
        }
        WsConn conn = new WsConn(s, in, out);
        synchronized (stateLock) {
            wsClients.add(conn);
            conn.sendText(game.getStateMessage());
        }
        notifyClientsChanged();
        try {
            conn.readLoop();
        } finally {
            closeWsClient(conn);
        }
        return true;
    }

    private void closeWsClient(WsConn conn) {
        conn.terminate();
        if (wsClients.remove(conn)) {
            notifyClientsChanged();
        }
    }

    private void notifyClientsChanged() {
        if (listener == null) return;
        try {
            listener.onClientsChanged(wsClients.size());
        } catch (RuntimeException ignored) {
        }
    }

    private void handleWebSocketText(WsConn conn, String text) {
        JSONObject data;
        try {
            data = new JSONObject(text);
        } catch (JSONException e) {
            return;
        }
        if (!"update".equals(data.opt("type"))) return;
        Object payload = data.opt("payload");
        if (!(payload instanceof JSONObject)) return;
        synchronized (stateLock) {
            if (game.applyUpdate((JSONObject) payload)) {
                broadcastStateLocked();
            }
        }
    }

    private void broadcastStateLocked() {
        String message = game.getStateMessage();
        for (WsConn c : wsClients) {
            c.sendText(message);
        }
    }

    private void heartbeatTick() {
        try {
            for (WsConn c : wsClients) {
                if (!c.alive) {
                    c.terminate();
                } else {
                    c.alive = false;
                    c.sendPing();
                }
            }
        } catch (RuntimeException ignored) {
        }
    }

    // ---------- HTTP ----------

    private void handleHttp(HttpRequest req, OutputStream out, boolean keepAlive) throws IOException {
        boolean headOnly = "HEAD".equals(req.method);
        if (!"GET".equals(req.method) && !headOnly) {
            writeSimpleResponse(out, 405, "Method Not Allowed", "Method not allowed", keepAlive, false);
            return;
        }

        String rawPath = req.path;
        int q = rawPath.indexOf('?');
        if (q >= 0) rawPath = rawPath.substring(0, q);
        int h = rawPath.indexOf('#');
        if (h >= 0) rawPath = rawPath.substring(0, h);
        if (!rawPath.startsWith("/")) {
            writeSimpleResponse(out, 400, "Bad Request", "Bad request", false, false);
            return;
        }
        String decoded = percentDecode(rawPath);
        if (decoded == null || decoded.indexOf('\0') >= 0 || decoded.indexOf('\\') >= 0) {
            writeSimpleResponse(out, 400, "Bad Request", "Bad request", false, false);
            return;
        }

        if ("/health".equals(decoded)) {
            byte[] body = ("{\"ok\":true,\"clients\":" + wsClients.size() + "}")
                    .getBytes(StandardCharsets.UTF_8);
            writeResponse(out, 200, "OK", "application/json; charset=utf-8", body, keepAlive, headOnly);
            return;
        }

        String rel = resolveAssetPath(decoded);
        if (rel == null) {
            writeSimpleResponse(out, 403, "Forbidden", "Forbidden", keepAlive, headOnly);
            return;
        }
        byte[] data = null;
        try {
            data = assets.read(rel);
        } catch (RuntimeException ignored) {
        }
        if (data == null) {
            writeSimpleResponse(out, 404, "Not Found", "Not found", keepAlive, headOnly);
            return;
        }
        writeResponse(out, 200, "OK", contentTypeFor(rel), data, keepAlive, headOnly);
    }

    /** Converte o caminho URL em caminho relativo seguro dentro de assets, ou null se inválido. */
    private static String resolveAssetPath(String decodedPath) {
        String path = decodedPath;
        while (path.startsWith("/")) path = path.substring(1);
        List<String> segments = new ArrayList<>();
        for (String part : path.split("/")) {
            if (part.isEmpty() || ".".equals(part)) continue;
            if ("..".equals(part)) return null;
            segments.add(part);
        }
        if (segments.isEmpty() || decodedPath.endsWith("/")) {
            segments.add("index.html");
        }
        return joinSegments(segments);
    }

    private static String joinSegments(List<String> segments) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < segments.size(); i++) {
            if (i > 0) sb.append('/');
            sb.append(segments.get(i));
        }
        return sb.toString();
    }

    private static String percentDecode(String value) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch == '%') {
                if (i + 2 >= value.length()) return null;
                int hi = Character.digit(value.charAt(i + 1), 16);
                int lo = Character.digit(value.charAt(i + 2), 16);
                if (hi < 0 || lo < 0) return null;
                bytes.write((hi << 4) | lo);
                i += 2;
            } else {
                byte[] utf8 = String.valueOf(ch).getBytes(StandardCharsets.UTF_8);
                bytes.write(utf8, 0, utf8.length);
            }
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String contentTypeFor(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        String ext = "";
        int dot = lower.lastIndexOf('.');
        if (dot >= 0) ext = lower.substring(dot + 1);
        switch (ext) {
            case "html":
            case "htm":
                return "text/html; charset=utf-8";
            case "js":
            case "mjs":
                return "text/javascript; charset=utf-8";
            case "css":
                return "text/css; charset=utf-8";
            case "json":
            case "webmanifest":
                return "application/json; charset=utf-8";
            case "svg":
                return "image/svg+xml";
            case "png":
                return "image/png";
            case "jpg":
            case "jpeg":
                return "image/jpeg";
            case "ico":
                return "image/x-icon";
            case "woff2":
                return "font/woff2";
            case "woff":
                return "font/woff";
            case "ttf":
                return "font/ttf";
            case "txt":
                return "text/plain; charset=utf-8";
            case "apk":
                return "application/vnd.android.package-archive";
            default:
                return "application/octet-stream";
        }
    }

    private static boolean wantsKeepAlive(HttpRequest req) {
        String connection = req.headers.get("connection");
        String conn = connection == null ? "" : connection.toLowerCase(Locale.ROOT);
        if ("HTTP/1.0".equalsIgnoreCase(req.version)) {
            return conn.contains("keep-alive");
        }
        return !conn.contains("close");
    }

    private static void writeSimpleResponse(OutputStream out, int status, String reason, String message,
                                            boolean keepAlive, boolean headOnly) throws IOException {
        byte[] body = message.getBytes(StandardCharsets.UTF_8);
        writeResponse(out, status, reason, "text/plain; charset=utf-8", body, keepAlive, headOnly);
    }

    private static void writeResponse(OutputStream out, int status, String reason, String contentType,
                                      byte[] body, boolean keepAlive, boolean headOnly) throws IOException {
        StringBuilder headers = new StringBuilder();
        headers.append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n");
        headers.append("Content-Type: ").append(contentType).append("\r\n");
        headers.append("Content-Length: ").append(body.length).append("\r\n");
        headers.append("Cache-Control: no-cache\r\n");
        headers.append("X-Content-Type-Options: nosniff\r\n");
        headers.append("Connection: ").append(keepAlive ? "keep-alive" : "close").append("\r\n");
        if (status == 405) headers.append("Allow: GET, HEAD\r\n");
        headers.append("\r\n");
        out.write(headers.toString().getBytes(StandardCharsets.ISO_8859_1));
        if (!headOnly && body.length > 0) out.write(body);
        out.flush();
    }

    private static HttpRequest readRequest(InputStream in) throws IOException, BadRequest {
        String line = null;
        int emptyLines = 0;
        while (line == null || (line.isEmpty() && emptyLines < 4)) {
            String read = readLine(in, MAX_HEADER_LINE);
            if (read == null) return null;
            if (read.isEmpty()) {
                emptyLines++;
                if (emptyLines >= 4) return null;
                continue;
            }
            line = read;
            if (!read.isEmpty()) break;
        }
        String[] parts = line.trim().split(" +");
        if (parts.length != 3) throw new BadRequest();
        HttpRequest req = new HttpRequest();
        req.method = parts[0];
        req.path = parts[1];
        req.version = parts[2];
        int headerCount = 0;
        while (true) {
            String headerLine = readLine(in, MAX_HEADER_LINE);
            if (headerLine == null) throw new BadRequest();
            if (headerLine.isEmpty()) break;
            if (++headerCount > MAX_HEADERS) throw new BadRequest();
            int colon = headerLine.indexOf(':');
            if (colon <= 0) throw new BadRequest();
            String name = headerLine.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = headerLine.substring(colon + 1).trim();
            String prev = req.headers.get(name);
            req.headers.put(name, prev == null ? value : prev + "," + value);
        }
        String contentLength = req.headers.get("content-length");
        if (contentLength != null) {
            long length;
            try {
                length = Long.parseLong(contentLength.trim());
            } catch (NumberFormatException e) {
                throw new BadRequest();
            }
            if (length < 0 || length > MAX_BODY) throw new BadRequest();
            long left = length;
            byte[] skip = new byte[4096];
            while (left > 0) {
                int n = in.read(skip, 0, (int) Math.min(skip.length, left));
                if (n < 0) throw new BadRequest();
                left -= n;
            }
        }
        return req;
    }

    /** Lê uma linha CRLF/LF; retorna null em EOF sem bytes. */
    private static String readLine(InputStream in, int maxLen) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream(128);
        int count = 0;
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') break;
            if (b == '\r') {
                in.mark(1);
                int next = in.read();
                if (next != '\n' && next != -1) in.reset();
                break;
            }
            if (++count > maxLen) throw new IOException("header line too long");
            buf.write(b);
        }
        if (b == -1 && buf.size() == 0) return null;
        return new String(buf.toByteArray(), StandardCharsets.UTF_8);
    }

    private static final class HttpRequest {
        String method;
        String path;
        String version;
        final Map<String, String> headers = new HashMap<>();

        boolean isWebSocketUpgrade() {
            String upgrade = headers.get("upgrade");
            String connection = headers.get("connection");
            return upgrade != null && "websocket".equalsIgnoreCase(upgrade.trim())
                    && connection != null && connection.toLowerCase(Locale.ROOT).contains("upgrade");
        }
    }

    private static final class BadRequest extends Exception {
    }

    // ---------- WebSocket (RFC 6455) ----------

    private final class WsConn {
        final Socket socket;
        final InputStream in;
        final OutputStream out;
        final Object sendLock = new Object();
        volatile boolean alive = true;
        volatile boolean open = true;

        WsConn(Socket socket, InputStream in, OutputStream out) {
            this.socket = socket;
            this.in = in;
            this.out = out;
        }

        void sendText(String text) {
            sendFrame(0x1, text.getBytes(StandardCharsets.UTF_8));
        }

        void sendPing() {
            sendFrame(0x9, new byte[0]);
        }

        void sendFrame(int opcode, byte[] payload) {
            synchronized (sendLock) {
                if (!open) return;
                try {
                    writeFrame(opcode, payload);
                } catch (IOException e) {
                    terminate();
                }
            }
        }

        private void writeFrame(int opcode, byte[] payload) throws IOException {
            byte[] header;
            int len = payload.length;
            if (len <= 125) {
                header = new byte[]{(byte) (0x80 | opcode), (byte) len};
            } else if (len <= 65535) {
                header = new byte[]{(byte) (0x80 | opcode), 126, (byte) ((len >> 8) & 0xFF), (byte) (len & 0xFF)};
            } else {
                header = new byte[10];
                header[0] = (byte) (0x80 | opcode);
                header[1] = 127;
                long l = len;
                for (int i = 0; i < 8; i++) {
                    header[9 - i] = (byte) (l & 0xFF);
                    l >>= 8;
                }
            }
            out.write(header);
            if (len > 0) out.write(payload);
            out.flush();
        }

        void readLoop() {
            ByteArrayOutputStream fragmented = null;
            try {
                while (open && running) {
                    int b0 = in.read();
                    if (b0 < 0) break;
                    int b1 = in.read();
                    if (b1 < 0) break;
                    boolean fin = (b0 & 0x80) != 0;
                    int opcode = b0 & 0x0F;
                    boolean masked = (b1 & 0x80) != 0;
                    long len = b1 & 0x7F;
                    if ((b0 & 0x70) != 0) {
                        sendClose(1002);
                        break;
                    }
                    if (len == 126) {
                        byte[] ext = readExact(2);
                        len = ((ext[0] & 0xFFL) << 8) | (ext[1] & 0xFFL);
                    } else if (len == 127) {
                        byte[] ext = readExact(8);
                        if ((ext[0] & 0x80) != 0) {
                            sendClose(1002);
                            break;
                        }
                        len = 0;
                        for (int i = 0; i < 8; i++) len = (len << 8) | (ext[i] & 0xFFL);
                    }
                    if (opcode >= 0x8 && (!fin || len > 125)) {
                        sendClose(1002);
                        break;
                    }
                    if (len > MAX_WS_MESSAGE) {
                        sendClose(1009);
                        break;
                    }
                    if (!masked) {
                        sendClose(1002);
                        break;
                    }
                    byte[] mask = readExact(4);
                    byte[] payload = len == 0 ? new byte[0] : readExact((int) len);
                    for (int i = 0; i < payload.length; i++) {
                        payload[i] = (byte) (payload[i] ^ mask[i % 4]);
                    }
                    alive = true;
                    switch (opcode) {
                        case 0x1:
                            if (fragmented != null) {
                                sendClose(1002);
                                return;
                            }
                            if (fin) {
                                handleWebSocketText(this, new String(payload, StandardCharsets.UTF_8));
                            } else {
                                fragmented = new ByteArrayOutputStream();
                                fragmented.write(payload);
                            }
                            break;
                        case 0x0:
                            if (fragmented == null) {
                                sendClose(1002);
                                return;
                            }
                            if (fragmented.size() + payload.length > MAX_WS_MESSAGE) {
                                sendClose(1009);
                                return;
                            }
                            fragmented.write(payload);
                            if (fin) {
                                byte[] full = fragmented.toByteArray();
                                fragmented = null;
                                handleWebSocketText(this, new String(full, StandardCharsets.UTF_8));
                            }
                            break;
                        case 0x2:
                            // Binário não é usado pelo protocolo do jogo; ignora.
                            fragmented = null;
                            break;
                        case 0x8:
                            synchronized (sendLock) {
                                try {
                                    if (open) writeFrame(0x8, payload.length > 125 ? new byte[0] : payload);
                                } catch (IOException ignored) {
                                }
                                open = false;
                            }
                            return;
                        case 0x9:
                            sendFrame(0xA, payload);
                            break;
                        case 0xA:
                            alive = true;
                            break;
                        default:
                            sendClose(1002);
                            return;
                    }
                }
            } catch (IOException ignored) {
            } finally {
                terminate();
            }
        }

        private byte[] readExact(int length) throws IOException {
            byte[] buf = new byte[length];
            int off = 0;
            while (off < length) {
                int n = in.read(buf, off, length - off);
                if (n < 0) throw new EOFException();
                off += n;
            }
            return buf;
        }

        void sendClose(int code) {
            byte[] payload = new byte[]{(byte) ((code >> 8) & 0xFF), (byte) (code & 0xFF)};
            sendFrame(0x8, payload);
        }

        void terminate() {
            open = false;
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static ThreadFactory daemonFactory(String prefix) {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread t = new Thread(runnable, prefix + counter.getAndIncrement());
            t.setDaemon(true);
            return t;
        };
    }
}
