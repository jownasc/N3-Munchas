const express = require('express');
const http = require('http');
const os = require('os');
const path = require('path');
const WebSocket = require('ws');

const app = express();
const server = http.createServer(app);
const wss = new WebSocket.Server({ server });

const PORT = Number(process.env.PORT) || 3000;
const PUBLIC_DIR = path.join(__dirname, '..', 'public');
const MAX_PLAYERS = 8;
const MAX_LEVEL = 10;
const MAX_HISTORY = 50;
const ORDER = 'level_forca';
// Mesma paleta e catálogo de classes do frontend (public/index.html e public/sprites/sprites.json).
// `classe` é a fonte da verdade; `icone` é sempre derivado do glifo da classe.
const CORES = ['violeta', 'ciano', 'rosa', 'lima', 'magenta', 'turquesa', 'indigo', 'perola'];
const CLASS_META = [
  { id: 'guerreiro', nome: 'Guerreiro', glyph: '⚔️' },
  { id: 'barbaro', nome: 'Bárbaro', glyph: '🐉' },
  { id: 'cavaleiro_sombrio', nome: 'Cav. Sombrio', glyph: '🛡️' },
  { id: 'mago', nome: 'Mago', glyph: '🧙' },
  { id: 'clerigo', nome: 'Clérigo', glyph: '✨' },
  { id: 'ladrao', nome: 'Ladrão', glyph: '🗡️' },
  { id: 'arqueiro', nome: 'Arqueiro', glyph: '🏹' },
  { id: 'necromante', nome: 'Necromante', glyph: '🔮' },
  { id: 'engenheiro', nome: 'Engenheiro', glyph: '⚙️' },
  { id: 'mercador', nome: 'Mercador', glyph: '👑' },
  { id: 'fazendeiro', nome: 'Fazendeiro', glyph: '🌾' },
  { id: 'pirata', nome: 'Pirata', glyph: '☠️' },
  { id: 'cientista', nome: 'Cientista', glyph: '🧪' },
  { id: 'explorador', nome: 'Expl. Espacial', glyph: '🚀' },
  { id: 'ciborgue', nome: 'Ciborgue', glyph: '🤖' },
];
const CLASS_IDS = CLASS_META.map((c) => c.id);
const CLASS_GLYPHS = Object.fromEntries(CLASS_META.map((c) => [c.id, c.glyph]));
const DEFAULT_CLASSES = ['guerreiro', 'mago', 'ladrao', 'arqueiro', 'clerigo', 'barbaro', 'necromante', 'cavaleiro_sombrio'];

function glyphKey(value) { return String(value ?? '').replace(/\uFE0F/g, '').trim(); }
// Migração de estados antigos: o antigo ícone/emoji vira a classe correspondente.
const LEGACY_ICON_CLASS = { '🪄': 'mago' };
for (const c of CLASS_META) LEGACY_ICON_CLASS[glyphKey(c.glyph)] = c.id;

function classFromRaw(raw, index) {
  const rawClass = typeof raw.classe === 'string' ? raw.classe.trim() : '';
  if (CLASS_IDS.includes(rawClass)) return rawClass;
  const legacy = LEGACY_ICON_CLASS[glyphKey(raw.icone)];
  if (legacy) return legacy;
  return DEFAULT_CLASSES[index % DEFAULT_CLASSES.length];
}

function sexoFromRaw(raw) {
  if (raw.sexo === 'f' || raw.sexo === 'm') return raw.sexo;
  const key = glyphKey(raw.icone);
  if (key === '♀') return 'f';
  if (key === '♂') return 'm';
  return '';
}

// Elenco fixo de 8 jogadores: os 4 primeiros começam habilitados e os demais desabilitados.
function createDefaultPlayers() {
  const base = [
    [3, 5], [2, 4], [1, 3], [3, 2], [0, 0], [0, 0], [0, 0], [0, 0],
  ];
  return base.map(([level, forca], i) => {
    const classe = DEFAULT_CLASSES[i % DEFAULT_CLASSES.length];
    return {
      id: `p${i + 1}`,
      nome: `Jogador ${i + 1}`,
      level,
      forca,
      classe,
      icone: CLASS_GLYPHS[classe],
      sexo: '',
      cor: CORES[i],
      ativo: i < 4,
      coroa: false,
    };
  });
}

