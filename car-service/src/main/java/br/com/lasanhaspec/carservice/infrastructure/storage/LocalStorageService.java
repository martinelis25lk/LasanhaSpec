package br.com.lasanhaspec.carservice.infrastructure.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

@Service
@Profile({"local", "perf"})
public class LocalStorageService implements StorageService {

    private static final Logger log = LoggerFactory.getLogger(LocalStorageService.class);

    private final Path uploadDir;
    private final String baseUrl;

    public LocalStorageService(
            @Value("${storage.local.dir:./uploads}") String uploadDir,
            @Value("${storage.local.base-url:http://localhost:8080/uploads}") String baseUrl
    ) {
        this.uploadDir = Paths.get(uploadDir).toAbsolutePath().normalize();
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        try {
            Files.createDirectories(this.uploadDir);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not initialize local upload directory: " + this.uploadDir, e);
        }
    }

    @Override
    public UploadResult uploadFile(MultipartFile file) {
        String rawName = file.getOriginalFilename();
        String safeName = (rawName == null || rawName.isBlank())
                ? "file"
                : Paths.get(rawName).getFileName().toString().replaceAll("[^a-zA-Z0-9._-]", "_");

        String fileKey = UUID.randomUUID() + "-" + safeName;
        Path targetPath = uploadDir.resolve(fileKey).normalize();

        if (!targetPath.startsWith(uploadDir)) {
            throw new IllegalArgumentException("Invalid file name");
        }

        try (InputStream inputStream = file.getInputStream()) {
            Files.createDirectories(uploadDir);
            Files.copy(inputStream, targetPath, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.error("Failed to store file locally at {}: {}", targetPath, e.getMessage(), e);
            throw new UncheckedIOException("Failed to store file locally", e);
        }

        String url = baseUrl + "/" + fileKey;
        log.info("Stored file locally: key={} path={}", fileKey, targetPath);
        return new UploadResult(url, fileKey);
    }

    @Override
    public void deleteFile(String fileKey) {
        if (fileKey == null || fileKey.isBlank()) {
            return;
        }
        Path targetPath = uploadDir.resolve(fileKey).normalize();
        if (!targetPath.startsWith(uploadDir)) {
            log.warn("Rejected attempt to delete file outside upload dir: {}", fileKey);
            return;
        }
        try {
            Files.deleteIfExists(targetPath);
        } catch (IOException e) {
            log.warn("Failed to delete local file {}: {}", targetPath, e.getMessage(), e);
        }
    }
}
