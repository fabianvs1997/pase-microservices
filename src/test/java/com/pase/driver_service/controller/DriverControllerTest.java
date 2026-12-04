package com.pase.driver_service.controller;

import com.pase.driver_service.dto.DriverCreateRequest;
import com.pase.driver_service.dto.DriverResponse;
import com.pase.driver_service.dto.PageResponse;
import com.pase.driver_service.exception.DuplicateResourceException;
import com.pase.driver_service.service.DriverService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests de la capa web de {@link DriverController} con MockMvc: el servicio está simulado y los
 * filtros desactivados, así que se prueban el mapeo HTTP, la validación y el formato de los errores.
 */
@WebMvcTest(DriverController.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
class DriverControllerTest {

    private static final String DRIVERS = "/api/v1/drivers";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private DriverService driverService;

    /** Un alta válida responde 201 con la cabecera {@code Location} y {@code active=true} por defecto. */
    @Test
    void createReturns201() throws Exception {
        DriverResponse created = new DriverResponse(UUID.randomUUID(), "Ana", "LIC-12345", true);
        when(driverService.createDriver(new DriverCreateRequest("Ana", "LIC-12345", null))).thenReturn(created);

        mvc.perform(post(DRIVERS).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Ana", "licenseNumber": "LIC-12345"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith(DRIVERS + "/" + created.id())))
                .andExpect(jsonPath("$.active").value(true));
    }

    /** Una licencia con formato inválido responde 400 con el campo en {@code errors[]} y no llega al servicio. */
    @Test
    void invalidLicenseNumberReturns400() throws Exception {
        mvc.perform(post(DRIVERS).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Ana", "licenseNumber": "a b"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("licenseNumber"));
        verifyNoInteractions(driverService);
    }

    /** Los mensajes de error salen en español aunque el cliente pida otro idioma. */
    @Test
    void validationMessagesAreInSpanishRegardlessOfAcceptLanguage() throws Exception {
        mvc.perform(post(DRIVERS).contentType(MediaType.APPLICATION_JSON)
                        .header("Accept-Language", "en")
                        .content("""
                                {"name": "", "licenseNumber": "LIC-12345"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("La validación de la petición falló: 1 campo(s) no válido(s)"))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].message").value("no debe estar vacío"));
    }

    /** Un JSON con la sintaxis rota responde 400 indicando que el cuerpo no es un JSON válido. */
    @Test
    void malformedJsonReturns400() throws Exception {
        mvc.perform(post(DRIVERS).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Ana\", "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("El cuerpo de la petición no es un JSON válido"));
        verifyNoInteractions(driverService);
    }

    /** Un campo con un valor del tipo incorrecto responde 400 indicando el campo y el tipo esperado. */
    @Test
    void wrongFieldTypeReturns400WithFieldName() throws Exception {
        mvc.perform(post(DRIVERS).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Ana", "licenseNumber": "LIC-12345", "active": "quizás"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("El campo 'active' tiene un valor no válido 'quizás'; se esperaba Boolean"));
        verifyNoInteractions(driverService);
    }

    /** Sin cuerpo responde 400 indicando que falta. */
    @Test
    void missingBodyReturns400() throws Exception {
        mvc.perform(post(DRIVERS).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Falta el cuerpo de la petición o no se puede leer"));
        verifyNoInteractions(driverService);
    }

    /** Una licencia repetida responde 409 con el código {@code DRIVER_ALREADY_EXISTS}. */
    @Test
    void duplicateLicenseNumberReturns409() throws Exception {
        when(driverService.createDriver(any()))
                .thenThrow(new DuplicateResourceException("Driver", "licenseNumber", "LIC-12345"));

        mvc.perform(post(DRIVERS).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Ana", "licenseNumber": "LIC-12345"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DRIVER_ALREADY_EXISTS"))
                .andExpect(jsonPath("$.detail").value("Ya existe un Driver con licenseNumber 'LIC-12345'"));
    }

    /** El listado responde 200 con la página que devuelve el servicio. */
    @Test
    void listReturnsActiveDrivers() throws Exception {
        when(driverService.listActiveDrivers(any())).thenReturn(new PageResponse<>(
                List.of(new DriverResponse(UUID.randomUUID(), "Ana", "LIC-12345", true)), 0, 20, 1, 1));

        mvc.perform(get(DRIVERS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].active").value(true));
    }
}
