# N3 Munchas

Contador de **Level, Força e Total** para partidas de Munchkin, feito como PWA para celular, com sincronização em tempo real via servidor Node local.

## A ideia

Em mesas grandes (4 a 8 jogadores), anotar Level e Força no papel ou em apps genéricos gera confusão. O N3 Munchas resolve isso com:

- **Tela 1 — Grade:** visão geral de 4 ou 8 jogadores, cada card com Level, Força e Total em destaque.
- **Tela 2 — Foco:** botões gigantes de `−`/`+` para Level e Força do jogador ativo, Total em bloco único embaixo, e lista dos outros jogadores ordenada por `Level > Força` (para ver quem pode ajudar sem sair da tela).
- **Tela 3 — Ranking:** lista ordenada por Level e depois Força.

## Design e decisões de UX

- **Fundo escuro (`#0f1012`)** para economia de bateria e conforto em ambiente de mesa.
- **Cores:**
  - Level: gradiente de elevação **azul (`1–3`) → âmbar (`4–7`) → vermelho (`8+`)**; zero fica branco. Sem verde no gradiente.
  - Força: terracota suave (`#c98474`).
  - Total: verde-oliva suave (`#93b36e`).
  - Botões: `−` com contorno vermelho, `+` com contorno verde.
- **Sem KPIs, sem gráficos, sem excesso de cores** — foco em leitura à distância e toque rápido.
- **Tamanho real de tela:** `100dvh`, `viewport-fit=cover` e safe-area insets para iOS/Android.
- **Ícones:** 10 classes customizáveis (Guerreiro, Mago, Odalisca etc.) usando emojis como fallback; podem ser trocados por SVG/upload no futuro.

## Decisões técnicas

- **Frontend:** HTML/CSS/JS puro, PWA instalável, funciona offline via Service Worker.
- **Backend:** Node.js + Express + `ws` (WebSocket). Estado em memória, broadcast para todos os clientes conectados.
- **Hospedagem do frontend:** GitHub Pages (estático).
- **Sincronização:** os celulares abrem o PWA (GitHub Pages) e conectam no WebSocket do notebook na rede local (`ws://IP_DO_NOTE:3000`).
- **Fallback offline:** sem backend, o app continua funcionando localmente; quando reconecta, o estado é re-sincronizado.

## Como rodar localmente

```bash
cd server
npm install
npm start
```

O servidor sobe em `http://localhost:3000` (ou na porta definida em `PORT`), serve o PWA de `public/` e aceita WebSocket na mesma porta. Ao iniciar, imprime também os endereços para abrir no celular.

## Testar no celular

1. Notebook e celular na mesma rede Wi-Fi.
2. Descubra o IP local do notebook (`ipconfig` no Windows ou `ip addr` no Linux).
3. Abra `http://IP_LOCAL:3000` no navegador do celular.
4. Se não abrir, libere a porta 3000 no firewall do notebook.
5. O pontinho ao lado de "Jogadores" fica verde quando o WebSocket está conectado.

## Configurar o servidor no app

Toque na engrenagem (⚙) da Tela 1 para definir o endereço do servidor:

- **Servido pelo próprio notebook (`http://IP_LOCAL:3000`):** a conexão é automática, sem configuração.
- **GitHub Pages (HTTPS) ou outro host estático:** informe o endereço, por exemplo `192.168.0.10:3000` ou `wss://seu-tunel`.
- **Limitação de HTTPS:** navegadores bloqueiam `ws://` a partir de páginas `https://` (mixed content). Para sincronizar com o notebook a partir do Pages é preciso um túnel `wss://`; na prática, o caminho mais simples é cada celular abrir `http://IP_LOCAL:3000` diretamente.
- **Service Worker/offline:** só é registrado em `localhost` ou HTTPS. Em `http://IP_LOCAL:3000` o app funciona online com sincronização, porém sem cache offline nem instalação como PWA.

## Funcionalidades

- Grade com 4 ou 8 espaços (o modo 8 é ativado automaticamente ao passar de 4 jogadores).
- Ajuste de Level e Força com `−`/`+` (mínimo 0, máximo 99).
- Ranking e lista de "outros jogadores" ordenados por **Level DESC, Força DESC**.
- Edição de nome e ícone (10 opções) e remoção com confirmação na Tela 2.
- Estado salvo no `localStorage` como fallback offline; ao conectar, o estado do servidor é a fonte da verdade.
- Reconexão automática a cada 2 segundos e indicador de status (online/conectando/offline).

## Estrutura do projeto

```text
N3-Munchas/
├── server/
│   ├── package.json
│   └── server.js
├── public/
│   ├── index.html
│   ├── manifest.json
│   ├── sw.js
│   ├── .nojekyll
│   └── icons/
│       ├── icon-192.png
│       └── icon-512.png
├── README.md
├── AGENT_INSTRUCTIONS.md
└── .gitignore
```

## Publicar no GitHub Pages

1. Crie o repositório público `N3-Munchas` e faça push da branch `main`.
2. Em **Settings → Pages**, selecione **Deploy from a branch**: branch `main`, pasta `/public`.
3. O PWA ficará em `https://USUARIO.github.io/N3-Munchas/`.

## Protocolo WebSocket

- O servidor envia `{ "type": "state", "payload": { "players": [...], "order": "level_forca" } }` ao conectar e após cada atualização.
- O cliente envia `{ "type": "update", "payload": { "players": [...] } }`; o servidor valida (até 8 jogadores, Level/Força entre 0 e 99) e faz broadcast para todos.
- `GET /health` retorna `{ "ok": true, "clients": N }`.