// Estado compartilhado em memória (fonte da verdade enquanto o servidor está de pé)
let state = {
  players: createDefaultPlayers(),
  order: ORDER,
  rodada: 1,
  historico: [],
};

function clampInt(value, min, max, fallback) {
  const n = Number(value);
  if (!Number.isFinite(n)) return fallback;
  return Math.min(max, Math.max(min, Math.round(n)));
}

function sanitizePlayer(raw, index) {
  if (!raw || typeof raw !== 'object') return null;
  const id = raw.id != null && String(raw.id).trim() ? String(raw.id).trim().slice(0, 64) : `p${index + 1}`;
  const nome = String(raw.nome ?? '').trim().slice(0, 24) || `Jogador ${index + 1}`;
  // Migração: ♀️/♂️ eram usados como ícone principal; agora o sexo é um selo extra.
  // `classe` é validada/migrada a partir do antigo ícone; `icone` é sempre o glifo da classe.
  const sexoFinal = sexoFromRaw(raw);
  const classe = classFromRaw(raw, index);
  const cor = CORES.includes(raw.cor) ? raw.cor : CORES[index % CORES.length];
  const level = clampInt(raw.level, 0, MAX_LEVEL, 1);
  return {
    id,
    nome,
    level,
    forca: clampInt(raw.forca, 0, 99, 1),
    classe,
    icone: CLASS_GLYPHS[classe],
    sexo: sexoFinal,
    cor,
    ativo: raw.ativo !== false,
    // Level 10 é a vitória da rodada: garante a coroa mesmo vindo de um cliente antigo
    coroa: raw.coroa === true || level >= MAX_LEVEL,
  };
}

function sanitizePlayers(rawPlayers) {
  if (!Array.isArray(rawPlayers)) return null;
  const seen = new Set();
  const players = [];
  for (let i = 0; i < rawPlayers.length && players.length < MAX_PLAYERS; i++) {
    const player = sanitizePlayer(rawPlayers[i], i);
    if (!player) continue;
    if (seen.has(player.id)) {
      player.id = `p_${Date.now().toString(36)}_${players.length}_${Math.random().toString(36).slice(2, 6)}`;
    }
    seen.add(player.id);
    players.push(player);
  }
  return players;
}

function sanitizeSnapshotPlayer(raw, index) {
  if (!raw || typeof raw !== 'object') return null;
  const sexoFinal = sexoFromRaw(raw);
  const classe = classFromRaw(raw, index);
  const level = clampInt(raw.level, 0, MAX_LEVEL, 0);
  const forca = clampInt(raw.forca, 0, 99, 0);
  return {
    id: raw.id != null && String(raw.id).trim() ? String(raw.id).trim().slice(0, 64) : `p${index + 1}`,
    nome: String(raw.nome ?? '').trim().slice(0, 24) || `Jogador ${index + 1}`,
    classe,
    icone: CLASS_GLYPHS[classe],
    sexo: sexoFinal,
    cor: CORES.includes(raw.cor) ? raw.cor : CORES[index % CORES.length],
    level,
    forca,
    total: level + forca,
    coroa: raw.coroa === true,
  };
}

function sanitizeSnapshot(raw, index) {
  if (!raw || typeof raw !== 'object') return null;
  const jogadores = [];
  const jogadoresRaw = Array.isArray(raw.jogadores) ? raw.jogadores : [];
  for (let i = 0; i < jogadoresRaw.length && jogadores.length < MAX_PLAYERS; i++) {
    const jogador = sanitizeSnapshotPlayer(jogadoresRaw[i], jogadores.length);
    if (jogador) jogadores.push(jogador);
  }
  const vencedores = [];
  const vencedoresRaw = Array.isArray(raw.vencedores) ? raw.vencedores : [];
  for (let i = 0; i < vencedoresRaw.length && vencedores.length < MAX_PLAYERS; i++) {
    const v = sanitizeSnapshotPlayer(vencedoresRaw[i], vencedores.length);
    if (v) vencedores.push({ id: v.id, nome: v.nome, classe: v.classe, icone: v.icone, sexo: v.sexo, cor: v.cor });
  }
  return {
    numero: clampInt(raw.numero, 1, 9999, index + 1),
    salvoEm: typeof raw.salvoEm === 'string' ? raw.salvoEm.slice(0, 40) : '',
    vencedores,
    jogadores,
  };
}

