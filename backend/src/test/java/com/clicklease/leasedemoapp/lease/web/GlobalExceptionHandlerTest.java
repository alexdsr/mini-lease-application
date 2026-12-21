package com.clicklease.leasedemoapp.lease.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;

import static org.assertj.core.api.Assertions.assertThat;

/** Catch-all: generic 500 body and a log line with no exception message. */
@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void unexpectedErrorIsGeneric500WithoutMessage(CapturedOutput output) {
        RuntimeException ex = new IllegalStateException("boom for 12-3456789",
                new RuntimeException("cause mentions 12-3456789"));

        ResponseEntity<ErrorsResponse> response = handler.unexpected(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody().errors()).containsExactly(
                new ErrorsResponse.FieldMessage(null, GlobalExceptionHandler.UNEXPECTED));
        assertThat(output.getAll()).contains("IllegalStateException").doesNotContain("12-3456789");
    }

    @Test
    void springHttpErrorsKeepTheirStatus() {
        ResponseEntity<ErrorsResponse> response =
                handler.unexpected(new HttpRequestMethodNotSupportedException("DELETE"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
    }
}
