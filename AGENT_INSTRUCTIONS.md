# Instruções para o Agente Local — N3 Munchas

Você é um agente responsável por validar, corrigir e publicar o projeto N3 Munchas.

## 1. Investigar o trabalho e corrigir problemas

Checklist de verificação:

- [ ] `server/package.json` tem `express` e `ws`; rodar `npm install` e `npm start` sem erros.
- [ ] `server/server.js` sobe na porta 3000, aceita conexões WebSocket e faz broadcast de `state`.
- [ ] `public/index.html` carrega sem erros no console, registra `sw.js`, conecta ao WS e renderiza as 3 telas.
- [ ] `public/manifest.json` aponta para ícones existentes em `public/icons/`.
- [ ] `public/sw.js` faz cache dos assets e permite uso offline.
- [ ] Testar em viewport de celular (ex.: 390x844) no DevTools.
- [ ] Verificar se `connectWS()` no GitHub Pages precisa de IP fixo do notebook; se sim, adicionar campo de configuração de IP na UI (ex.: botão de engrenagem na Tela 1).
- [ ] Corrigir qualquer erro de sintaxe, CSS quebrado ou lógica de ordenação (`Level DESC, Força DESC`).
- [ ] Sugerir melhorias de UI/UX onde necessário (ex.: feedback visual ao tocar, confirmação ao salvar e resetar rodada, configuração de jogador com nome/sexo/cor/ícone no ranking).
- [ ] Validar os fluxos do elenco fixo: 8 jogadores, botão ON/OFF no Ranking (e Desabilitar/Habilitar no modal), impedir desabilitar o último habilitado, modo 8 automático com 5+ habilitados e nenhum botão de adicionar/deletar.
- [ ] Validar os dois ícones juntos (ícone escolhido no quadrado + selo ♀️/♂️ no canto) na Tela 1, Tela 2, lista de outros, ranking e histórico.
- [ ] Validar a rodada: Level máximo 10, animação de vitória com coroa e “Parabéns, Nome!”, coroa 👑 no nome, faixa “Salvar e resetar”, confirmação, snapshot no histórico do Ranking, reset 0/0 e bloqueio dos botões `−`/`+` após a vitória.

## 2. Investigar o sistema

- [ ] Confirmar que Node.js >= 18 está instalado.
- [ ] Confirmar que a rede local permite conexões na porta 3000 (firewall).
- [ ] Confirmar que o celular está na mesma rede Wi-Fi do notebook.
- [ ] Confirmar que os ícones `icon-192.png` e `icon-512.png` existem (gerar placeholders se faltarem).

## 3. Subir no GitHub

- [ ] Criar repositório público `N3-Munchas`.
- [ ] Inicializar git, commit inicial, push para `main`.
- [ ] Configurar GitHub Pages para servir a pasta `public/` (ou branch `gh-pages`).
- [ ] Verificar se o PWA abre no link do Pages.

## 4. Subir o servidor para testes no celular

- [ ] Rodar `npm start` no notebook.
- [ ] Descobrir o IP local do notebook (`ipconfig` / `ip addr`).
- [ ] Testar `http://IP_LOCAL:3000` no navegador do celular (mesma rede Wi-Fi).
- [ ] Liberar a porta 3000 no firewall do notebook, se necessário.
- [ ] Confirmar que o celular conecta no WebSocket (`ws://IP_LOCAL:3000`) e que o estado sincroniza entre notebook e celular.
- [ ] Confirmar que o app continua funcionando offline quando aberto pelo GitHub Pages (sem servidor).
- [ ] Opcional: usar um túnel `wss://` (ex.: Cloudflare Tunnel) caso seja necessário sincronizar a partir do GitHub Pages em HTTPS.
