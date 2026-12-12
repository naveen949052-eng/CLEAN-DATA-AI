package com.cleandata.ai.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class FileStorageService {

    private static final Logger LOGGER = LoggerFactory.getLogger(FileStorageService.class);
    private final Path uploadDirectory;

    public FileStorageService(@Value("${cleandata.upload-dir}") String uploadDirectory) throws IOException {
        this.uploadDirectory = Path.of(uploadDirectory).toAbsolutePath().normalize();
        Files.createDirectories(this.uploadDirectory);
    }

    public StoredFile store(MultipartFile file, UUID datasetId, String extension) throws IOException {
        String safeName = sanitizeFileName(file.getOriginalFilename());
        String storedName = datasetId + extension.toLowerCase(Locale.ROOT);
        Path target = uploadDirectory.resolve(storedName).normalize();
        if (!target.getParent().equals(uploadDirectory)) {
            throw new IOException("A secure upload location could not be created.");
        }

        Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
        return new StoredFile(target, safeName);
    }

    public void delete(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException exception) {
            LOGGER.warn("Unable to delete temporary dataset file: {}", path, exception);
        }
    }

    public Path createCleanedPath(UUID cleanedId, String extension) throws IOException {
        Path target = uploadDirectory.resolve(cleanedId + "-cleaned" + extension.toLowerCase(Locale.ROOT)).normalize();
        if (!target.getParent().equals(uploadDirectory)) {
            throw new IOException("A secure cleaned-file location could not be created.");
        }
        return target;
    }

    private String sanitizeFileName(String originalName) {
        if (originalName == null || originalName.isBlank()) return "dataset";
        String name = originalName.replace("\\", "/");
        name = name.substring(name.lastIndexOf('/') + 1);
        name = name.replaceAll("[\\r\\n\\u0000]", "").trim();
        return name.isBlank() ? "dataset" : name;
    }

    public record StoredFile(Path path, String safeName) {}
}
