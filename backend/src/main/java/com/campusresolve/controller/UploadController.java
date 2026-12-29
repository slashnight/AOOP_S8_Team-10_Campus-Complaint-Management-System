package com.campusresolve.controller;

import com.campusresolve.security.JwtAuthenticationFilter.AuthenticatedUser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/uploads")
public class UploadController {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            ".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp",
            ".mp4", ".mov", ".webm", ".mkv", ".avi"
    );

    private static final int MAX_TRACKED_UPLOAD_OWNERS = 10_000;

    private final Path uploadDir;
    private final Map<String, Long> pendingUploadOwners = new ConcurrentHashMap<>();

    public UploadController(@Value("${app.uploads.dir:}") String configuredUploadDir) {
        if (configuredUploadDir != null && !configuredUploadDir.isBlank()) {
            this.uploadDir = Paths.get(configuredUploadDir).toAbsolutePath().normalize();
        } else {
            this.uploadDir = (Files.isDirectory(Paths.get("backend"))
                    ? Paths.get("backend/uploads")
                    : Paths.get("uploads")).toAbsolutePath().normalize();
        }
    }

    public Path resolveSafeFile(String filename) {
        if (filename == null || filename.isBlank()
                || filename.contains("..")
                || filename.contains("/")
                || filename.contains("\\")
                || filename.indexOf('\0') >= 0) {
            return null;
        }
        Path candidate = uploadDir.resolve(filename).normalize();
        if (!candidate.startsWith(uploadDir)) {
            return null;
        }
        return candidate;
    }

    public Long getUploaderUserId(String filename) {
        return filename == null ? null : pendingUploadOwners.get(filename);
    }

    private void recordUploader(String storedName, Long userId) {
        if (storedName == null || userId == null) return;
        if (pendingUploadOwners.size() >= MAX_TRACKED_UPLOAD_OWNERS) {
            pendingUploadOwners.clear();
        }
        pendingUploadOwners.put(storedName, userId);
    }

    @PostMapping
    public ResponseEntity<?> uploadMedia(@RequestParam("files") MultipartFile[] files,
                                         Authentication authentication) throws IOException {
        Long uploaderId = (authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user)
                ? user.userId()
                : null;
        if (files == null || files.length == 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "Please select at least one image or video file."));
        }

        Files.createDirectories(uploadDir);
        List<Map<String, String>> uploaded = new ArrayList<>();

        for (MultipartFile file : files) {
            if (file.isEmpty()) continue;
            String original = file.getOriginalFilename() != null ? file.getOriginalFilename() : "attachment";
            if (original.contains("..") || original.indexOf('\0') >= 0) {
                return ResponseEntity.badRequest().body(Map.of("error", "Invalid filename."));
            }

            int dotIdx = original.lastIndexOf('.');
            String ext = dotIdx >= 0 ? original.substring(dotIdx).toLowerCase(Locale.ROOT) : "";
            if (!ALLOWED_EXTENSIONS.contains(ext)) {
                return ResponseEntity.badRequest().body(Map.of(
                        "errorCode", "UNSAFE_UPLOAD_REJECTED",
                        "error", "Unsupported or unsafe file type '" + ext + "'. Only image and video evidence files are permitted."
                ));
            }

            String safeName = original.replaceAll("[^a-zA-Z0-9._-]", "_");
            if (hasDangerousContentPrefix(file)) {
                return ResponseEntity.badRequest().body(Map.of(
                        "errorCode", "UNSAFE_UPLOAD_REJECTED",
                        "error", "File content rejected: executable or script signatures are not permitted inside media uploads."
                ));
            }
            String storedName = UUID.randomUUID().toString().replace("-", "") + "_" + safeName;
            Path target = uploadDir.resolve(storedName).normalize();
            if (!target.startsWith(uploadDir)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Invalid upload target path."));
            }
            Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
            recordUploader(storedName, uploaderId);

            String contentType = file.getContentType() != null ? file.getContentType().toLowerCase(Locale.ROOT) : "";
            boolean isVideo = contentType.startsWith("video/")
                    || ext.equals(".mp4")
                    || ext.equals(".mov")
                    || ext.equals(".webm")
                    || ext.equals(".mkv")
                    || ext.equals(".avi");

            double mb = file.getSize() / (1024.0 * 1024.0);
            String sizeLabel = mb >= 1.0
                    ? String.format("%.1f MB", mb)
                    : String.format("%.1f KB", Math.max(1.0, file.getSize() / 1024.0));

            Map<String, String> item = new LinkedHashMap<>();
            item.put("name", original);
            item.put("size", sizeLabel);
            item.put("type", isVideo ? "video" : "photo");
            item.put("label", original);
            item.put("previewUrl", "/uploads/" + storedName);
            uploaded.add(item);
        }

        if (uploaded.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Uploaded files were empty."));
        }

        return ResponseEntity.ok(uploaded);
    }

    /**
     * Rejects disguised scripts, HTML/SVG XSS payloads, and native executable headers even when renamed to .png/.jpg/.mp4.
     */
    private boolean hasDangerousContentPrefix(MultipartFile file) throws IOException {
        byte[] header = new byte[64];
        int read;
        try (InputStream in = file.getInputStream()) {
            read = in.read(header);
        }
        if (read <= 0) return false;
        // Windows PE executable ("MZ") or Linux ELF ("\x7FELF")
        if (read >= 2 && header[0] == 'M' && header[1] == 'Z') return true;
        if (read >= 4 && header[0] == 0x7F && header[1] == 'E' && header[2] == 'L' && header[3] == 'F') return true;
        // Shell script shebang ("#!")
        if (read >= 2 && header[0] == '#' && header[1] == '!') return true;
        // Active markup / script payloads disguised as image/video
        String prefix = new String(header, 0, read, StandardCharsets.ISO_8859_1).trim().toLowerCase(Locale.ROOT);
        return prefix.startsWith("<script")
                || prefix.startsWith("<?php")
                || prefix.startsWith("<html")
                || prefix.startsWith("<!doctype html")
                || prefix.startsWith("<svg")
                || prefix.startsWith("<%")
                || prefix.startsWith("<?jsp");
    }
}
