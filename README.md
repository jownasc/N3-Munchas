# N3 Munchas

**Contador de Level, Força e Total para partidas de Munchkin — com visual de mesa de madeira, sprites pixel-art e feito para usar no celular durante o jogo.**

<p align="center">
  <a href="https://jownasc.github.io/N3-Munchas/"><b>Abrir o N3 Munchas</b></a>
</p>

## O que é

O **N3 Munchas** é um projeto pessoal criado para substituir as anotações de papel em partidas de Munchkin com 4 a 8 jogadores. Em vez de somar Level e Força na mão ou perder tempo perguntando os valores de cada um, todos abrem o app no celular e acompanham o placar em uma interface simples, rápida de tocar e legível à distância.

O app funciona como uma **PWA instalável**: pode ser usado online com sincronização em tempo real entre os aparelhos ou offline, salvando o estado no próprio celular. Para a mesa, também existe um **app Android anfitrião** que sobe o servidor local (HTTP + WebSocket) no próprio celular e conecta todos pela mesma Wi-Fi, sem notebook.

| Mesa | Foco no jogador | Ranking e histórico | Vitória |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/mesa.png" width="200" alt="Tela de mesa com quatro cartas e retratos pixel-art em idle"> | <img src="docs/screenshots/foco.png" width="200" alt="Tela de foco com personagem em pixel-art evoluído e aura"> | <img src="docs/screenshots/ranking.png" width="200" alt="Ranking e histórico de rodadas salvas"> | <img src="docs/screenshots/vitoria.png" width="200" alt="Certificado de vitória com personagem lendário de Nível 10"> |

## Funcionalidades

- **Sprites pixel-art originais:** 15 classes (Guerreiro, Bárbaro, Cav. Sombrio, Mago, Clérigo, Ladrão, Arqueiro, Necromante, Engenheiro, Mercador, Fazendeiro, Pirata, Cientista, Explorador Espacial e Ciborgue), versões masculina e feminina, em 8 cores de jogador. Renderização em 32×32 lógico com pixels nítidos (`imageSmoothingEnabled = false` e `image-rendering: pixelated`) e fallback automático para o glifo da classe se algum PNG faltar.
- **Mesa (Tela 1):** mostra os jogadores habilitados em 4 cartas ou em 8 cartas no modo compacto. Cada carta exibe o retrato do personagem em **idle estático** (sem animação, para ficar leve), nome, Level, Força e Total. A cor da carta acompanha a cor escolhida pelo jogador.
- **Foco no jogador (Tela 2):** botões grandes de `−` e `+` para Level e Força, Total em destaque, personagem animado (4 quadros a 6 fps; com "reduzir movimento" fica no quadro 0) e a lista dos outros jogadores ordenada por `Level DESC, Força DESC`.
- **Evolução visual por nível:** o personagem muda de estágio e de efeitos ao subir de nível. O rótulo de nível mantém a cor semântica (azul, âmbar ou vermelho), enquanto o sprite e os efeitos acompanham o estágio:
  - **Nível 0:** visual natural, sem aura.
  - **Níveis 1 a 3:** tint do personagem, aura e faíscas na **cor escolhida pelo jogador**; o estágio clareia do 1 ao 3.
  - **Níveis 4 a 7:** visual âmbar de veterano, com evolução até campeão.
  - **Nível 8:** Ascendido, com aura forte, anel e mais faíscas.
  - **Nível 9:** Fúria, com visual vermelho mais tenso e brasas.
  - **Nível 10:** Lendário, dourado, com coroa, aura e estrelas.
