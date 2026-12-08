package fr.insa.portefeuille;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.WRITE;

public final class PortfolioRepository implements AutoCloseable {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES);

    private final Path file;
    private final FileChannel lockChannel;
    private final FileLock lock;

    public PortfolioRepository(Path file) throws IOException {
        this.file = file.toAbsolutePath().normalize();
        Files.createDirectories(this.file.getParent());
        lockChannel = FileChannel.open(this.file.resolveSibling(this.file.getFileName() + ".lock"), CREATE, WRITE);
        try {
            lock = lockChannel.tryLock();
            if (lock == null) throw new IOException("Portefeuille déjà ouvert dans une autre fenêtre.");
        } catch (OverlappingFileLockException e) {
            var failure = new IOException("Ce portefeuille est déjà ouvert.", e);
            closeAfterFailure(failure);
            throw failure;
        } catch (IOException | RuntimeException e) {
            closeAfterFailure(e);
            throw e;
        }
    }

    public Portfolio loadOrCreate(Portfolio initial) throws IOException {
        requireLock();
        if (Files.notExists(file)) {
            Portfolio snapshot = initial.copy();
            save(snapshot);
            return snapshot;
        }
        Portfolio saved = JSON.readValue(file.toFile(), Portfolio.class);
        if (saved == null) throw new IOException("Sauvegarde vide.");
        return saved;
    }

    public void save(Portfolio portfolio) throws IOException {
        requireLock();
        Path temporary = Files.createTempFile(file.getParent(), "portefeuille-", ".tmp");
        try {
            JSON.writerWithDefaultPrettyPrinter().writeValue(temporary.toFile(), portfolio);
            Files.move(temporary, file, ATOMIC_MOVE, REPLACE_EXISTING);
        } catch (IOException | RuntimeException failure) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    private void requireLock() throws IOException {
        if (!lock.isValid()) throw new IOException("La sauvegarde du portefeuille est fermée.");
    }

    void closeAfterFailure(Throwable failure) {
        try {
            close();
        } catch (IOException e) {
            failure.addSuppressed(e);
        }
    }

    @Override public void close() throws IOException {
        lockChannel.close();
    }
}
