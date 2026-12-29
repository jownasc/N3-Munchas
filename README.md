# N3 Munchas

**Contador de Level, Força e Total para partidas de Munchkin — com visual de mesa de madeira e feito para usar no celular durante o jogo.**

<p align="center">
  <a href="https://jownasc.github.io/N3-Munchas/"><b>▶ Abrir o N3 Munchas</b></a>
</p>

## O que é

O **N3 Munchas** é um projeto pessoal criado para substituir as anotações de papel em partidas de Munchkin com 4 a 8 jogadores. Em vez de somar Level e Força na mão ou perder tempo perguntando os valores de cada um, todos abrem o app no celular e acompanham o placar em uma interface simples, rápida de tocar e legível à distância.

O app funciona como uma **PWA instalável**: pode ser usado online com sincronização em tempo real entre os aparelhos ou offline, salvando o estado no próprio celular.

| Mesa | Foco no jogador | Ranking e histórico | Vitória |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/mesa.png" width="200" alt="Tela de mesa com quatro cartas de jogadores"> | <img src="docs/screenshots/foco.png" width="200" alt="Tela de foco com botões de Level e Força"> | <img src="docs/screenshots/ranking.png" width="200" alt="Ranking e histórico de rodadas salvas"> | <img src="docs/screenshots/vitoria.png" width="200" alt="Certificado de vitória com moeda-selo dourada"> |

## Funcionalidades

- **Mesa (Tela 1):** mostra os jogadores habilitados em 4 cartas ou em 8 cartas no modo compacto. Cada carta exibe ícone, nome, Level, Força e Total.
- **Foco no jogador (Tela 2):** botões grandes de `−` e `+` para Level e Força, Total em destaque e a lista dos outros jogadores ordenada por `Level DESC, Força DESC`.
- **Ranking e configuração (Tela 3):** classificação dos habilitados, seção de desabilitados, botão **ON/OFF** em cada linha e edição de nome, sexo, cor e ícone. O primeiro lugar recebe um medalhão dourado.
- **Elenco fixo de 8 jogadores:** os 4 primeiros começam habilitados e os demais desabilitados. Não é possível desabilitar o último jogador ativo; com 5 ou mais ativos o modo 8 é ativado automaticamente.
- **Vitória no Level 10:** certificado de vitória em papel, confete e coroa no nome do vencedor. Os ajustes ficam bloqueados até **Salvar e resetar**, que guarda um snapshot no histórico, avança a rodada e zera todos para `0/0`.
- **Histórico de rodadas:** até 50 snapshots expansíveis em fichas de papel, com data, vencedor, classificação e estatísticas finais.
- **PWA offline:** Service Worker com cache local, fontes próprias e instalação na tela inicial.
- **Sincronização em tempo real:** WebSocket com reconexão automática e fallback para o estado salvo no `localStorage`.
- **Tela sempre acesa:** Screen Wake Lock enquanto o app está visível (em HTTPS ou localhost).
- **Interface pensada para o celular:** viewport de referência `390×844`, com suporte a safe areas e `100dvh`.

## Como usar

### Direto no navegador

