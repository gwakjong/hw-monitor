package com.hwmonitor.turbotest;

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
class TurboTestApiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void insertThenListShouldSucceed() throws Exception {
        mockMvc.perform(post("/api/turbotest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "action": "insert",
                                  "name": "tester",
                                  "phone": "010-1111-2222",
                                  "amount": 1000
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.item.name").value("tester"));

        mockMvc.perform(post("/api/turbotest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "action": "list"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.count").isNumber());
    }
}
