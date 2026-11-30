package org.forafdate.mspatients.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Comparator;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import tools.jackson.databind.DatabindException;

@RestControllerAdvice
public class ProfileExceptionHandler {

    @ExceptionHandler(ProfileRequestException.class)
    public ResponseEntity<ApiError> handleProfileRequest(ProfileRequestException exception) {
        return ResponseEntity.status(exception.status()).cacheControl(CacheControl.noStore())
                .body(new ApiError(exception.getMessage(), exception.field()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException exception) {
        ApiError error = exception.getBindingResult().getFieldErrors().stream()
                .min(Comparator.comparing(FieldError::getField))
                .map(field -> new ApiError(field.getDefaultMessage(), field.getField()))
                .orElse(new ApiError("MALFORMED_REQUEST", null));
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(error);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleMalformedRequest(HttpMessageNotReadableException exception) {
        if (exception.getMostSpecificCause() instanceof ProfileRequestException profileException) {
            return handleProfileRequest(profileException);
        }
        if (exception.getCause() instanceof DatabindException mapping && !mapping.getPath().isEmpty()) {
            String field = mapping.getPath().getFirst().getPropertyName();
            if (field != null) {
                return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                        .body(new ApiError("INVALID_FIELD", field));
            }
        }
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                .body(new ApiError("MALFORMED_REQUEST", null));
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ApiError(String code, String field) {
    }
}
