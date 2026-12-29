package com.campusresolve.controller;

import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.repository.ComplaintTicketRepository;
import com.campusresolve.security.JwtAuthenticationFilter.AuthenticatedUser;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Authorized media delivery endpoint replacing the static /uploads/** resource handler (CWE-862).
 * Enforces strict per-ticket ownership, branch-isolation for COMPLAINT_STAFF, and ADMIN override.
 */
@RestController
@RequestMapping("/uploads")
public class MediaAccessController {

    private final UploadController uploadController;
    private final ComplaintTicketRepository ticketRepository;

    public MediaAccessController(UploadController uploadController,
                                 ComplaintTicketRepository ticketRepository) {
        this.uploadController = uploadController;
        this.ticketRepository = ticketRepository;
    }

    @GetMapping("/{filename:.+}")
    public ResponseEntity<Resource> serveAuthorizedMedia(@PathVariable String filename,
                                                         Authentication authentication) throws IOException {
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedUser user)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        Path target = uploadController.resolveSafeFile(filename);
        if (target == null) {
            return ResponseEntity.badRequest().build();
        }

        if (!Files.exists(target) || !Files.isRegularFile(target)) {
            return ResponseEntity.notFound().build();
        }

        if (!isAuthorized(user, filename)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        Resource resource = new UrlResource(target.toUri());
        String detectedType = Files.probeContentType(target);
        MediaType mediaType = (detectedType != null && !detectedType.isBlank())
                ? MediaType.parseMediaType(detectedType)
                : MediaType.APPLICATION_OCTET_STREAM;

        return ResponseEntity.ok()
                .contentType(mediaType)
                .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .body(resource);
    }

    private boolean isAuthorized(AuthenticatedUser user, String filename) {
        String role = user.role() != null ? user.role().toUpperCase() : "";
        if ("ADMIN".equals(role)) {
            return true;
        }

        Long uploaderId = uploadController.getUploaderUserId(filename);
        if (uploaderId != null && Objects.equals(uploaderId, user.userId())) {
            return true;
        }

        String needle = "/uploads/" + filename;
        List<ComplaintTicket> allTickets = ticketRepository.findAll();
        for (ComplaintTicket ticket : allTickets) {
            String attachments = ticket.getAttachmentsJson();
            String proof = ticket.getResolutionProofJson();
            boolean referencesFile = (attachments != null && attachments.contains(needle))
                    || (proof != null && proof.contains(needle));
            if (!referencesFile) {
                continue;
            }

            if ("STUDENT".equals(role) || "TEACHER".equals(role)) {
                if (Objects.equals(ticket.getReporterId(), user.userId())) {
                    return true;
                }
            } else if ("COMPLAINT_STAFF".equals(role)) {
                if (ticket.getBranch() != null
                        && user.branch() != null
                        && !user.branch().isBlank()
                        && ticket.getBranch().trim().equalsIgnoreCase(user.branch().trim())) {
                    return true;
                }
            }
        }
        return false;
    }
}
