package dev.mmatokovic.pantrio.infra.error;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import dev.mmatokovic.pantrio.domain.exception.ConflictException;
import dev.mmatokovic.pantrio.domain.exception.NoSuchElementFoundException;
import dev.mmatokovic.pantrio.domain.product.ProductLookupException;
import dev.mmatokovic.pantrio.domain.product.ProductLookupException.ReasonEnum;
import jakarta.persistence.EntityNotFoundException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.server.ResponseStatusException;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

class ErrorHandlerShould {

    @Test
    void handleNotFound_return404WithExceptionMessage() {
        var errorHandler = new ErrorHandler();

        var response = errorHandler.handleNotFound(new EntityNotFoundException("Item 1 not found"), new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(404, "Item 1 not found", null)));
    }

    @Test
    void handleNotFound_return404WithDefaultMessage_whenExceptionHasNoMessage() {
        var errorHandler = new ErrorHandler();

        var response = errorHandler.handleNotFound(new NoSuchElementFoundException(null), new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(404, "Resource not found", null)));
    }

    @Test
    void handleConflictException_return409WithExceptionMessage() {
        var errorHandler = new ErrorHandler();

        var response = errorHandler.handleConflictException(
            new ConflictException("Storage with name Fridge already exists"), new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse(409, "Storage with name Fridge already exists", null)));
    }

    @Test
    void handleDataIntegrityViolation_mapKnownConstraintToMessage() {
        var errorHandler = new ErrorHandler();
        var cause = new ConstraintViolationException("unique constraint violated", new SQLException("ORA-00001"), "PANTRIO.IDX_STORAGE_NAME");

        var response = errorHandler.handleDataIntegrityViolation(
            new DataIntegrityViolationException("could not execute statement", cause), new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse(409, "Storage with this name already exists", null)));
    }

    @Test
    void handleDataIntegrityViolation_mapConstraintToMessage_whenSchemaIsNotPantrio() {
        var errorHandler = new ErrorHandler();
        var cause = new ConstraintViolationException("unique constraint violated", new SQLException("ORA-00001"), "PANTRIO_TEST.IDX_ITEMS_BARCODE");

        var response = errorHandler.handleDataIntegrityViolation(
            new DataIntegrityViolationException("could not execute statement", cause), new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse(409, "Item with same barcode already exists", null)));
    }

    @Test
    void handleDataIntegrityViolation_reportStockStillPresent_whenParentIsDeletedWithChildren() {
        var errorHandler = new ErrorHandler();
        var cause = new ConstraintViolationException(
            "integrity constraint violated - child record found", new SQLException("ORA-02292", "23000", 2292), "PANTRIO.FK_ITEM_INSTANCE_ITEM");

        var response = errorHandler.handleDataIntegrityViolation(
            new DataIntegrityViolationException("could not execute statement", cause), new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse(409, "Item is still stocked in a storage", null)));
    }

    @Test
    void handleDataIntegrityViolation_reportMissingParent_whenForeignKeyCannotBeInserted() {
        var errorHandler = new ErrorHandler();
        var cause = new ConstraintViolationException(
            "integrity constraint violated - parent key not found",
            new SQLException("ORA-02291", "23000", 2291), "PANTRIO.FK_ITEM_INSTANCE_ITEM");

        var response = errorHandler.handleDataIntegrityViolation(
            new DataIntegrityViolationException("could not execute statement", cause), new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse(409, "Referenced item does not exist", null)));
    }

    @Test
    void handleOptimisticLockingFailure_return409() {
        var errorHandler = new ErrorHandler();

        var response = errorHandler.handleOptimisticLockingFailure(
            new OptimisticLockingFailureException("Row was updated by another transaction"), new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse(409, "Resource was modified concurrently, reload it and try again", null)));
    }

    @Test
    void handleProductLookupFailure_return503_whenProviderIsAtCapacity() {
        var errorHandler = new ErrorHandler();

        var response = errorHandler.handleProductLookupFailure(
            new ProductLookupException(ReasonEnum.CAPACITY, "Concurrency limit reached"), new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
            .body(new ErrorResponse(503, "External service is busy, try again later", null)));
    }

    @Test
    void handleDataIntegrityViolation_returnGenericMessage_whenCauseIsNotAConstraintViolation() {
        var errorHandler = new ErrorHandler();

        var response = errorHandler.handleDataIntegrityViolation(
            new DataIntegrityViolationException("value too large"), new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse(409, "Data integrity violation", null)));
    }

    @Test
    void handleProductLookupFailure_return502_whenProviderFails() {
        var errorHandler = new ErrorHandler();

        var response = errorHandler.handleProductLookupFailure(
            new ProductLookupException(ReasonEnum.PROVIDER_FAILURE, "Provider failed"), new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.BAD_GATEWAY)
            .body(new ErrorResponse(502, "External service returned an error", null)));
    }

    @Test
    void handleProductLookupFailure_return503_whenProviderIsUnreachable() {
        var errorHandler = new ErrorHandler();

        var response = errorHandler.handleProductLookupFailure(
            new ProductLookupException(ReasonEnum.UNREACHABLE, "Connection refused"), new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
            .body(new ErrorResponse(503, "External service is unreachable", null)));
    }

    @Test
    void handleProductLookupFailure_return500WithoutExposingUnexpectedDetails() {
        var errorHandler = new ErrorHandler();

        var response = errorHandler.handleProductLookupFailure(
            new ProductLookupException(ReasonEnum.UNEXPECTED, "Provider details"), new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(new ErrorResponse(500, "Something went wrong", null)));
    }

    @Test
    void handleGlobalException_return500WithoutLoggingRequestOrOriginalException() {
        var errorHandler = new ErrorHandler();
        var request = new MockHttpServletRequest("GET", "/private-path-marker");
        var logger = (Logger) LoggerFactory.getLogger(ErrorHandler.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            var response = errorHandler.handleGlobalException(new IllegalStateException("secret detail"), new ServletWebRequest(request));

            assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse(500, "Something went wrong", null)));
            assertThat(appender.list).singleElement().satisfies(event -> {
                assertThat(event.getFormattedMessage()).isEqualTo("Request failed");
                assertThat(event.getThrowableProxy()).isNull();
                assertThat(event.getKeyValuePairs()).extracting(pair -> pair.key)
                    .containsExactly("http.response.status_code", "error.type", "log.origin.function", "log.origin.file.line");
                assertThat(event.getKeyValuePairs()).extracting(pair -> pair.value)
                    .doesNotContain("secret detail", "/private-path-marker");
            });
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void handleExceptionInternal_mapSpringProblemDetailToErrorResponse() {
        var errorHandler = new ErrorHandler();
        var problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.METHOD_NOT_ALLOWED, "Method 'PATCH' is not supported.");

        var response = errorHandler.handleExceptionInternal(new IllegalStateException("unsupported"), problemDetail, new HttpHeaders(),
            HttpStatus.METHOD_NOT_ALLOWED, new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
            .body(new ErrorResponse(405, "Method 'PATCH' is not supported.", null)));
    }

    @Test
    void handleExceptionInternal_useExceptionReason_whenProblemDetailHasNoDetail() {
        var errorHandler = new ErrorHandler();

        var response = errorHandler.handleExceptionInternal(new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid API version: '2.0.0'."),
            ProblemDetail.forStatus(HttpStatus.BAD_REQUEST), new HttpHeaders(), HttpStatus.BAD_REQUEST, new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(new ErrorResponse(400, "Invalid API version: '2.0.0'.", null)));
    }

    @Test
    void handleExceptionInternal_returnGenericErrorResponse_whenBodyIsMissing() {
        var errorHandler = new ErrorHandler();

        var response = errorHandler.handleExceptionInternal(new IllegalStateException("unsupported"), null, new HttpHeaders(),
            HttpStatus.BAD_REQUEST, new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(response).isEqualTo(ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(new ErrorResponse(400, "An unexpected error occurred", null)));
    }
}