- **Ranking e configuração (Tela 3):** classificação dos habilitados, seção de desabilitados, botão **ON/OFF** em cada linha e edição de nome, sexo, cor e classe. O primeiro lugar recebe um medalhão dourado. Ranking e histórico usam o glifo da classe (sem sprites) para manter a leitura limpa.
- **Vitória no Nível 10:** certificado de vitória em papel, confete e coroa no nome do vencedor. A tela de vitória exibe o **personagem Lv10 do(s) vencedor(es)** com efeitos dourados, na classe, sexo e cor de cada um; em empate, os personagens aparecem lado a lado (suporta até 8 vencedores). Os ajustes ficam bloqueados até **Salvar e resetar**, que guarda um snapshot no histórico, avança a rodada e zera todos para `0/0`.
- **Histórico de rodadas:** até 50 snapshots expansíveis em fichas de papel, com data, vencedor, classificação e estatísticas finais. Snapshots antigos são migrados automaticamente.
- **Elenco fixo de 8 jogadores:** os 4 primeiros começam habilitados e os demais desabilitados. Não é possível desabilitar o último jogador ativo; com 5 ou mais ativos o modo 8 é ativado automaticamente.
- **PWA offline:** Service Worker com cache local (`n3-munchas-v10`), fontes próprias, sprites pré-cacheados e instalação na tela inicial.
- **Sincronização em tempo real:** WebSocket com reconexão automática e fallback para o estado salvo no `localStorage`.
- **Tela sempre acesa:** Screen Wake Lock enquanto o app está visível (em HTTPS ou localhost). No app Android, o servidor também mantém wake lock e Wi-Fi lock.
- **Interface pensada para o celular:** viewport de referência `390×844`, com suporte a safe areas e `100dvh`.

## Como usar

### Direto no navegador

