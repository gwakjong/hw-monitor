package com.hwmonitor.usertest;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class UserTestApiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void monitorStatusReturnsConfiguredPaths() throws Exception {
        mockMvc.perform(get("/api/usertest/monitor-status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pageUrl").value("http://localhost:18080/usertest"))
                .andExpect(jsonPath("$.targetUrl").value("http://localhost:18080/api/usertest/mixed"));
    }

    @Test
    void echoReturnsPayload() throws Exception {
        mockMvc.perform(post("/api/usertest/echo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userName": "tester",
                                  "message": "hello"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OK"))
                .andExpect(jsonPath("$.userName").value("tester"))
                .andExpect(jsonPath("$.message").value("hello"));
    }
}
