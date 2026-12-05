package com.devnotes.api;

import com.devnotes.exception.*;
import jakarta.persistence.OptimisticLockException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiErrorAdvice {

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail onMissing(ResourceNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "Resource Not Found", ex.getMessage());
    }

    @ExceptionHandler(ForbiddenOperationException.class)
    public ProblemDetail onForbidden(ForbiddenOperationException ex) {
        return problem(HttpStatus.FORBIDDEN, "Forbidden", ex.getMessage());
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public ProblemDetail onBadCredentials(InvalidCredentialsException ex) {
        return problem(HttpStatus.UNAUTHORIZED, "Authentication Failed", ex.getMessage());
    }

    @ExceptionHandler(PreconditionRequiredException.class)
    public ProblemDetail onMissingPrecondition(PreconditionRequiredException ex) {
        return problem(HttpStatus.PRECONDITION_REQUIRED, "Precondition Required", ex.getMessage());
    }

    @ExceptionHandler({
            PreconditionFailedException.class,
            ObjectOptimisticLockingFailureException.class,
            OptimisticLockException.class
    })
    public ProblemDetail onVersionConflict(RuntimeException ex) {
        String detail = ex instanceof PreconditionFailedException
                ? ex.getMessage()
                : "Note was modified concurrently; re-fetch the latest ETag and retry";
        return problem(HttpStatus.PRECONDITION_FAILED, "Precondition Failed", detail);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail onValidationFailure(MethodArgumentNotValidException ex) {
        ProblemDetail body = problem(HttpStatus.BAD_REQUEST, "Validation Failed", "One or more fields are invalid");
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError err : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(err.getField(), err.getDefaultMessage());
        }
        body.setProperty("errors", fieldErrors);
        return body;
    }

    private ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setTitle(title);
        return pd;
    }
}
