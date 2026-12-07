package com.fincore.nexus;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.nexus.service.LocalDemoAccounts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"banking.demo.enabled=true", "banking.dev-auth.enabled=false"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DemoAuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private LocalDemoAccounts localDemoAccounts;

    @Test
    void customerCanReachSeededAccountsWithoutStaffPrivilegesAndSeedingDoesNotResetThem() throws Exception {
        String session = mockMvc.perform(login("demo@fincore.test", "Demo@1234"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.customerId").value(LocalDemoAccounts.CUSTOMER_ID.toString()))
                .andReturn().getResponse().getContentAsString();
        String bearer = "Bearer " + mapper.readTree(session).path("token").asText();
        String accountsRoute = "/api/customers/" + LocalDemoAccounts.CUSTOMER_ID + "/accounts";

        String accounts = mockMvc.perform(get(accountsRoute).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        String account = mapper.readTree(accounts).get(0).path("id").asText();
        assertThat(account).isNotBlank();

        String transaction = mockMvc.perform(post("/api/accounts/" + account + "/transactions/deposit")
                        .header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":25}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        double afterDeposit = mapper.readTree(transaction).path("resultingBalance").asDouble();

        localDemoAccounts.run(new DefaultApplicationArguments());
        mockMvc.perform(get(accountsRoute).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mockMvc.perform(get("/api/accounts/" + account + "/balance").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(afterDeposit));
        mockMvc.perform(post("/api/accounts").header("Authorization", bearer))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/audit-logs").header("Authorization", bearer))
                .andExpect(status().isForbidden());
    }

    @Test
    void grantsAdminOnlyWithAdminCredentials() throws Exception {
        mockMvc.perform(login("admin@fincore.test", "Demo@1234"))
                .andExpect(status().isUnauthorized());

        String session = mockMvc.perform(login("admin@fincore.test", "Admin@1234"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andReturn().getResponse().getContentAsString();
        String bearer = "Bearer " + mapper.readTree(session).path("token").asText();
        mockMvc.perform(get("/api/audit-logs").header("Authorization", bearer))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsRemoteDemoLoginAndKeepsTheSeparateDevelopmentTokenDisabled() throws Exception {
        mockMvc.perform(login("demo@fincore.test", "Demo@1234").with(request -> {
                    request.setRemoteAddr("192.0.2.10");
                    return request;
                })).andExpect(status().isNotFound());

        mockMvc.perform(post("/api/auth/token")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/audit-logs").header("X-Dev-Role", "ADMIN"))
                .andExpect(status().isForbidden());
    }

    private MockHttpServletRequestBuilder login(String email, String password) {
        return post("/api/auth/demo-login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
    }
}