function sanitizeHistory(raw) {
  if (!Array.isArray(raw)) return null;
  const out = [];
  const recent = raw.slice(-MAX_HISTORY);
  for (let i = 0; i < recent.length; i++) {
    const snap = sanitizeSnapshot(recent[i], i);
    if (snap) out.push(snap);
  }
  return out;
}

function broadcastState() {
  const message = JSON.stringify({ type: 'state', payload: state });
  wss.clients.forEach((client) => {
    if (client.readyState === WebSocket.OPEN) client.send(message);
  });
}

wss.on('connection', (ws) => {
  console.log(`Cliente conectado (${wss.clients.size} online)`);
  ws.isAlive = true;

  // Envia o estado atual assim que o cliente conecta
  ws.send(JSON.stringify({ type: 'state', payload: state }));

  ws.on('pong', () => {
    ws.isAlive = true;
  });

  ws.on('message', (raw) => {
    let data;
    try {
      data = JSON.parse(raw.toString());
    } catch (err) {
      console.error('Mensagem inválida:', err.message);
      return;
    }

    if (!data || data.type !== 'update' || !data.payload || typeof data.payload !== 'object') return;

    const players = sanitizePlayers(data.payload.players);
    if (!players) return;

    const rodada = data.payload.rodada === undefined
      ? state.rodada
      : clampInt(data.payload.rodada, 1, 9999, state.rodada);
    let historico = state.historico;
    if (data.payload.historico !== undefined) {
      const sanitized = sanitizeHistory(data.payload.historico);
      if (sanitized) historico = sanitized;
    }

    state = { players, order: ORDER, rodada, historico };
    broadcastState();
  });

  ws.on('close', () => {
    console.log(`Cliente desconectado (${wss.clients.size} online)`);
  });

  ws.on('error', (err) => {
    console.error('Erro no WebSocket:', err.message);
  });
});

// Remove conexões mortas (celular saiu do Wi-Fi, tela bloqueada etc.)
const heartbeat = setInterval(() => {
  wss.clients.forEach((ws) => {
    if (ws.isAlive === false) return ws.terminate();
    ws.isAlive = false;
    return ws.ping();
  });
}, 30000);

wss.on('close', () => clearInterval(heartbeat));

// Serve o PWA estático (útil quando rodando local sem GitHub Pages)
app.disable('x-powered-by');
app.use(express.static(PUBLIC_DIR));

app.get('/health', (req, res) => {
  res.json({ ok: true, clients: wss.clients.size });
});

function lanAddresses() {
  const addresses = [];
  const interfaces = os.networkInterfaces();
  Object.values(interfaces).forEach((entries) => {
    (entries || []).forEach((entry) => {
      if (entry.family === 'IPv4' && !entry.internal) addresses.push(entry.address);
    });
  });
  return addresses;
}

server.on('error', (err) => {
  if (err.code === 'EADDRINUSE') {
    console.error(`A porta ${PORT} já está em uso. Encerre o outro processo ou rode com PORT=3001 npm start.`);
    process.exit(1);
  }
  throw err;
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`N3 Munchas server rodando em http://localhost:${PORT}`);
  const ips = lanAddresses();
  if (ips.length) {
    ips.forEach((ip) => console.log(`No celular (mesma rede Wi-Fi): http://${ip}:${PORT}`));
  } else {
    console.log('Nenhum IP de rede local encontrado. Acesse pelo notebook em http://localhost:' + PORT);
  }
});
