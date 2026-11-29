package org.forafdate.mspatients.error;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ProfileExceptionHandler {

    @ExceptionHandler(ProfileRequestException.class)
    public ResponseEntity<ApiError> handleProfileRequest(ProfileRequestException exception) {
        return ResponseEntity.status(exception.status()).cacheControl(CacheControl.noStore())
                .body(new ApiError(exception.getMessage()));
    }

    public record ApiError(String code) {
    }
}
