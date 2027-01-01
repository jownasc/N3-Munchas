package com.n3munchas.host.core;

/** Persistência do estado compartilhado (JSON). Implementações podem ser em memória ou arquivo. */
public interface StateStore {
    /** Retorna o último JSON salvo, ou null quando ainda não existe estado persistido. */
    String load();

    /** Salva o JSON do estado atual. */
    void save(String json);
}