Acesse **[jownasc.github.io/N3-Munchas](https://jownasc.github.io/N3-Munchas/)**.

Sem um servidor configurado, o app funciona como PWA local: o estado fica salvo no aparelho e continua disponível offline. No celular, use a opção **Adicionar à tela inicial** para instalar.

### Servidor local no celular (app Android anfitrião)

Para jogar sem notebook, instale o app anfitrião no celular que vai comandar a mesa:

1. **Baixe o APK:** [n3-munchas-servidor.apk](https://jownasc.github.io/N3-Munchas/download/n3-munchas-servidor.apk) (Android 8.0 ou superior; ~0,9 MB).
2. Instale o APK no celular anfitrião (o Android pode pedir permissão para instalar apps de fontes desconhecidas).
3. Abra **N3 Munchas Servidor**, permita as notificações e conecte o celular na mesma rede Wi-Fi dos convidados. Toque em **Liberar bateria** para evitar que o Android pause o servidor com a tela apagada.
4. O painel mostra o endereço local do anfitrião (`http://localhost:3000`) e gera um **QR Code com o IP real do celular na Wi-Fi** (ex.: `http://192.168.1.160:3000/`). Toque em **Abrir jogo como anfitrião** para jogar neste celular.
5. Os convidados escaneiam o QR Code e abrem o link no navegador — não precisam instalar nada. Todos precisam estar na mesma Wi-Fi (evite rede de visitantes ou isolamento de clientes).
6. Pode deixar o app em segundo plano ou apagar a tela: o servidor continua ativo como serviço em primeiro plano, com uma notificação fixa e botão **Parar**. Se quiser encerrar, toque em **Parar servidor** no painel ou na notificação.
7. O estado do jogo é salvo automaticamente no celular a cada mudança e restaurado ao reabrir o app. O Android **não ativa o roteador Wi-Fi sozinho**; se a mesa usar o roteador do próprio celular, ative-o manualmente nas configurações de Wi-Fi.

O app Android já inclui o PWA empacotado no APK (funciona offline) e um servidor HTTP/1.1 + WebSocket em Java puro na porta `3000`. O anfitrião usa `http://localhost:3000` dentro de um WebView; os convidados usam `http://IP_DO_ANFITRIAO:3000` no navegador.

### Servidor local no notebook (Node.js)

Também é possível hospedar a partida em um notebook:

1. No notebook que vai hospedar a partida, rode o servidor:
   ```bash
   cd server
   npm install
   npm start
   ```
2. Notebook e celulares na mesma rede Wi-Fi.
3. Abra `http://IP_DO_NOTEBOOK:3000` no navegador de cada celular.

O servidor sobe em `http://localhost:3000` (ou na porta definida em `PORT`), serve o PWA de `public/` e aceita WebSocket na mesma porta. Ao iniciar, ele também imprime os endereços para abrir no celular.

> Em `http://IP_LOCAL:3000` o app funciona online com sincronização, mas o Service Worker e o Screen Wake Lock exigem `localhost` ou HTTPS. Nesse cenário, use o link do GitHub Pages como PWA local/offline ou configure um túnel `wss://` para sincronizar a partir dele. No app Android, o anfitrião usa `localhost:3000` e os convidados usam o IP local; o PWA incluído no APK já funciona offline.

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
2. Mesma origem, quando o app é aberto pelo próprio servidor local (inclui `http://localhost:3000` no app Android e `http://IP:3000` nos convidados).
3. `wsUrl` de `public/server-config.json`.
4. Nenhum dos anteriores: PWA local com estado no `localStorage`.

## Stack e estrutura

- **Frontend:** HTML, CSS e JavaScript puros, sem etapa de build.
- **Backend no notebook:** Node.js, Express e `ws`.
- **App Android anfitrião:** Java nativo (sem AndroidX/Kotlin), `minSdk 26`, `targetSdk 34`, AGP 8.5.2 e Gradle 8.7. Servidor HTTP + WebSocket em Java puro, com apenas `com.google.zxing:core` para gerar o QR Code localmente.
- **Visual:** mesa de madeira escura, cartas de papelão, fichas redondas, papel envelhecido, fontes locais **Bree Serif** e **Nunito**, SVG inline e sprites pixel-art.
- **Hospedagem:** GitHub Pages para o PWA estático e para o APK em `public/download/`.
- **Deploy:** workflow do GitHub Actions que publica a pasta `public/` a cada push na `main`.

```text
N3-Munchas/
├── .github/workflows/deploy-pages.yml
├── docs/screenshots/
├── server/
│   ├── package.json
│   └── server.js
├── android-server/
│   ├── settings.gradle
│   ├── build.gradle
│   ├── gradlew / gradlew.bat
│   └── app/
│       ├── build.gradle
│       └── src/main/
│           ├── AndroidManifest.xml
│           ├── java/com/n3munchas/host/
│           │   ├── core/          (GameStore, EmbeddedServer, AssetSource, StateStore)
│           │   ├── MainActivity.java
│           │   ├── GameActivity.java
│           │   ├── HostServerService.java
│           │   ├── NetworkUtils.java
│           │   ├── QrCodeUtils.java
│           │   ├── AndroidAssetSource.java
│           │   └── AndroidStateStore.java
│           └── res/
├── public/
│   ├── index.html
│   ├── manifest.json
│   ├── sw.js
│   ├── server-config.json
│   ├── fonts/
│   ├── icons/
│   ├── sprites/
│   ├── download/
│   │   └── n3-munchas-servidor.apk
│   └── .nojekyll
├── README.md
├── AGENT_INSTRUCTIONS.md
└── .gitignore
```

## Gerar o APK

Requisitos: JDK 17 ou superior e Android SDK com `platforms;android-34` e `build-tools;34.0.0`.

```bash
cd android-server
./gradlew assembleRelease      # Windows: .\gradlew.bat assembleRelease
```

O APK sai em `android-server/app/build/outputs/apk/release/app-release.apk`. A task `syncWebAssets` copia `public/` para os assets do app a cada build, **excluindo `download/**`** para o APK não empacotar a si mesmo.

O build `release` deste repositório usa a assinatura de debug (suficiente para instalar manualmente/sideload); para publicar em loja, troque a `signingConfig` em `android-server/app/build.gradle` por uma chave própria. Para atualizar o APK publicado, copie o novo `app-release.apk` para `public/download/n3-munchas-servidor.apk`.

## Detalhes técnicos

### Cores e interface

- Level: azul (`#6aa8dd`, `1–3`) → âmbar (`#dfb257`, `4–7`) → vermelho (`#de7462`, `8+`); zero em `#b6a58e`. Essas cores semânticas do rótulo/Level continuam iguais mesmo quando o tint do sprite muda.
- Força: terracota clara (`#cf8c79`).
- Total: verde-oliva claro (`#a3c078`).
- Cada jogador tem uma cor entre 8 opções (Violeta, Ciano, Rosa, Lima, Magenta, Turquesa, Índigo e Pérola). Nos níveis 1–3, essa cor define o tint do personagem, a aura e as faíscas; nos demais níveis valem as rampas por estágio (Lv8, Lv9 e Lv10 aprovados).
- Os PNGs originais dos sprites não são editados: o tint é aplicado em tempo de renderização no canvas, a partir das rampas em `public/sprites/sprites.json` (373 combinações de classe, sexo, cor e nível validadas pixel a pixel contra uma implementação de referência, sem divergências).

### Cache e offline

O Service Worker atual usa o cache `n3-munchas-v10`. Além dos 7 assets básicos (`./`, `index.html`, `manifest.json`, os 2 ícones e as 2 fontes locais), ele pré-cacheia `sprites/sprites.json` e todos os PNGs listados em `files` (com tolerância a arquivos ausentes). Ao alterar `public/`, incremente `CACHE` em `public/sw.js` para que quem já instalou o app receba a atualização.

### WebSocket

- O servidor envia `{ "type": "state", "payload": { "players": [...], "order": "level_forca", "rodada": 1, "historico": [] } }` ao conectar e após cada atualização.
- O cliente envia `{ "type": "update", "payload": { "players": [...], "rodada": 1, "historico": [] } }`.
- O servidor valida até 8 jogadores, Level entre 0 e 10, Força entre 0 e 99, `sexo` (`f`, `m` ou vazio), `cor` da paleta, `classe` do catálogo, `ativo`/`coroa` booleanos e faz broadcast para todos os clientes. O glifo `icone` é sempre derivado da classe.
- Jogador: `{ id, nome, level, forca, classe, icone, sexo, cor, ativo, coroa }`.
- Snapshot em `historico`: `{ numero, salvoEm, vencedores: [...], jogadores: [...] }` (até 50 snapshots). Vencedores guardam `id, nome, classe, icone, sexo, cor` para reconstruir o sprite Lv10 na vitória.
- Estados antigos (ícones de gênero, varinha, ícones sem classe explícita) são migrados tanto no cliente quanto no servidor.
- `GET /health` retorna `{ "ok": true, "clients": N }`.

### Servidor Android embutido

- `EmbeddedServer` implementa HTTP/1.1 com keep-alive, `HEAD`, MIME types, proteção contra path traversal, `/health` e WebSocket RFC 6455 (handshake, ping/pong, close, frames fragmentados e limite de payload). Aceita WebSocket em qualquer caminho, como o servidor Node.
- `GameStore` porta a mesma sanitização/migração do `server/server.js` e persiste o estado em `filesDir/game-state.json` com escrita atômica a cada update aceito.
- `HostServerService` é um foreground service (`specialUse`) que mantém o servidor em `0.0.0.0:3000`, adquire `PARTIAL_WAKE_LOCK` e Wi-Fi lock, mostra notificação persistente com ação **Parar** e tenta reiniciar se o sistema recriar o serviço.
- `MainActivity` descobre o IPv4 real da Wi-Fi (via `LinkProperties` ou interfaces `wlan*`/`ap*`/`swlan*`, sem pedir permissão de localização), gera o QR Code localmente com ZXing e solicita isenção de otimização de bateria quando o usuário toca em **Liberar bateria**.
- `GameActivity` abre o PWA em `http://localhost:3000/` em um WebView com JavaScript e DOM storage, bloqueando navegação para fora dessa origem local e mantendo a tela acesa durante a partida do anfitrião.

## Sobre

Projeto pessoal desenvolvido por [@jownasc](https://github.com/jownasc) para deixar as partidas de Munchkin com os amigos mais práticas — e com uma cara de jogo de tabuleiro.
