package com.n3munchas.host.core;

/** Fonte dos arquivos estáticos da PWA (pasta public/ no desktop, AssetManager no Android). */
public interface AssetSource {
    /**
     * Lê todo o conteúdo de um caminho relativo (ex.: "index.html", "sprites/sprites.json").
     * Retorna null quando o arquivo não existe.
     */
    byte[] read(String path);
}
