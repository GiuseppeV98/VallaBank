package com.vallabank.backend.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;

import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(
        assignableTypes = {
                CustomerOnboardingController.class,
                CustomerPasswordController.class
        }
)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityRequestExceptionHandler {

    // =====================================================
    // 1. LOGGER
    // =====================================================

    private static final Logger LOG =
            LoggerFactory.getLogger(
                    SecurityRequestExceptionHandler.class
            );

    // =====================================================
    // 2. ERRORI DI VALIDAZIONE
    // =====================================================

    @ExceptionHandler(
            MethodArgumentNotValidException.class
    )
    public ResponseEntity<Void> handleValidationError() {

        LOG.warn(
                "Richiesta di sicurezza non valida: "
                + "validazione fallita"
        );

        return ResponseEntity.badRequest().build();
    }

    // =====================================================
    // 3. CORPO DELLA RICHIESTA NON LEGGIBILE
    // =====================================================

    @ExceptionHandler(
            HttpMessageNotReadableException.class
    )
    public ResponseEntity<Void> handleUnreadableRequest() {

        LOG.warn(
                "Richiesta di sicurezza non valida: "
                + "corpo non leggibile"
        );

        return ResponseEntity.badRequest().build();
    }
}