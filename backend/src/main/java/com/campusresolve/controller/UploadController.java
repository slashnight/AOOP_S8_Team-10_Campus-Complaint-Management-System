package com.campusresolve.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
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

@RestController
@RequestMapping("/api/uploads")
public class UploadController {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            ".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp",
            ".mp4", ".mov", ".webm", ".mkv", ".avi"
    );

    private final Path uploadDir;

    public UploadController(@Value("${app.uploads.dir:}") String configuredUploadDir) {
        if (configuredUploadDir != null && !configuredUploadDir.isBlank()) {
            this.uploadDir = Paths.get(configuredUploadDir).toAbsolutePath().normalize();
        } else {
            this.uploadDir = (Files.isDirectory(Paths.get("backend"))
                    ? Paths.get("backend/uploads")
                    : Paths.get("uploads")).toAbsolutePath().normalize();
        }
    }

    @PostMapping
    public ResponseEntity<?> uploadMedia(@RequestParam("files") MultipartFile[] files) throws IOException {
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
            String storedName = UUID.randomUUID().toString().substring(0, 8) + "_" + safeName;
            Path target = uploadDir.resolve(storedName).normalize();
            if (!target.startsWith(uploadDir)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Invalid upload target path."));
            }
            Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);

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
}
