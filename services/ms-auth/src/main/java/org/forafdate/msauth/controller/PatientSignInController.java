package org.forafdate.msauth.controller;

import jakarta.validation.Valid;
import org.forafdate.msauth.service.SessionCookie;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.CookieValue;
import org.forafdate.msauth.dto.PatientMeResponse;
import org.forafdate.msauth.dto.PatientSignInRequest;
import org.forafdate.msauth.dto.PatientSignInResponse;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.service.PatientSignInService;
import org.forafdate.msauth.service.SessionService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth/patients")
public class PatientSignInController {

    private final SessionCookie cookie;
    private final PatientSignInService patientSignInService;
    private final SessionService sessionService;

    public PatientSignInController(PatientSignInService patientSignInService,
                                   SessionService sessionService, SessionCookie cookie) {
        this.cookie = cookie;
        this.patientSignInService = patientSignInService;
        this.sessionService = sessionService;
    }

    @PostMapping("/login")
    public ResponseEntity<PatientMeResponse> signIn(
            @Valid @RequestBody PatientSignInRequest request,
            @RequestHeader(value = SessionCookie.REQUEST_HEADER, required = false) String requestHeader
    ) {
        SessionCookie.requireRequestHeader(requestHeader);
        PatientSignInResponse result = patientSignInService.signIn(request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookie.issue(result.token()).toString())
                .body(new PatientMeResponse(result.username()));
    }

    @GetMapping("/me")
    public ResponseEntity<PatientMeResponse> currentPatient(
            @CookieValue(value = SessionCookie.NAME, required = false) String session,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        UserEntity user = sessionService.requireActivePatient(SessionCookie.credential(session, authorization));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new PatientMeResponse(user.getUsername()));
    }
}
