package com.n3munchas.host;

import android.content.res.AssetManager;

import com.n3munchas.host.core.AssetSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Serve os arquivos da PWA empacotados no APK (pasta public/). */
public final class AndroidAssetSource implements AssetSource {
    private final AssetManager assets;

    public AndroidAssetSource(AssetManager assets) {
        this.assets = assets;
    }

    @Override
    public byte[] read(String path) {
        try (InputStream in = assets.open(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(1024, in.available()));
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return out.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }
}
