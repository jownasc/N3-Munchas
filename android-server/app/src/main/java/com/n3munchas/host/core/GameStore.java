package com.n3munchas.host.core;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Fonte da verdade do jogo no servidor local.
 * Porta a mesma sanitização/protocolo de server/server.js, acrescentando persistência.
 */
public final class GameStore {
    public static final int MAX_PLAYERS = 8;
    public static final int MAX_LEVEL = 10;
    public static final int MAX_HISTORY = 50;
    public static final String ORDER = "level_forca";

    private static final String[] CORES = {
            "violeta", "ciano", "rosa", "lima", "magenta", "turquesa", "indigo", "perola"
    };

    // Mesmo catálogo de classes do frontend e de server/server.js.
    private static final String[][] CLASS_META = {
            {"guerreiro", "Guerreiro", "\u2694\uFE0F"},
            {"barbaro", "B\u00E1rbaro", "\uD83D\uDC09"},
            {"cavaleiro_sombrio", "Cav. Sombrio", "\uD83D\uDEE1\uFE0F"},
            {"mago", "Mago", "\uD83E\uDDD9"},
            {"clerigo", "Cl\u00E9rigo", "\u2728"},
            {"ladrao", "Ladr\u00E3o", "\uD83D\uDDE1\uFE0F"},
            {"arqueiro", "Arqueiro", "\uD83C\uDFF9"},
            {"necromante", "Necromante", "\uD83D\uDD2E"},
            {"engenheiro", "Engenheiro", "\u2699\uFE0F"},
            {"mercador", "Mercador", "\uD83D\uDC51"},
            {"fazendeiro", "Fazendeiro", "\uD83C\uDF3E"},
            {"pirata", "Pirata", "\u2620\uFE0F"},
            {"cientista", "Cientista", "\uD83E\uDDEA"},
            {"explorador", "Expl. Espacial", "\uD83D\uDE80"},
            {"ciborgue", "Ciborgue", "\uD83E\uDD16"},
    };

    private static final List<String> CLASS_IDS = new ArrayList<>();
    private static final Map<String, String> CLASS_GLYPHS = new LinkedHashMap<>();
    private static final Map<String, String> LEGACY_ICON_CLASS = new HashMap<>();
    private static final String[] DEFAULT_CLASSES = {
            "guerreiro", "mago", "ladrao", "arqueiro", "clerigo", "barbaro", "necromante", "cavaleiro_sombrio"
    };

    static {
        for (String[] meta : CLASS_META) {
            CLASS_IDS.add(meta[0]);
            CLASS_GLYPHS.put(meta[0], meta[2]);
            LEGACY_ICON_CLASS.put(glyphKey(meta[2]), meta[0]);
        }
        // Migração do antigo ícone de varinha (🪄) para Mago.
        LEGACY_ICON_CLASS.put("\uD83E\uDE84", "mago");
    }

    private static final Random RANDOM = new Random();

    private final StateStore store;
    private JSONObject state;

    public GameStore(StateStore store) {
        this.store = store;
        this.state = loadInitialState();
    }

    private JSONObject loadInitialState() {
        if (store != null) {
            try {
                String raw = store.load();
                if (raw != null && !raw.trim().isEmpty()) {
                    JSONObject parsed = new JSONObject(raw);
                    JSONObject sanitized = sanitizeStoredState(parsed);
                    if (sanitized != null) return sanitized;
                }
            } catch (Exception ignored) {
                // Estado corrompido: volta ao padrão.
            }
        }
        return createDefaultState();
    }

    private JSONObject sanitizeStoredState(JSONObject raw) {
        Object rawPlayers = raw.opt("players");
        if (!(rawPlayers instanceof JSONArray)) return null;
        JSONArray players = sanitizePlayers((JSONArray) rawPlayers);
        if (players == null) return null;
        int rodada = raw.has("rodada")
                ? clampInt(jsNumber(raw, "rodada"), 1, 9999, 1)
                : 1;
        JSONArray historico = new JSONArray();
        if (raw.has("historico") && raw.opt("historico") instanceof JSONArray) {
            JSONArray h = sanitizeHistory(raw.opt("historico"));
            if (h != null) historico = h;
        }
        try {
            JSONObject out = new JSONObject();
            out.put("players", players);
            out.put("order", ORDER);
            out.put("rodada", rodada);
            out.put("historico", historico);
            return out;
        } catch (JSONException e) {
            return null;
        }
    }

    public static JSONObject createDefaultState() {
        JSONObject out = new JSONObject();
        try {
            out.put("players", createDefaultPlayers());
            out.put("order", ORDER);
            out.put("rodada", 1);
            out.put("historico", new JSONArray());
        } catch (JSONException ignored) {
        }
        return out;
    }

