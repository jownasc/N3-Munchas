package com.n3munchas.host;

import android.content.Context;

import com.n3munchas.host.core.StateStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Persiste o estado do jogo em arquivo privado do app, com escrita atômica. */
public final class AndroidStateStore implements StateStore {
    private final File file;
    private final File temp;

    public AndroidStateStore(Context context) {
        File dir = context.getFilesDir();
        this.file = new File(dir, "game-state.json");
        this.temp = new File(dir, "game-state.json.tmp");
    }

    @Override
    public synchronized String load() {
        if (!file.isFile()) return null;
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[(int) Math.min(file.length(), 1024 * 1024)];
            int off = 0;
            while (off < buf.length) {
                int n = in.read(buf, off, buf.length - off);
                if (n < 0) break;
                off += n;
            }
            return new String(buf, 0, off, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    @Override
    public synchronized void save(String json) {
        byte[] data = json.getBytes(StandardCharsets.UTF_8);
        try (FileOutputStream out = new FileOutputStream(temp)) {
            out.write(data);
            out.flush();
            out.getFD().sync();
        } catch (IOException e) {
            return;
        }
        if (!temp.renameTo(file)) {
            // Em alguns sistemas de arquivos o rename sobre arquivo existente falha.
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            if (!temp.renameTo(file)) {
                try (FileOutputStream out = new FileOutputStream(file)) {
                    out.write(data);
                } catch (IOException ignored) {
                }
            }
        }
    }
}
