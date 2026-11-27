package com.store.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.UUID;

@Service
public class FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);
    private final Path rootUploadDir;

    public FileStorageService() {
        this.rootUploadDir = Paths.get("uploads", "products").toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.rootUploadDir);
            log.info("Initialized file upload directory at: {}", this.rootUploadDir);
        } catch (IOException e) {
            log.error("Could not initialize upload directory: {}", e.getMessage());
        }
    }

    public String storeFile(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Cannot store empty file");
        }
        String originalFilename = file.getOriginalFilename();
        String extension = ".jpg";
        if (originalFilename != null && originalFilename.contains(".")) {
            String ext = originalFilename.substring(originalFilename.lastIndexOf(".")).toLowerCase();
            if (ext.equals(".png") || ext.equals(".jpeg") || ext.equals(".jpg") || ext.equals(".webp")) {
                extension = ext;
            }
        }
        String filename = UUID.randomUUID().toString() + extension;
        Path targetPath = this.rootUploadDir.resolve(filename);
        try (InputStream inputStream = file.getInputStream()) {
            Files.copy(inputStream, targetPath);
        }
        return "/api/uploads/" + filename;
    }

    public String storeBase64Image(String base64Data) throws IOException {
        if (base64Data == null || base64Data.trim().isEmpty()) {
            throw new IllegalArgumentException("Base64 image data is empty");
        }

        String data = base64Data.trim();
        String extension = ".jpg";
        if (data.startsWith("data:")) {
            int commaIdx = data.indexOf(",");
            if (commaIdx != -1) {
                String meta = data.substring(0, commaIdx);
                if (meta.contains("png")) {
                    extension = ".png";
                } else if (meta.contains("webp")) {
                    extension = ".webp";
                }
                data = data.substring(commaIdx + 1);
            }
        }

        byte[] imageBytes = Base64.getDecoder().decode(data);
        String filename = UUID.randomUUID().toString() + extension;
        Path targetPath = this.rootUploadDir.resolve(filename);
        try (FileOutputStream fos = new FileOutputStream(targetPath.toFile())) {
            fos.write(imageBytes);
        }
        return "/api/uploads/" + filename;
    }

    public byte[] loadBytes(String filenameOrPath) throws IOException {
        Path filePath = resolveFilePath(filenameOrPath);
        if (!Files.exists(filePath)) {
            throw new IOException("File not found: " + filenameOrPath);
        }
        return Files.readAllBytes(filePath);
    }

    public Resource loadAsResource(String filenameOrPath) throws MalformedURLException {
        Path filePath = resolveFilePath(filenameOrPath);
        Resource resource = new UrlResource(filePath.toUri());
        if (resource.exists() && resource.isReadable()) {
            return resource;
        }
        return null;
    }

    private Path resolveFilePath(String filenameOrPath) {
        String cleanName = filenameOrPath;
        if (cleanName.startsWith("/api/uploads/")) {
            cleanName = cleanName.substring("/api/uploads/".length());
        } else if (cleanName.startsWith("uploads/products/")) {
            cleanName = cleanName.substring("uploads/products/".length());
        }
        return this.rootUploadDir.resolve(cleanName).normalize();
    }
}