    // Elenco fixo de 8 jogadores: os 4 primeiros começam habilitados e os demais desabilitados.
    public static JSONArray createDefaultPlayers() {
        int[][] base = {{3, 5}, {2, 4}, {1, 3}, {3, 2}, {0, 0}, {0, 0}, {0, 0}, {0, 0}};
        JSONArray players = new JSONArray();
        for (int i = 0; i < base.length; i++) {
            String classe = DEFAULT_CLASSES[i % DEFAULT_CLASSES.length];
            try {
                JSONObject p = new JSONObject();
                p.put("id", "p" + (i + 1));
                p.put("nome", "Jogador " + (i + 1));
                p.put("level", base[i][0]);
                p.put("forca", base[i][1]);
                p.put("classe", classe);
                p.put("icone", CLASS_GLYPHS.get(classe));
                p.put("sexo", "");
                p.put("cor", CORES[i]);
                p.put("ativo", i < 4);
                p.put("coroa", false);
                players.put(p);
            } catch (JSONException ignored) {
            }
        }
        return players;
    }

    /** JSON atual {players, order, rodada, historico}. */
    public synchronized String getStateJson() {
        return state.toString();
    }

    /** Mensagem de estado enviada pelo WebSocket: {type:"state", payload:...}. */
    public synchronized String getStateMessage() {
        try {
            return new JSONObject().put("type", "state").put("payload", new JSONObject(state.toString())).toString();
        } catch (JSONException e) {
            return "{\"type\":\"state\",\"payload\":{}}";
        }
    }

    /**
     * Aplica um payload de update vindo de um cliente.
     * Retorna true quando aceito (o servidor deve transmitir o novo estado a todos).
     */
    public synchronized boolean applyUpdate(JSONObject payload) {
        if (payload == null) return false;
        Object rawPlayers = payload.opt("players");
        if (!(rawPlayers instanceof JSONArray)) return false;
        JSONArray players = sanitizePlayers((JSONArray) rawPlayers);
        if (players == null) return false;

        int currentRodada = state.optInt("rodada", 1);
        int rodada = !payload.has("rodada")
                ? currentRodada
                : clampInt(jsNumber(payload, "rodada"), 1, 9999, currentRodada);

        JSONArray historico = state.optJSONArray("historico");
        if (historico == null) historico = new JSONArray();
        if (payload.has("historico")) {
            Object rawHist = payload.opt("historico");
            if (rawHist instanceof JSONArray) {
                JSONArray sanitized = sanitizeHistory(rawHist);
                if (sanitized != null) historico = sanitized;
            }
            // Igual ao servidor Node: historico presente mas inválido mantém o atual.
        }

        try {
            JSONObject next = new JSONObject();
            next.put("players", players);
            next.put("order", ORDER);
            next.put("rodada", rodada);
            next.put("historico", historico);
            state = next;
        } catch (JSONException e) {
            return false;
        }

        persist();
        return true;
    }

    /** Salva o estado atual no armazenamento configurado. */
    public synchronized void persist() {
        if (store == null) return;
        try {
            store.save(state.toString());
        } catch (Exception ignored) {
            // Falha de disco não deve derrubar a partida em andamento.
        }
    }

    public synchronized void resetToDefaults() {
        state = createDefaultState();
        persist();
    }

    // ---------- Sanitização (mesmas regras de server/server.js) ----------

    private static JSONObject sanitizePlayer(JSONObject raw, int index) {
        if (raw == null) return null;
        String id = nonEmptyId(raw, index);
        String nome = slice(nonNullString(raw, "nome").trim(), 24);
        if (nome.isEmpty()) nome = "Jogador " + (index + 1);
        String sexoFinal = sexoFromRaw(raw);
        String classe = classFromRaw(raw, index);
        String cor = corFromRaw(raw, index);
        int level = clampInt(jsNumber(raw, "level"), 0, MAX_LEVEL, 1);
        int forca = clampInt(jsNumber(raw, "forca"), 0, 99, 1);
        boolean ativo = !Boolean.FALSE.equals(raw.opt("ativo"));
        boolean coroa = Boolean.TRUE.equals(raw.opt("coroa")) || level >= MAX_LEVEL;
        try {
            JSONObject out = new JSONObject();
            out.put("id", id);
            out.put("nome", nome);
            out.put("level", level);
            out.put("forca", forca);
            out.put("classe", classe);
            out.put("icone", CLASS_GLYPHS.get(classe));
            out.put("sexo", sexoFinal);
            out.put("cor", cor);
            out.put("ativo", ativo);
            out.put("coroa", coroa);
            return out;
        } catch (JSONException e) {
            return null;
        }
    }

