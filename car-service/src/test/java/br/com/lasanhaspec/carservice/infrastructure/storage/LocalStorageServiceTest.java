package br.com.lasanhaspec.carservice.infrastructure.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class LocalStorageServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldUploadAndDeleteFileLocally() {
        LocalStorageService storage = new LocalStorageService(tempDir.toString(), "http://localhost:8080/uploads");
        MockMultipartFile file = new MockMultipartFile("file", "my car.png", "image/png", "img-bytes".getBytes());

        UploadResult result = storage.uploadFile(file);

        assertNotNull(result);
        assertTrue(result.getKey().endsWith("-my_car.png"));
        assertEquals("http://localhost:8080/uploads/" + result.getKey(), result.getUrl());
        assertTrue(Files.exists(tempDir.resolve(result.getKey())));

        storage.deleteFile(result.getKey());
        assertFalse(Files.exists(tempDir.resolve(result.getKey())));
    }

    @Test
    void shouldIgnorePathTraversalOnDelete() throws Exception {
        Path outsideFile = tempDir.getParent().resolve("outside-test-" + System.nanoTime() + ".txt");
        Files.writeString(outsideFile, "keep");
        try {
            LocalStorageService storage = new LocalStorageService(tempDir.toString(), "http://localhost:8080/uploads");
            storage.deleteFile("../" + outsideFile.getFileName());
            assertTrue(Files.exists(outsideFile));
        } finally {
            Files.deleteIfExists(outsideFile);
        }
    }
}
