# N3 Munchas

Contador de **Level, Força e Total** para partidas de Munchkin, feito como PWA para celular, com sincronização em tempo real via servidor Node local.

## A ideia

Em mesas grandes (4 a 8 jogadores), anotar Level e Força no papel ou em apps genéricos gera confusão. O N3 Munchas resolve isso com:

- **Tela 1 — Mesa:** visão geral dos jogadores habilitados (4 cartas ou 8 quando há mais de 4 habilitados), cada carta de papelão com Level, Força e Total em destaque; espaços vazios levam ao Ranking.
- **Tela 2 — Foco:** tabuleiro do jogador ativo com botões táteis de `−`/`+` para Level e Força, Total em faixa inferior, e placar dos outros jogadores habilitados ordenado por `Level > Força` (para ver quem pode ajudar sem sair da tela).
- **Tela 3 — Ranking + configuração:** lista dos jogadores habilitados ordenada por Level e depois Força, seção de desabilitados e histórico de rodadas salvas em fichas de papel. Toque em um jogador para configurar nome, sexo (♀️/♂️), cor base, ícone ou habilitar/desabilitar; o botão **ON/OFF** de cada linha também alterna a exibição. O elenco é fixo de 8 jogadores: não há “+ Jogador” nem exclusão.

## Design e decisões de UX

- **Mesa de madeira escura (`#16120e` / `#211a14` / `#2a2118`)** com cartas de papelão em relevo, fichas redondas de ícone, selos de sexo, ficha de papel envelhecido para histórico/modais e tipografia de jogo de tabuleiro: **Bree Serif** para nomes/números/títulos e **Nunito** para interface, servidas localmente em `public/fonts/` (`woff2`).
- **Cores:**
  - Level: gradiente de elevação **azul (`#6aa8dd`, `1–3`) → âmbar (`#dfb257`, `4–7`) → vermelho (`#de7462`, `8+`)**; zero fica em tom suave (`#b6a58e`). Sem verde no gradiente.
  - Força: terracota clara (`#cf8c79`).
  - Total: verde-oliva claro (`#a3c078`).
  - Botões: `−` com contorno vermelho, `+` com contorno verde; botões com relevo físico (borda + sombra inferior curta).
  - **Cor do jogador (8 opções):** Violeta, Ciano, Rosa, Lima, Magenta, Turquesa, Índigo e Pérola — escolhidas para não competir com as cores semânticas do texto. A cor é aplicada em **lavagens suaves misturadas à base quente** (`--pc-bg`, `--pc-soft`, `--pc-row`, `--pc-bd`, `--pc-bar`): fundo da carta/linha, ficha do ícone, barra lateral e contorno; os números continuam com as cores de Level/Força/Total. Cada um dos 8 jogadores fixos já vem com uma cor e um ícone padrão; a cor pode ser trocada na configuração.
- **Sem gráficos, sem excesso de cores** — foco em leitura à distância e toque rápido. O histórico usa papel envelhecido com cores semânticas escuras próprias para contraste sobre o papel.
- **Tamanho real de tela:** `100dvh`, `viewport-fit=cover` e safe-area insets para iOS/Android; viewport de referência **390×844**, incluindo o modo 8 compacto.
- **Barra superior:** wordmark “N3 Munchas”, lâmpada de status da conexão e “Rodada N”; botões de engrenagem (servidor), Modo 4/8 e Ranking.
- **Ícones e sexo (os dois juntos):** 10 classes customizáveis (Guerreiro, Mago, Odalisca etc.) usando emojis como fallback; podem ser trocados por SVG/upload no futuro. O **ícone escolhido** fica em uma **ficha redonda** (`.ic`) e o **sexo** (♀️/♂️) é um selo redondo no canto dessa ficha — na Tela 1, na Tela 2, na lista de outros, no ranking e no histórico. Um nunca substitui o outro; tocar no sexo já marcado desmarca.
- **Elenco fixo e habilitação visual:** são sempre 8 jogadores fixos (`p1`–`p8`), sem adicionar nem deletar. Os 4 primeiros começam habilitados e os demais desabilitados. No Ranking, o botão **ON/OFF** (ou o botão Desabilitar/Habilitar dentro do modal de configuração) mostra ou esconde o jogador das telas de jogo; não é permitido desabilitar o último jogador habilitado. Com 5 ou mais habilitados a grade passa automaticamente para o modo 8.
- **Vitória no Level 10 e rodada:** o Level máximo é **10**. Quando qualquer jogador chega ao Level 10, aparece um **certificado em papel** com moeda-selo dourada (coroa em SVG inline) e “Parabéns, Nome!”, o jogador ganha uma coroa em SVG inline ao lado do nome e uma faixa no topo com o botão **Salvar e resetar**. Depois da vitória os botões `−`/`+` ficam bloqueados até resetar. “Salvar e resetar” pede confirmação em ficha de papel, guarda um **snapshot final da rodada** no histórico (exibido no Ranking, com data, vencedor e classificação final), avança o número da rodada e zera Level e Força de todos os jogadores para 0/0, removendo as coroas.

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
5. A lâmpada de status ao lado de “N3 Munchas / Rodada N” fica verde quando o WebSocket está conectado.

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
- Ao trocar a `public/` (HTML/CSS/JS/fontes), incremente a constante `CACHE` em `public/sw.js` (ex.: `n3-munchas-v6`) para que quem já tem o app instalado receba a atualização. O cache v6 guarda 7 assets: `./`, `index.html`, `manifest.json`, os 2 ícones e as 2 fontes `fonts/bree-serif-400.woff2` e `fonts/nunito-var.woff2`.