    /** Retorna null se rawPlayers não for um array (igual a Array.isArray no Node). */
    private static JSONArray sanitizePlayers(JSONArray rawPlayers) {
        if (rawPlayers == null) return null;
        Set<String> seen = new HashSet<>();
        JSONArray players = new JSONArray();
        for (int i = 0; i < rawPlayers.length() && players.length() < MAX_PLAYERS; i++) {
            Object item = rawPlayers.opt(i);
            if (!(item instanceof JSONObject)) continue;
            JSONObject player = sanitizePlayer((JSONObject) item, i);
            if (player == null) continue;
            String id = player.optString("id", "p" + (i + 1));
            if (seen.contains(id)) {
                try {
                    String unique;
                    do {
                        unique = "p_" + Long.toString(System.currentTimeMillis(), 36)
                                + "_" + players.length() + "_" + randomSuffix(4);
                    } while (seen.contains(unique));
                    player.put("id", unique);
                    id = unique;
                } catch (JSONException ignored) {
                }
            }
            seen.add(id);
            players.put(player);
        }
        return players;
    }

    private static String randomSuffix(int length) {
        String alphabet = "abcdefghijklmnopqrstuvwxyz0123456789";
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) sb.append(alphabet.charAt(RANDOM.nextInt(alphabet.length())));
        return sb.toString();
    }

    private static JSONObject sanitizeSnapshotPlayer(JSONObject raw, int index) {
        if (raw == null) return null;
        String sexoFinal = sexoFromRaw(raw);
        String classe = classFromRaw(raw, index);
        int level = clampInt(jsNumber(raw, "level"), 0, MAX_LEVEL, 0);
        int forca = clampInt(jsNumber(raw, "forca"), 0, 99, 0);
        try {
            JSONObject out = new JSONObject();
            out.put("id", nonEmptyId(raw, index));
            String nome = slice(nonNullString(raw, "nome").trim(), 24);
            if (nome.isEmpty()) nome = "Jogador " + (index + 1);
            out.put("nome", nome);
            out.put("classe", classe);
            out.put("icone", CLASS_GLYPHS.get(classe));
            out.put("sexo", sexoFinal);
            out.put("cor", corFromRaw(raw, index));
            out.put("level", level);
            out.put("forca", forca);
            out.put("total", level + forca);
            out.put("coroa", Boolean.TRUE.equals(raw.opt("coroa")));
            return out;
        } catch (JSONException e) {
            return null;
        }
    }

    private static JSONObject sanitizeSnapshot(JSONObject raw, int index) {
        if (raw == null) return null;
        try {
            JSONArray jogadores = new JSONArray();
            if (raw.opt("jogadores") instanceof JSONArray) {
                JSONArray rawJogadores = (JSONArray) raw.opt("jogadores");
                for (int i = 0; i < rawJogadores.length() && jogadores.length() < MAX_PLAYERS; i++) {
                    Object item = rawJogadores.opt(i);
                    if (!(item instanceof JSONObject)) continue;
                    JSONObject jogador = sanitizeSnapshotPlayer((JSONObject) item, jogadores.length());
                    if (jogador != null) jogadores.put(jogador);
                }
            }
            JSONArray vencedores = new JSONArray();
            if (raw.opt("vencedores") instanceof JSONArray) {
                JSONArray rawVencedores = (JSONArray) raw.opt("vencedores");
                for (int i = 0; i < rawVencedores.length() && vencedores.length() < MAX_PLAYERS; i++) {
                    Object item = rawVencedores.opt(i);
                    if (!(item instanceof JSONObject)) continue;
                    JSONObject v = sanitizeSnapshotPlayer((JSONObject) item, vencedores.length());
                    if (v == null) continue;
                    JSONObject slim = new JSONObject();
                    slim.put("id", v.opt("id"));
                    slim.put("nome", v.opt("nome"));
                    slim.put("classe", v.opt("classe"));
                    slim.put("icone", v.opt("icone"));
                    slim.put("sexo", v.opt("sexo"));
                    slim.put("cor", v.opt("cor"));
                    vencedores.put(slim);
                }
            }
            JSONObject out = new JSONObject();
            out.put("numero", clampInt(jsNumber(raw, "numero"), 1, 9999, index + 1));
            Object salvoEm = raw.opt("salvoEm");
            out.put("salvoEm", salvoEm instanceof String ? slice((String) salvoEm, 40) : "");
            out.put("vencedores", vencedores);
            out.put("jogadores", jogadores);
            return out;
        } catch (JSONException e) {
            return null;
        }
    }

    /** Retorna null se raw não for um array (o chamador mantém o histórico atual). */
    private static JSONArray sanitizeHistory(Object raw) {
        if (!(raw instanceof JSONArray)) return null;
        JSONArray arr = (JSONArray) raw;
        int total = arr.length();
        int start = Math.max(0, total - MAX_HISTORY);
        JSONArray out = new JSONArray();
        for (int i = start; i < total; i++) {
            Object item = arr.opt(i);
            if (!(item instanceof JSONObject)) continue;
            JSONObject snap = sanitizeSnapshot((JSONObject) item, i - start);
            if (snap != null) out.put(snap);
        }
        return out;
    }

    private static String classFromRaw(JSONObject raw, int index) {
        Object rawClass = raw.opt("classe");
        String rawClassStr = rawClass instanceof String ? ((String) rawClass).trim() : "";
        if (CLASS_IDS.contains(rawClassStr)) return rawClassStr;
        String legacy = LEGACY_ICON_CLASS.get(glyphKey(raw.opt("icone")));
        if (legacy != null) return legacy;
        return DEFAULT_CLASSES[index % DEFAULT_CLASSES.length];
    }

    private static String sexoFromRaw(JSONObject raw) {
        Object sexo = raw.opt("sexo");
        if ("f".equals(sexo) || "m".equals(sexo)) return (String) sexo;
        String key = glyphKey(raw.opt("icone"));
        if ("\u2640".equals(key)) return "f";
        if ("\u2642".equals(key)) return "m";
        return "";
    }

    private static String corFromRaw(JSONObject raw, int index) {
        Object cor = raw.opt("cor");
        if (cor instanceof String) {
            for (String c : CORES) if (c.equals(cor)) return c;
        }
        return CORES[index % CORES.length];
    }

    private static String nonEmptyId(JSONObject raw, int index) {
        Object idVal = raw.opt("id");
        if (!isNullish(idVal)) {
            String id = jsString(idVal).trim();
            if (!id.isEmpty()) return slice(id, 64);
        }
        return "p" + (index + 1);
    }

    private static String nonNullString(JSONObject raw, String key) {
        Object val = raw.opt(key);
        return isNullish(val) ? "" : jsString(val);
    }

    private static String glyphKey(Object value) {
        if (isNullish(value)) return "";
        return jsString(value).replace("\uFE0F", "").trim();
    }

    private static boolean isNullish(Object value) {
        return value == null || value == JSONObject.NULL;
    }

    private static String jsString(Object value) {
        if (value == null || value == JSONObject.NULL) return "";
        if (value instanceof String) return (String) value;
        if (value instanceof Boolean) return ((Boolean) value) ? "true" : "false";
        if (value instanceof Integer || value instanceof Long || value instanceof Short || value instanceof Byte) {
            return value.toString();
        }
        if (value instanceof Number) {
            double d = ((Number) value).doubleValue();
            if (!Double.isNaN(d) && !Double.isInfinite(d) && d == Math.rint(d) && Math.abs(d) < 1e15) {
                return Long.toString((long) d);
            }
            return Double.toString(d);
        }
        return value.toString();
    }

    private static String slice(String value, int maxCodeUnits) {
        if (value == null) return "";
        return value.length() <= maxCodeUnits ? value : value.substring(0, maxCodeUnits);
    }

    /** Converte como Number(value) do JavaScript (usado em clampInt). */
    private static double jsNumber(JSONObject raw, String key) {
        if (!raw.has(key)) return Double.NaN;
        return jsNumber(raw.opt(key));
    }

    private static double jsNumber(Object value) {
        if (value == null || value == JSONObject.NULL) return 0.0;
        if (value instanceof Number) return ((Number) value).doubleValue();
        if (value instanceof Boolean) return ((Boolean) value) ? 1.0 : 0.0;
        if (value instanceof String) {
            String s = ((String) value).trim();
            if (s.isEmpty()) return 0.0;
            try {
                return Double.parseDouble(s);
            } catch (NumberFormatException e) {
                return Double.NaN;
            }
        }
        return Double.NaN;
    }

    private static int clampInt(double n, int min, int max, int fallback) {
        if (Double.isNaN(n) || Double.isInfinite(n)) return fallback;
        if (n <= min) return min;
        if (n >= max) return max;
        long rounded = (long) Math.floor(n + 0.5); // Math.round do JS
        if (rounded < min) return min;
        if (rounded > max) return max;
        return (int) rounded;
    }

    public static String classGlyph(String classe) {
        String glyph = CLASS_GLYPHS.get(classe);
        return glyph != null ? glyph : CLASS_GLYPHS.get("guerreiro");
    }

    public static boolean isValidClass(String classe) {
        return CLASS_IDS.contains(classe);
    }

    public static String normalizeColorName(String value) {
        if (value == null) return null;
        String lower = value.toLowerCase(Locale.ROOT);
        for (String c : CORES) if (c.equals(lower)) return c;
        return null;
    }
}