Acesse **[jownasc.github.io/N3-Munchas](https://jownasc.github.io/N3-Munchas/)**.

Sem um servidor configurado, o app funciona como PWA local: o estado fica salvo no aparelho e continua disponível offline. No celular, use a opção **Adicionar à tela inicial** para instalar.

### Sincronizado entre os celulares

Para compartilhar o mesmo placar em tempo real:

1. No notebook que vai hospedar a partida, rode o servidor:
   ```bash
   cd server
   npm install
   npm start
   ```
2. Notebook e celulares na mesma rede Wi-Fi.
3. Abra `http://IP_DO_NOTEBOOK:3000` no navegador de cada celular.

O servidor sobe em `http://localhost:3000` (ou na porta definida em `PORT`), serve o PWA de `public/` e aceita WebSocket na mesma porta. Ao iniciar, ele também imprime os endereços para abrir no celular.

> Em `http://IP_LOCAL:3000` o app funciona online com sincronização, mas o Service Worker e o Screen Wake Lock exigem `localhost` ou HTTPS. Nesse cenário, use o link do GitHub Pages como PWA local/offline ou configure um túnel `wss://` para sincronizar a partir dele.

### Sincronizar pelo link do GitHub Pages

O Pages é HTTPS, então o navegador só conecta a um servidor WebSocket seguro (`wss://`). Configure um túnel para a porta 3000 do notebook e informe a URL em `public/server-config.json`:

```json
{ "wsUrl": "wss://SEU_TUNEL" }
```

Depois faça commit e push na `main`; o Pages republica em cerca de 1 minuto. Exemplos de túnel:

- **Tailscale Funnel:** `tailscale funnel 3000` → `wss://NOME_DA_MAQUINA.tailXXXX.ts.net`
- **Cloudflare Tunnel:** `cloudflared tunnel --url http://localhost:3000` → `wss://xxxx.trycloudflare.com` (URL aleatória em quick tunnel)
- **ngrok:** `ngrok http 3000` → `wss://seu-dominio.ngrok-free.app`

Para voltar ao modo PWA local no Pages, deixe `"wsUrl": ""` e faça push novamente. O arquivo `server-config.json` não é guardado no cache do Service Worker.

### Prioridade de conexão

1. Endereço salvo pela engrenagem (⚙) neste aparelho.
2. Mesma origem, quando o app é aberto pelo próprio servidor local.
3. `wsUrl` de `public/server-config.json`.
4. Nenhum dos anteriores: PWA local com estado no `localStorage`.

## Stack e estrutura

- **Frontend:** HTML, CSS e JavaScript puros, sem etapa de build.
- **Backend:** Node.js, Express e `ws`.
- **Visual:** mesa de madeira escura, cartas de papelão, fichas redondas, papel envelhecido, fontes locais **Bree Serif** e **Nunito** e SVG inline.
- **Hospedagem:** GitHub Pages para o PWA estático.
- **Deploy:** workflow do GitHub Actions que publica a pasta `public/` a cada push na `main`.

```text
N3-Munchas/
├── .github/workflows/deploy-pages.yml
├── docs/screenshots/
├── server/
│   ├── package.json
│   └── server.js
├── public/
│   ├── index.html
│   ├── manifest.json
│   ├── sw.js
│   ├── server-config.json
│   ├── fonts/
│   ├── icons/
│   └── .nojekyll
├── README.md
├── AGENT_INSTRUCTIONS.md
└── .gitignore
```

## Detalhes técnicos

### Cores e interface

- Level: azul (`#6aa8dd`, `1–3`) → âmbar (`#dfb257`, `4–7`) → vermelho (`#de7462`, `8+`); zero em `#b6a58e`.
- Força: terracota clara (`#cf8c79`).
- Total: verde-oliva claro (`#a3c078`).
- Cada jogador tem uma cor entre 8 opções (Violeta, Ciano, Rosa, Lima, Magenta, Turquesa, Índigo e Pérola), aplicada em lavagens suaves sobre a base quente para não competir com as cores semânticas.
- O ícone escolhido fica em uma ficha redonda e o selo de sexo (♀️/♂️) aparece no canto dessa ficha, sem substituí-lo.

### Cache e offline

O Service Worker atual usa o cache `n3-munchas-v6`, com 7 assets: `./`, `index.html`, `manifest.json`, os 2 ícones e as 2 fontes locais. Ao alterar `public/`, incremente `CACHE` em `public/sw.js` para que quem já instalou o app receba a atualização.

### WebSocket

- O servidor envia `{ "type": "state", "payload": { "players": [...], "order": "level_forca", "rodada": 1, "historico": [] } }` ao conectar e após cada atualização.
- O cliente envia `{ "type": "update", "payload": { "players": [...], "rodada": 1, "historico": [] } }`.
- O servidor valida até 8 jogadores, Level entre 0 e 10, Força entre 0 e 99, `sexo` (`f`, `m` ou vazio), `cor` da paleta, `ativo`/`coroa` booleanos e faz broadcast para todos os clientes.
- Jogador: `{ id, nome, level, forca, icone, sexo, cor, ativo, coroa }`.
- Snapshot em `historico`: `{ numero, salvoEm, vencedores: [...], jogadores: [...] }` (até 50 snapshots).
- `GET /health` retorna `{ "ok": true, "clients": N }`.

## Sobre

Projeto pessoal desenvolvido por [@jownasc](https://github.com/jownasc) para deixar as partidas de Munchkin com os amigos mais práticas — e com uma cara de jogo de tabuleiro.
