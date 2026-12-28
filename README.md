# N3 Munchas

Contador de **Level, Força e Total** para partidas de Munchkin, feito como PWA para celular, com sincronização em tempo real via servidor Node local.

## A ideia

Em mesas grandes (4 a 8 jogadores), anotar Level e Força no papel ou em apps genéricos gera confusão. O N3 Munchas resolve isso com:

- **Tela 1 — Grade:** visão geral de 4 ou 8 jogadores, cada card com Level, Força e Total em destaque.
- **Tela 2 — Foco:** botões gigantes de `−`/`+` para Level e Força do jogador ativo, Total em bloco único embaixo, e lista dos outros jogadores ordenada por `Level > Força` (para ver quem pode ajudar sem sair da tela).
- **Tela 3 — Ranking + configuração:** lista ordenada por Level e depois Força; toque em um jogador para configurar nome, sexo (♀️/♂️), cor base, ícone ou deletar. O botão “+ Jogador” também fica nessa tela.

## Design e decisões de UX

- **Fundo escuro (`#0f1012`)** para economia de bateria e conforto em ambiente de mesa.
- **Cores:**
  - Level: gradiente de elevação **azul (`1–3`) → âmbar (`4–7`) → vermelho (`8+`)**; zero fica branco. Sem verde no gradiente.
  - Força: terracota suave (`#c98474`).
  - Total: verde-oliva suave (`#93b36e`).
  - Botões: `−` com contorno vermelho, `+` com contorno verde.
  - **Cor do jogador (8 opções):** Violeta, Ciano, Rosa, Lima, Magenta, Turquesa, Índigo e Pérola — escolhidas para não competir com as cores semânticas do texto. A cor é aplicada em **tons suaves** (misturada ao fundo escuro): fundo tingido do card/linha, barra lateral e contorno das KPIs (grade, foco e ranking); os números continuam com as cores de Level/Força/Total. Jogadores novos recebem automaticamente a primeira cor e o primeiro ícone livres.
- **Sem KPIs, sem gráficos, sem excesso de cores** — foco em leitura à distância e toque rápido.
- **Tamanho real de tela:** `100dvh`, `viewport-fit=cover` e safe-area insets para iOS/Android.
- **Ícones e sexo:** 10 classes customizáveis (Guerreiro, Mago, Odalisca etc.) usando emojis como fallback; podem ser trocados por SVG/upload no futuro. O campo **Sexo** (Feminino/Masculino) é um **ícone extra**: ♀️/♂️ aparece ao lado do jogador na tela principal (e na Tela 2, lista de outros e ranking) sem substituir o ícone principal escolhido da lista; tocar no sexo já marcado desmarca.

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

Ordem de prioridade para escolher o servidor WebSocket:

1. **Endereço salvo pela engrenagem (⚙) neste aparelho** — sobrepõe tudo (útil para testes ou para forçar `wss://` manualmente). "Restaurar padrão" apaga esse ajuste.
2. **Mesma origem** — quando o app foi aberto pelo próprio servidor do notebook (`http://IP_LOCAL:3000`), conecta sozinho em `ws://IP_LOCAL:3000`, sem configuração.
3. **`wsUrl` de `public/server-config.json`** — usado pelo GitHub Pages (HTTPS) e por outros hosts estáticos, para todos os jogadores de uma vez.
4. **Nenhum dos anteriores** — o app funciona como **PWA local** (estado no `localStorage`), sem sincronização.

- **Limitação de HTTPS:** navegadores bloqueiam `ws://` a partir de páginas `https://` (mixed content). Por isso o campo do Pages precisa ser `wss://` (túnel); um `192.168.x.x:3000` só funciona se a página for aberta em `http://`.
- **Service Worker/offline:** só é registrado em `localhost` ou HTTPS. Em `http://IP_LOCAL:3000` o app funciona online com sincronização, porém sem cache offline nem instalação como PWA. O mesmo vale para manter a tela acesa (Screen Wake Lock): funciona no GitHub Pages/localhost, não em `http://IP_LOCAL:3000`.

## Usar o link do GitHub Pages com o servidor do notebook

O objetivo é ter **um único link** para os jogadores (`https://USUARIO.github.io/N3-Munchas/`):

- Notebook/túnel desligado → o Pages abre como **PWA local** (offline, estado no aparelho).
- Notebook + túnel ligados → o Pages lê `public/server-config.json`, conecta no `wss://` publicado e sincroniza. Se o servidor cair no meio do jogo, cada celular continua funcionando localmente e tenta reconectar a cada 2 s; ao conectar, o estado do servidor é a fonte da verdade.

Como configurar o túnel (uma vez):

