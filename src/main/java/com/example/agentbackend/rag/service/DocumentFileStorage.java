package com.example.agentbackend.rag.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class DocumentFileStorage {

    private final Path rootDirectory;

    public DocumentFileStorage(@Value("${agent.rag.upload-dir:data/uploads}") String uploadDir) {
        this.rootDirectory = Path.of(uploadDir).toAbsolutePath().normalize();
    }

    public StoredDocumentFile store(String tenantId, UUID knowledgeBaseId, UUID ingestionId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file must not be empty");
        }
        String originalFileName = StringUtils.cleanPath(file.getOriginalFilename() == null
                ? "document"
                : file.getOriginalFilename());
        if (originalFileName.contains("..")) {
            throw new IllegalArgumentException("Uploaded file name must not contain path traversal segments");
        }
        try {
            Path targetDirectory = rootDirectory
                    .resolve(safePathSegment(tenantId))
                    .resolve(knowledgeBaseId.toString())
                    .resolve(ingestionId.toString())
                    .normalize();
            Files.createDirectories(targetDirectory);
            Path target = targetDirectory.resolve(originalFileName).normalize();
            if (!target.startsWith(rootDirectory)) {
                throw new IllegalArgumentException("Uploaded file path escapes upload directory");
            }

            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = file.getInputStream();
                 java.io.OutputStream output = Files.newOutputStream(target)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                    output.write(buffer, 0, read);
                }
            }

            return new StoredDocumentFile(
                    originalFileName,
                    file.getContentType(),
                    Files.size(target),
                    HexFormat.of().formatHex(digest.digest()),
                    target,
                    "local-upload://" + safePathSegment(tenantId) + "/" + knowledgeBaseId + "/" + ingestionId + "/" + originalFileName
            );
        } catch (java.io.IOException | java.security.NoSuchAlgorithmException exception) {
            throw new IllegalArgumentException("Unable to store uploaded file: " + exception.getMessage(), exception);
        }
    }

    public void delete(StoredDocumentFile storedFile) {
        if (storedFile == null) {
            return;
        }
        try {
            java.nio.file.Files.deleteIfExists(storedFile.path());
        } catch (java.io.IOException exception) {
            throw new IllegalArgumentException(
                    "Unable to delete stored file: " + exception.getMessage(), exception);
        }
    }

    private String safePathSegment(String value) {
        if (value == null || value.isBlank()) {
            return "unknown";
        }
        return value.replaceAll("[^A-Za-z0-9._-]", "_");
    }
}
