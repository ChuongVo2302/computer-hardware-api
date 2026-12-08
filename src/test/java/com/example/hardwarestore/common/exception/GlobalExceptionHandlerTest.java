package com.example.hardwarestore.common.exception;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Errors that cannot be produced on demand over HTTP (races between two requests, bugs).
 * The rest of the handler is exercised through the ITs, e.g. {@code ErrorResponseIT}.
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/register");

    @Test
    void uniqueIndexViolation_becomes409WithoutDatabaseDetails() {
        var ex = new DataIntegrityViolationException("could not execute statement",
                new SQLException("duplicate key value violates unique constraint \"uk_users_email\""));

        ResponseEntity<ErrorResponse> response = handler.handleDataIntegrity(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().message())
                .isEqualTo("The request conflicts with existing data")
                .doesNotContain("uk_users_email");
        assertThat(response.getBody().path()).isEqualTo("/api/v1/auth/register");
    }

    @Test
    void lostOptimisticLock_becomes409AskingToRetry() {
        var ex = new ObjectOptimisticLockingFailureException(Object.class, 42L);

        ResponseEntity<ErrorResponse> response = handler.handleOptimisticLock(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().message()).contains("try again");
    }

    @Test
    void unexpectedException_becomes500WithoutLeakingTheCause() {
        var ex = new IllegalStateException("NullPointer in OrderService line 123, password=hunter2");

        ResponseEntity<ErrorResponse> response = handler.handleUnexpected(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody().message()).isEqualTo("An unexpected error occurred");
        assertThat(response.getBody().fieldErrors()).isEmpty();
    }

    @Test
    void accessDeniedInsideController_becomes403() {
        ResponseEntity<ErrorResponse> response = handler.handleAccessDenied(new AccessDeniedException("no"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody().status()).isEqualTo(403);
        assertThat(response.getBody().error()).isEqualTo("Forbidden");
    }
}
