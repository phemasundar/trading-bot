package com.hemasundar.api;

import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.apache.catalina.connector.ClientAbortException;
import org.springframework.core.MethodParameter;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class GlobalApiExceptionHandlerTest {

    private GlobalApiExceptionHandler handler;
    private MockMvc faviconMockMvc;

    @BeforeMethod
    public void setUp() {
        handler = new GlobalApiExceptionHandler();
        faviconMockMvc = MockMvcBuilders.standaloneSetup(new FaviconController())
                .setControllerAdvice(handler)
                .build();
    }

    @Test
    public void testHandleNoResourceFoundReturns404() {
        NoResourceFoundException ex = new NoResourceFoundException(HttpMethod.GET, "favicon.ico");
        ResponseEntity<Map<String, String>> response = handler.handleNoResourceFound(ex);
        assertEquals(response.getStatusCode(), HttpStatus.NOT_FOUND);
        assertTrue(response.getBody().get("error").contains("favicon.ico"));
    }

    @Test
    public void testHandleBadRequestReturns400() {
        HttpMessageNotReadableException ex = new HttpMessageNotReadableException(
                "Malformed JSON",
                new MockHttpInputMessage("{}".getBytes(StandardCharsets.UTF_8)));
        ResponseEntity<Map<String, String>> response = handler.handleBadRequest(ex);
        assertEquals(response.getStatusCode(), HttpStatus.BAD_REQUEST);
        assertTrue(response.getBody().get("error").contains("Malformed JSON"));
    }

    @Test
    public void testHandleMethodNotSupportedReturns405() {
        HttpRequestMethodNotSupportedException ex = new HttpRequestMethodNotSupportedException("DELETE");
        ResponseEntity<Map<String, String>> response = handler.handleMethodNotSupported(ex);
        assertEquals(response.getStatusCode(), HttpStatus.METHOD_NOT_ALLOWED);
        assertTrue(response.getBody().get("error").contains("DELETE"));
    }

    @Test
    public void testHandleErrorResponsePreservesStatusCode() {
        ErrorResponseException ex = new ErrorResponseException(HttpStatus.CONFLICT);
        ResponseEntity<Map<String, String>> response = handler.handleErrorResponse(ex);
        assertEquals(response.getStatusCode(), HttpStatus.CONFLICT);
    }

    @Test
    public void testStandardHandlersReturnExpectedStatuses() {
        assertEquals(handler.handleIllegalArgument(new IllegalArgumentException("bad arg")).getStatusCode(),
                HttpStatus.BAD_REQUEST);
        assertEquals(handler.handleIllegalState(new IllegalStateException("offline")).getStatusCode(),
                HttpStatus.SERVICE_UNAVAILABLE);
        assertEquals(handler.handleIOException(new IOException("disk fail")).getStatusCode(),
                HttpStatus.INTERNAL_SERVER_ERROR);
        handler.handleClientAbort(new ClientAbortException("Connection reset by peer"));
        assertEquals(handler.handleGenericException(new RuntimeException("boom")).getStatusCode(),
                HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    public void testHandleValidationExceptionsReturn400() throws Exception {
        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new Object(), "req");
        binding.addError(new FieldError("req", "strategyType", "strategyType is required"));
        MethodParameter param = new MethodParameter(Object.class.getMethod("toString"), -1);
        ResponseEntity<Map<String, String>> argRes =
                handler.handleMethodArgumentNotValid(new MethodArgumentNotValidException(param, binding));
        assertEquals(argRes.getStatusCode(), HttpStatus.BAD_REQUEST);
        assertTrue(argRes.getBody().get("error").contains("strategyType is required"));

        HandlerMethodValidationException hmEx = org.mockito.Mockito.mock(HandlerMethodValidationException.class);
        DefaultMessageSourceResolvable errMsg =
                new DefaultMessageSourceResolvable(new String[]{"NotBlank"}, null, "screenerType is required");
        org.mockito.Mockito.doReturn(java.util.List.of(errMsg)).when(hmEx).getAllErrors();
        ResponseEntity<Map<String, String>> hmRes = handler.handleHandlerMethodValidation(hmEx);
        assertEquals(hmRes.getStatusCode(), HttpStatus.BAD_REQUEST);
        assertEquals(hmRes.getBody().get("error"), "screenerType is required");
    }

    @Test
    public void testFaviconEndpointReturnsNoContent() throws Exception {
        faviconMockMvc.perform(get("/favicon.ico").accept(MediaType.ALL))
                .andExpect(status().isNoContent())
                .andExpect(header().exists("Cache-Control"));
    }
}
