package com.minidrive.chunk;

import java.io.IOException;

/** Keeps chunk bytes under a key. It knows nothing about users or files. */
public interface ChunkStore {

    void put(String key, byte[] bytes) throws IOException;

    byte[] get(String key) throws IOException;

    void delete(String key) throws IOException;
}
