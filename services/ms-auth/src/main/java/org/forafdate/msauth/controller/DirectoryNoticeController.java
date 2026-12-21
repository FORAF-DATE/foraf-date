package org.forafdate.msauth.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.forafdate.msauth.directory.DirectoryAuthenticationException;
import org.forafdate.msauth.dto.DirectoryNotice;
import org.forafdate.msauth.service.DirectoryNoticeService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Receives what the directory reports about a staff account. It is not part of the public API: only the internal
 * listener of the load balancer routes to it, and it still demands the shared secret. With no secret configured it
 * does not exist.
 */
@RestController
@RequestMapping("/internal")
public class DirectoryNoticeController {

    static final String SECRET_HEADER = "X-Internal-Secret";

    private final DirectoryNoticeService noticeService;
    private final byte[] secret;

    public DirectoryNoticeController(DirectoryNoticeService noticeService,
                                     @Value("${auth.internal.shared-secret:}") String secret) {
        this.noticeService = noticeService;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    @PostMapping("/directory-notices")
    public ResponseEntity<Void> receive(
            @RequestHeader(value = SECRET_HEADER, required = false) String presented,
            @RequestBody DirectoryNotice notice
    ) {
        if (secret.length == 0) {
            return ResponseEntity.notFound().build();
        }
        if (presented == null
                || !MessageDigest.isEqual(secret, presented.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (notice.event() == null || !hasTarget(notice)) {
            return ResponseEntity.badRequest().build();
        }
        try {
            noticeService.handle(notice);
        } catch (DirectoryAuthenticationException unavailable) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).cacheControl(CacheControl.noStore()).build();
        }
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private static boolean hasTarget(DirectoryNotice notice) {
        String target = notice.event() == DirectoryNotice.Event.GROUP_MEMBER_REMOVED
                ? notice.memberDn() : notice.account();
        return target != null && !target.isBlank();
    }
}
