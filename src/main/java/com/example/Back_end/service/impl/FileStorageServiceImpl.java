package com.example.Back_end.service.impl;
import com.example.Back_end.exception.InvalidFileException;
import com.example.Back_end.service.FileStorageService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class FileStorageServiceImpl implements FileStorageService {
    private static final long MAX_SIZE = 2 * 1024 * 1024;
    private static final Map<String, String> CONTENT_TYPES = Map.of("image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");
    private final Path root;
    public FileStorageServiceImpl(@Value("${file.upload-dir:uploads}") String uploadDir) { this.root = Path.of(uploadDir).toAbsolutePath().normalize(); }
    @Override public String storeProfileImage(MultipartFile file) {
        if (file == null || file.isEmpty()) return null;
        if (file.getSize() > MAX_SIZE) throw new InvalidFileException("Image must be 2 MB or smaller");
        String expectedExtension = CONTENT_TYPES.get(file.getContentType());
        if (expectedExtension == null) throw new InvalidFileException("Only JPEG, PNG, and WEBP images are allowed");
        try {
            byte[] bytes = file.getBytes(); String actualExtension = extensionFromSignature(bytes);
            if (actualExtension == null || !actualExtension.equals(expectedExtension)) throw new InvalidFileException("Image content does not match its declared type");
            Path directory = root.resolve("profile-images").normalize();
            if (!directory.startsWith(root)) throw new InvalidFileException("Invalid file path");
            Files.createDirectories(directory);
            String name = UUID.randomUUID() + "." + actualExtension;
            Path destination = directory.resolve(name).normalize();
            if (!destination.startsWith(directory)) throw new InvalidFileException("Invalid file path");
            Files.copy(file.getInputStream(), destination, StandardCopyOption.REPLACE_EXISTING);
            return "profile-images/" + name;
        } catch (IOException ex) { throw new InvalidFileException("Could not store image"); }
    }
    @Override public void delete(String relativePath) {
        if (relativePath == null) return;
        try { Path file = root.resolve(relativePath).normalize(); if (file.startsWith(root)) Files.deleteIfExists(file); } catch (IOException ignored) { }
    }
    private String extensionFromSignature(byte[] b) {
        if (b.length >= 3 && (b[0] & 255) == 255 && (b[1] & 255) == 216 && (b[2] & 255) == 255) return "jpg";
        if (b.length >= 8 && (b[0]&255)==137 && b[1]==80 && b[2]==78 && b[3]==71 && b[4]==13 && b[5]==10 && b[6]==26 && b[7]==10) return "png";
        if (b.length >= 12 && b[0]=='R' && b[1]=='I' && b[2]=='F' && b[3]=='F' && b[8]=='W' && b[9]=='E' && b[10]=='B' && b[11]=='P') return "webp";
        return null;
    }
}