## Funcionalidades

- Grade com 4 ou 8 espaços conforme a quantidade de jogadores habilitados (o modo 8 é ativado automaticamente ao passar de 4 habilitados); tocar num espaço vazio abre o Ranking para habilitar alguém.
- Ajuste de Level (0 a 10) e Força (0 a 99) com `−`/`+`; ao atingir Level 10 a rodada é vencida e os ajustes ficam bloqueados até salvar e resetar.
- Ranking e lista de "outros jogadores" (somente habilitados) ordenados por **Level DESC, Força DESC**.
- **Ranking como configuração de jogadores:** toque em uma linha do ranking para editar **Nome**, **Sexo** (selo ♀️/♂️ no canto da ficha do ícone escolhido), **Cor base** (8 cores), **Ícone** (10 classes) ou **Desabilitar/Habilitar** em modal de ficha de papel. O botão **ON/OFF** na própria linha alterna a exibição sem abrir o modal; o primeiro colocado ganha medalhão dourado.
- A mesma configuração completa também abre pelo botão de lápis (SVG inline) da Tela 2.
- **Rodadas:** vitória no Level 10 com certificado em papel + moeda-selo e “Parabéns, Nome!”, coroa em SVG inline junto ao nome do vencedor, faixa com botão “Salvar e resetar”, confirmação em papel, snapshot salvo no histórico (até 50 rodadas, exibido no Ranking em fichas de papel expansíveis) e reset de todos para Level 0 / Força 0. O número da rodada aparece na barra superior e também fica no `localStorage` e sincroniza pelo servidor.
- Identificação à distância: cor do jogador em lavagens suaves na base quente no fundo da carta/linha, na ficha do ícone, na barra lateral e no contorno, sem alterar as cores semânticas dos números.
- Estados antigos são migrados ao carregar: jogadores sem `cor`/`sexo` ganham cores distintas por posição; ícones ♀️/♂️ antigos viram sexo + ícone de classe; elencos com menos de 8 jogadores são completados com os jogadores fixos restantes desabilitados.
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
│   ├── fonts/
│   │   ├── bree-serif-400.woff2
│   │   └── nunito-var.woff2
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

- O servidor envia `{ "type": "state", "payload": { "players": [...], "order": "level_forca", "rodada": 1, "historico": [] } }` ao conectar e após cada atualização.
- **O cliente envia** `{ "type": "update", "payload": { "players": [...], "rodada": 1, "historico": [] } }`; o servidor valida (até 8 jogadores, Level entre 0 e 10, Força entre 0 e 99, `sexo` válido, `cor` da paleta ou fallback pela posição, `ativo`/`coroa` booleanos) e faz broadcast para todos. `rodada` e `historico` são opcionais: se omitidos, o servidor mantém os valores atuais.
- **Jogador:** `{ id, nome, level, forca, icone, sexo, cor, ativo, coroa }`, onde `sexo` é `"f"`, `"m"` ou `""`, `cor` é uma de `violeta`, `ciano`, `rosa`, `lima`, `magenta`, `turquesa`, `indigo`, `perola`, `ativo` indica se aparece nas telas de jogo e `coroa` marca o vencedor da rodada (Level 10 garante `coroa: true`).
- **Snapshot salvo em `historico`:** `{ numero, salvoEm, vencedores: [{ id, nome, icone, sexo, cor }], jogadores: [{ id, nome, icone, sexo, cor, level, forca, total, coroa }] }` (até 50 snapshots).
- `GET /health` retorna `{ "ok": true, "clients": N }`.
