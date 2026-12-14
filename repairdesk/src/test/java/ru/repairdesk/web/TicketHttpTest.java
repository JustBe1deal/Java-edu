package ru.repairdesk.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
class TicketHttpTest {
    @Autowired
    private MockMvc mvc;

    @Test
    void createsReadsAndChangesTicket() throws Exception {
        MvcResult created = mvc.perform(post("/tickets").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"deviceName":"Phone","issueDescription":"Broken screen"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.priority").value("NORMAL"))
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.dueAt").exists())
                .andReturn();
        String location = created.getResponse().getHeader("Location");
        mvc.perform(get(location)).andExpect(status().isOk())
                .andExpect(jsonPath("$.deviceName").value("Phone"));
        mvc.perform(patch(location + "/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\",\"technicianId\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.technicianId").value(1))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        mvc.perform(get("/reports/workload")).andExpect(status().isOk())
                .andExpect(jsonPath("$.byStatus.RECEIVED").exists())
                .andExpect(jsonPath("$.overdueCount").exists());
    }

    @Test
    void returnsProblemCodes() throws Exception {
        mvc.perform(post("/tickets").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deviceName\":\"  \",\"issueDescription\":\"Broken\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(get("/tickets/9223372036854775807"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TICKET_NOT_FOUND"));
        MvcResult created = mvc.perform(post("/tickets").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deviceName\":\"Laptop\",\"issueDescription\":\"Broken\"}"))
                .andExpect(status().isCreated()).andReturn();
        mvc.perform(patch(created.getResponse().getHeader("Location") + "/status")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ISSUED\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{", "{}", "{\"status\":\"LOST\"}", "{\"status\":1}",
            "{\"status\":\"IN_PROGRESS\"}", "{\"status\":\"READY\",\"resolution\":\"  \"}"
    })
    void invalidPatchTakesPrecedenceOverMissingTicket(String body) throws Exception {
        mvc.perform(patch("/tickets/9999/status").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void rejectsUnknownFiltersAndTechnicians() throws Exception {
        mvc.perform(get("/tickets?priority=HIGH"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(get("/tickets?status=LOST"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(patch("/tickets/1/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\",\"technicianId\":999}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TECHNICIAN_NOT_FOUND"));
    }
}
