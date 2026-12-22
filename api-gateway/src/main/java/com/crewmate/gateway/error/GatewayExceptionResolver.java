package com.crewmate.gateway.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;

/**
 * Maps failures to reach a downstream service, and unrouted paths, to the standard error payload.
 * A resolver is used because proxied routes are functional handlers, which {@code @RestControllerAdvice}
 * does not cover.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GatewayExceptionResolver implements HandlerExceptionResolver {

    private static final Logger log = LoggerFactory.getLogger(GatewayExceptionResolver.class);

    private final ApiErrorWriter errorWriter;

    public GatewayExceptionResolver(ApiErrorWriter errorWriter) {
        this.errorWriter = errorWriter;
    }

    @Override
    public ModelAndView resolveException(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler,
            Exception ex
    ) {
        if (response.isCommitted()) {
            return null;
        }
        if (ex instanceof NoResourceFoundException) {
            return write(request, response, HttpStatus.NOT_FOUND, "The requested resource was not found");
        }
        if (ex instanceof ResourceAccessException) {
            HttpStatus status = toStatus(ex);
            log.warn("Downstream request failed method={} path={} status={} cause={}",
                    request.getMethod(), request.getRequestURI(), status.value(), rootCause(ex).getClass().getSimpleName());
            return write(request, response, status, toMessage(status));
        }
        return null;
    }

    private static HttpStatus toStatus(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConnectException
                    || cause instanceof UnknownHostException
                    || cause instanceof HttpConnectTimeoutException) {
                return HttpStatus.SERVICE_UNAVAILABLE;
            }
            if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
                return HttpStatus.GATEWAY_TIMEOUT;
            }
        }
        return HttpStatus.BAD_GATEWAY;
    }

    private static String toMessage(HttpStatus status) {
        return switch (status) {
            case SERVICE_UNAVAILABLE -> "The service is temporarily unavailable. Please try again later.";
            case GATEWAY_TIMEOUT -> "The service took too long to respond. Please try again later.";
            default -> "The service could not complete the request. Please try again later.";
        };
    }

    private static Throwable rootCause(Throwable ex) {
        Throwable root = ex;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        return root;
    }

    private ModelAndView write(
            HttpServletRequest request,
            HttpServletResponse response,
            HttpStatus status,
            String message
    ) {
        try {
            errorWriter.write(request, response, status, message);
        } catch (IOException ex) {
            log.warn("Could not write gateway error response path={}", request.getRequestURI());
        }
        return new ModelAndView();
    }
}
