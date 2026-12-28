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
const ORDER = 'level_forca';
// Mesma paleta do frontend (public/index.html). Usada para validar e dar fallback à cor.
const CORES = ['violeta', 'ciano', 'rosa', 'lima', 'magenta', 'turquesa', 'indigo', 'perola'];

function createDefaultPlayers() {
  return [
    { id: 'p1', nome: 'Jogador 1', level: 3, forca: 5, icone: '⚔️', sexo: '', cor: 'violeta' },
    { id: 'p2', nome: 'Jogador 2', level: 2, forca: 4, icone: '🧙', sexo: '', cor: 'ciano' },
    { id: 'p3', nome: 'Jogador 3', level: 1, forca: 3, icone: '🗡️', sexo: '', cor: 'rosa' },
    { id: 'p4', nome: 'Jogador 4', level: 3, forca: 2, icone: '🔮', sexo: '', cor: 'lima' },
  ];
}

// Estado compartilhado em memória (fonte da verdade enquanto o servidor está de pé)
let state = {
  players: createDefaultPlayers(),
  order: ORDER,
};

function clampInt(value, min, max, fallback) {
  const n = Number(value);
  if (!Number.isFinite(n)) return fallback;
  return Math.min(max, Math.max(min, Math.round(n)));
}

const ICONES = ['⚔️', '🧙', '🗡️', '🔮', '🛡️', '🏹', '✨', '🐉', '👑', '🪄'];
const SEX_ICONS = { f: '♀️', m: '♂️' };

function sanitizePlayer(raw, index) {
  if (!raw || typeof raw !== 'object') return null;
  const id = raw.id != null && String(raw.id).trim() ? String(raw.id).trim().slice(0, 64) : `p${index + 1}`;
  const nome = String(raw.nome ?? '').trim().slice(0, 24) || `Jogador ${index + 1}`;
  const sexo = raw.sexo === 'f' || raw.sexo === 'm' ? raw.sexo : '';
  let icone = String(raw.icone ?? '').slice(0, 16) || '⚔️';
  // Migração: ♀️/♂️ eram usados como ícone principal; agora o sexo é um ícone extra
  let sexoFinal = sexo;
  if (icone === SEX_ICONS.f || icone === SEX_ICONS.m) {
    if (!sexoFinal) sexoFinal = icone === SEX_ICONS.f ? 'f' : 'm';
    icone = ICONES[index % ICONES.length];
  }
  const cor = CORES.includes(raw.cor) ? raw.cor : CORES[index % CORES.length];
  return {
    id,
    nome,
    level: clampInt(raw.level, 0, 99, 1),
    forca: clampInt(raw.forca, 0, 99, 1),
    icone,
    sexo: sexoFinal,
    cor,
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

    state = { players, order: ORDER };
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
