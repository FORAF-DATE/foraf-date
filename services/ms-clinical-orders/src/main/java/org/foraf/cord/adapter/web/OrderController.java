package org.foraf.cord.adapter.web;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.foraf.cord.domain.ClinicalOrder;
import org.foraf.cord.domain.ExamCode;
import org.foraf.cord.domain.OrderType;
import org.foraf.cord.usecase.Caller;
import org.foraf.cord.usecase.CancelOrder;
import org.foraf.cord.usecase.DownloadOrderDocument;
import org.foraf.cord.usecase.IssueOrder;
import org.foraf.cord.usecase.ManageResultFiles;
import org.foraf.cord.usecase.QueryOrders;
import org.foraf.cord.usecase.ReturnResult;
import org.foraf.cord.usecase.ReviewOrder;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Only receives and delegates. */
@RestController
@RequestMapping("/api/v1/orders")
class OrderController {

    private static final String DOCTOR = "hasRole('OPHTHALMOLOGIST')";
    private static final String PATIENT = "hasRole('PATIENT')";
    private static final String EITHER = "hasAnyRole('PATIENT', 'OPHTHALMOLOGIST')";

    private final IssueOrder issue;
    private final CancelOrder cancel;
    private final ReturnResult returnResult;
    private final ReviewOrder review;
    private final ManageResultFiles files;
    private final QueryOrders queries;
    private final DownloadOrderDocument document;

    OrderController(IssueOrder issue, CancelOrder cancel, ReturnResult returnResult, ReviewOrder review,
                    ManageResultFiles files, QueryOrders queries, DownloadOrderDocument document) {
        this.issue = issue;
        this.cancel = cancel;
        this.returnResult = returnResult;
        this.review = review;
        this.files = files;
        this.queries = queries;
        this.document = document;
    }

    record IssueRequest(@NotNull UUID appointmentId, @NotNull OrderType type, ExamCode examCode,
                        @NotBlank @Size(max = 2000) String description) {
    }

    record CancelRequest(@NotBlank @Size(max = 500) String reason) {
    }

    record ReturnRequest(@NotBlank @Size(max = 500) String reason, @NotNull Long version) {
    }

    record ReviewRequest(@NotNull Long version) {
    }

    record FileRequest(@NotBlank @Size(max = 160) String fileName,
                       @NotBlank @Pattern(regexp = "application/pdf|image/jpeg|image/png") String contentType,
                       @NotNull Long sizeBytes) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(DOCTOR)
    OrderView issue(@RequestHeader("Idempotency-Key") String key, @Valid @RequestBody IssueRequest request,
                    Authentication account) {
        if (key.isBlank() || key.length() > 64) {
            throw new org.foraf.cord.domain.InvalidOrderException("The Idempotency-Key takes 1 to 64 characters");
        }
        ClinicalOrder order = issue.issue(request.appointmentId(), request.type(), request.examCode(),
                request.description().trim(), key, caller(account));
        return view(order.id(), account);
    }

    @GetMapping("/me")
    @PreAuthorize(PATIENT)
    List<OrderView> mine(Authentication account) {
        return queries.own(caller(account)).stream().map(OrderView::of).toList();
    }

    @GetMapping("/pending-review")
    @PreAuthorize(DOCTOR)
    List<OrderView> pendingReview(Authentication account) {
        return queries.pendingReview(caller(account)).stream().map(OrderView::of).toList();
    }

    @GetMapping("/patients/{patientId}")
    @PreAuthorize(DOCTOR)
    List<OrderView> ofPatient(@PathVariable UUID patientId, Authentication account) {
        return queries.ofPatient(patientId, caller(account)).stream().map(OrderView::of).toList();
    }

    @GetMapping("/verify/{code}")
    QueryOrders.Verification verify(@PathVariable String code) {
        return queries.verify(code);
    }

    @GetMapping("/{orderId}")
    @PreAuthorize(EITHER)
    OrderView one(@PathVariable UUID orderId, Authentication account) {
        return view(orderId, account);
    }

    @GetMapping("/{orderId}/pdf")
    @PreAuthorize(EITHER)
    ResponseEntity<byte[]> pdf(@PathVariable UUID orderId, Authentication account) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("order-" + orderId + ".pdf").build().toString())
                .body(document.download(orderId, caller(account)));
    }

    @PostMapping("/{orderId}/files")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(PATIENT)
    ManageResultFiles.Upload upload(@PathVariable UUID orderId, @Valid @RequestBody FileRequest request,
                                    Authentication account) {
        return files.request(orderId, request.fileName().trim(), request.contentType(), request.sizeBytes(),
                caller(account));
    }

    @PostMapping("/{orderId}/files/{fileId}/confirm")
    @PreAuthorize(PATIENT)
    OrderView confirm(@PathVariable UUID orderId, @PathVariable UUID fileId, Authentication account) {
        files.confirm(orderId, fileId, caller(account));
        return view(orderId, account);
    }

    @DeleteMapping("/{orderId}/files/{fileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(PATIENT)
    void remove(@PathVariable UUID orderId, @PathVariable UUID fileId, Authentication account) {
        files.remove(orderId, fileId, caller(account));
    }

    @GetMapping("/{orderId}/files/{fileId}")
    @PreAuthorize(EITHER)
    Map<String, URI> open(@PathVariable UUID orderId, @PathVariable UUID fileId, Authentication account) {
        return Map.of("url", files.open(orderId, fileId, caller(account)));
    }

    @PatchMapping("/{orderId}/review")
    @PreAuthorize(DOCTOR)
    OrderView review(@PathVariable UUID orderId, @Valid @RequestBody ReviewRequest request, Authentication account) {
        review.review(orderId, request.version(), caller(account));
        return view(orderId, account);
    }

    @PatchMapping("/{orderId}/return")
    @PreAuthorize(DOCTOR)
    OrderView sendBack(@PathVariable UUID orderId, @Valid @RequestBody ReturnRequest request,
                       Authentication account) {
        returnResult.returnResult(orderId, request.reason().trim(), request.version(), caller(account));
        return view(orderId, account);
    }

    @PatchMapping("/{orderId}/cancel")
    @PreAuthorize(DOCTOR)
    OrderView cancel(@PathVariable UUID orderId, @Valid @RequestBody CancelRequest request, Authentication account) {
        cancel.cancel(orderId, request.reason().trim(), caller(account));
        return view(orderId, account);
    }

    private OrderView view(UUID orderId, Authentication account) {
        return OrderView.of(queries.one(orderId, caller(account)));
    }

    private static Caller caller(Authentication account) {
        boolean patient = account.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_PATIENT".equals(authority.getAuthority()));
        return new Caller(UUID.fromString(account.getName()), patient,
                ((Jwt) account.getPrincipal()).getTokenValue());
    }
}
