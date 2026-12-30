package com.example.demo.exception;

import com.example.demo.controller.TaskController;
import com.example.demo.service.TaskService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(TaskController.class)
class ApiExceptionHandlerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    TaskService service;

    @Test
    void invalidRequestsReturnBadRequest() throws Exception {

        mvc.perform(post("/tasks")
                        .contentType("application/json")
                        .content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code")
                        .value("BAD_REQUEST"));

        mvc.perform(get("/tasks?status=pending&size=0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Invalid parameter: size"));
    }

    @Test
    void preserveTaskErrors() throws Exception {

        when(service.get("missing"))
                .thenThrow(new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Task not found"
                ));

        mvc.perform(get("/tasks/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message")
                        .value("Task not found"));
    }

    @Test
    void hideInternalDetails() throws Exception {

        when(service.get("busy"))
                .thenThrow(new DataAccessResourceFailureException(
                        "internal"
                ));

        when(service.get("error"))
                .thenThrow(new IllegalStateException("internal"));

        mvc.perform(get("/tasks/busy"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message")
                        .value("Database temporarily unavailable"));

        mvc.perform(get("/tasks/error"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message")
                        .value("Internal server error"));
    }
}