1. Escolha um túnel que exponha a porta 3000 do notebook com TLS e WebSocket. Exemplos:
   - **Tailscale Funnel** (URL fixa, grátis): `tailscale funnel 3000` → use `wss://NOME_DA_MAQUINA.tailXXXX.ts.net`.
   - **Cloudflare Tunnel** (URL fixa com túnel nomeado + domínio próprio; ou quick tunnel com URL aleatória): `cloudflared tunnel --url http://localhost:3000` → copie a URL `https://xxxx.trycloudflare.com` e use `wss://xxxx.trycloudflare.com`. Em quick tunnel a URL muda a cada execução.
   - **ngrok** (domínio estático grátis na conta): `ngrok http 3000` → use `wss://seu-dominio.ngrok-free.app`.
2. Edite `public/server-config.json` e coloque a URL em `wsUrl`:
   ```json
   { "wsUrl": "wss://NOME_DO_TUNEL" }
   ```
3. Commit e push na `main`. O GitHub Pages republica em cerca de 1 minuto e todos os celulares passam a usar esse servidor ao abrir o link.
4. Para desligar o servidor remoto (e voltar a ser só PWA local no Pages), deixe `"wsUrl": ""` e faça push novamente.

Observações:

- `server-config.json` nunca é guardado no cache do Service Worker: a troca de endereço vale na próxima abertura do app com internet.
- Sem túnel, dá para sincronizar abrindo `http://IP_LOCAL:3000` em cada celular; o link do Pages continua servindo de PWA local/offline.
- Ao trocar a `public/` (HTML/CSS/JS), incremente a constante `CACHE` em `public/sw.js` (ex.: `n3-munchas-v4`) para que quem já tem o app instalado receba a atualização.

## Funcionalidades

- Grade com 4 ou 8 espaços (o modo 8 é ativado automaticamente ao passar de 4 jogadores).
- Ajuste de Level e Força com `−`/`+` (mínimo 0, máximo 99).
- Ranking e lista de "outros jogadores" ordenados por **Level DESC, Força DESC**.
- **Ranking como configuração de jogadores:** toque em uma linha do ranking para editar **Nome**, **Sexo** (ícone extra ♀️/♂️ exibido ao lado do jogador na tela principal), **Cor base** (8 cores), **Ícone** (10 classes) ou **Deletar** com confirmação. “+ Jogador” também adiciona direto pelo ranking.
- A mesma configuração completa também abre pelo lápis (✎) da Tela 2.
- Identificação à distância: cor do jogador em tons suaves no fundo do card/linha, na barra lateral e no contorno das KPIs, sem alterar as cores semânticas dos números.
- Estados antigos são migrados ao carregar: jogadores sem `cor`/`sexo` ganham cores distintas por posição; ícones ♀️/♂️ antigos viram sexo + ícone de classe.
- Estado salvo no `localStorage` como fallback offline; ao conectar, o estado do servidor é a fonte da verdade.
- Reconexão automática a cada 2 segundos e indicador de status (online/conectando/offline).
- Mantém a tela do celular acesa enquanto o app está visível (Screen Wake Lock; requer HTTPS ou localhost).
- No GitHub Pages, descobre o servidor publicado em `public/server-config.json` e, sem servidor, funciona como PWA local.

## Estrutura do projeto

```text
N3-Munchas/
├── .github/
│   └── workflows/
│       └── deploy-pages.yml
├── server/
│   ├── package.json
│   └── server.js
├── public/
│   ├── index.html
│   ├── manifest.json
│   ├── sw.js
│   ├── server-config.json
│   ├── .nojekyll
│   └── icons/
│       ├── icon-192.png
│       └── icon-512.png
├── README.md
├── AGENT_INSTRUCTIONS.md
└── .gitignore
```

## Publicar no GitHub Pages

O GitHub Pages só aceita `/` ou `/docs` como pasta ao publicar direto de uma branch. Por isso o deploy usa o workflow `.github/workflows/deploy-pages.yml`, que publica o conteúdo de `public/` como artefato do Pages a cada push na `main`.

1. Em **Settings → Pages → Build and deployment**, selecione **Source: GitHub Actions** (ou rode `gh api --method POST repos/USUARIO/N3-Munchas/pages -f build_type=workflow`).
2. Faça push na `main` (alterações em `public/` já disparam o workflow **Deploy GitHub Pages**).
3. O PWA fica em `https://USUARIO.github.io/N3-Munchas/` (neste repo: `https://jownasc.github.io/N3-Munchas/`).

## Protocolo WebSocket

- O servidor envia `{ "type": "state", "payload": { "players": [...], "order": "level_forca" } }` ao conectar e após cada atualização.
- **O cliente envia** `{ "type": "update", "payload": { "players": [...] } }`; o servidor valida (até 8 jogadores, Level/Força entre 0 e 99, `sexo` válido, `cor` da paleta ou fallback pela posição) e faz broadcast para todos.
- **Jogador:** `{ id, nome, level, forca, icone, sexo, cor }`, onde `sexo` é `"f"`, `"m"` ou `""` e `cor` é uma de `violeta`, `ciano`, `rosa`, `lima`, `magenta`, `turquesa`, `indigo`, `perola`.
- `GET /health` retorna `{ "ok": true, "clients": N }`.
