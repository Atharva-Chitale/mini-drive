package com.minidrive.chunk;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Saves chunks in a folder. Used on my laptop. */
@Component
@ConditionalOnProperty(name = "storage.type", havingValue = "disk")
public class DiskChunkStore implements ChunkStore {

    private final Path folder;

    public DiskChunkStore(@Value("${storage.folder}") Path folder) {
        this.folder = folder;
    }

    @Override
    public void put(String key, byte[] bytes) throws IOException {
        Path file = folder.resolve(key);
        Files.createDirectories(file.getParent());
        Files.write(file, bytes);
    }

    @Override
    public byte[] get(String key) throws IOException {
        return Files.readAllBytes(folder.resolve(key));
    }

    @Override
    public void delete(String key) throws IOException {
        Files.deleteIfExists(folder.resolve(key));
    }
}
