package com.mkstudio.photo;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class LocalPrivatePhotoStorageService implements PhotoStorageService {

    private final Path rootDir;

    public LocalPrivatePhotoStorageService(
            @Value("${app.storage.photos.local-dir:${java.io.tmpdir}/mk-studio-private-photos}") String localDir
    ) {
        this.rootDir = Path.of(localDir).toAbsolutePath().normalize();
    }

    @Override
    public void save(String storageKey, byte[] data) {
        Path target = resolveSafePath(storageKey);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, data, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException ex) {
            throw new UncheckedIOException("Não foi possível salvar a foto de evolução.", ex);
        }
    }

    @Override
    public byte[] read(String storageKey) {
        Path target = resolveSafePath(storageKey);
        try {
            if (!Files.exists(target)) {
                throw new IllegalStateException("Arquivo de foto de evolução não encontrado no armazenamento.");
            }
            return Files.readAllBytes(target);
        } catch (IOException ex) {
            throw new UncheckedIOException("Não foi possível ler a foto de evolução.", ex);
        }
    }

    @Override
    public void delete(String storageKey) {
        Path target = resolveSafePath(storageKey);
        try {
            Files.deleteIfExists(target);
        } catch (IOException ex) {
            throw new UncheckedIOException("Não foi possível remover a foto de evolução.", ex);
        }
    }

    Path resolveSafePath(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new IllegalArgumentException("Chave de armazenamento inválida.");
        }
        Path resolved = rootDir.resolve(storageKey).normalize();
        if (!resolved.startsWith(rootDir)) {
            throw new SecurityException("Caminho de armazenamento inválido.");
        }
        return resolved;
    }
}
