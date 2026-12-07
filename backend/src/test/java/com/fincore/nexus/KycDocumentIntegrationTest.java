package com.fincore.nexus;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.nexus.dto.request.KycUpdateRequest;
import com.fincore.nexus.entity.Customer;
import com.fincore.nexus.entity.KycStatus;
import com.fincore.nexus.repository.CustomerRepository;
import com.fincore.nexus.security.DevJwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class KycDocumentIntegrationTest {
    private static final byte[] SAMPLE_PDF = "%PDF-1.4\n%%EOF".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] SAMPLE_PNG = HexFormat.of().parseHex("89504e470d0a1a0a0000000d49484452");

    @Autowired private MockMvc mockMvc;
    @Autowired private DevJwtService devJwtService;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private ObjectMapper objectMapper;

    private String kycPath;
    private String customerToken;
    private String otherCustomerToken;
    private String staffToken;

    @BeforeEach
    void setUp() {
        Customer customer = saveCustomer();
        Customer otherCustomer = saveCustomer();
        kycPath = "/api/customers/" + customer.getId() + "/kyc";
        customerToken = "Bearer " + devJwtService.generateToken(customer.getEmail(), "CUSTOMER", customer.getId());
        otherCustomerToken = "Bearer " + devJwtService.generateToken(otherCustomer.getEmail(), "CUSTOMER", otherCustomer.getId());
        staffToken = "Bearer " + devJwtService.generateToken("reviewer@fincore.test", "ADMIN", null);
    }

    @Test
    void submitsAndReviewsTheCurrentDocuments() throws Exception {
        UUID submission = submissionId(upload(customerToken, SAMPLE_PDF).andExpect(status().isOk())
                .andExpect(jsonPath("$.kycStatus").value("PENDING")));

        mockMvc.perform(get(kycPath).header(HttpHeaders.AUTHORIZATION, customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissionId").value(submission.toString()));
        mockMvc.perform(get(documentPath(submission, "identity")).header(HttpHeaders.AUTHORIZATION, staffToken)
                        .accept(MediaType.APPLICATION_OCTET_STREAM))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"identity.pdf\""))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(content().bytes(SAMPLE_PDF));
        mockMvc.perform(get(documentPath(submission, "address")).header(HttpHeaders.AUTHORIZATION, customerToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(SAMPLE_PNG));
        mockMvc.perform(get(documentPath(submission, "address")).header(HttpHeaders.AUTHORIZATION, otherCustomerToken))
                .andExpect(status().isForbidden());

        upload(customerToken, SAMPLE_PDF).andExpect(status().isConflict());
        review(submission, KycStatus.VERIFIED, customerToken).andExpect(status().isForbidden());
        review(submission, KycStatus.REJECTED, staffToken).andExpect(status().isOk());

        UUID replacement = submissionId(upload(customerToken, SAMPLE_PDF).andExpect(status().isOk()));
        assertThat(replacement).isNotEqualTo(submission);
        mockMvc.perform(get(documentPath(submission, "identity")).header(HttpHeaders.AUTHORIZATION, staffToken))
                .andExpect(status().isNotFound());
        review(submission, KycStatus.VERIFIED, staffToken).andExpect(status().isConflict());
        review(replacement, KycStatus.VERIFIED, staffToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.kycStatus").value("VERIFIED"));
    }

    @Test
    void rejectsInvalidIncompleteAndUnauthorizedSubmissions() throws Exception {
        upload(otherCustomerToken, SAMPLE_PDF).andExpect(status().isForbidden());
        upload(staffToken, SAMPLE_PDF).andExpect(status().isForbidden());
        upload(customerToken, "Not a PDF document".getBytes(StandardCharsets.US_ASCII)).andExpect(status().isBadRequest());
        upload(customerToken, new byte[2 * 1024 * 1024 + 1]).andExpect(status().isBadRequest());
        mockMvc.perform(multipart(kycPath + "/documents")
                        .file(new MockMultipartFile("identity", "sample.pdf", "application/pdf", SAMPLE_PDF))
                        .header(HttpHeaders.AUTHORIZATION, customerToken))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(kycPath).header(HttpHeaders.AUTHORIZATION, customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissionId").isEmpty());
    }

    private Customer saveCustomer() {
        UUID id = UUID.randomUUID();
        return customerRepository.save(new Customer(id, "KYC", "Tester", id + "@fincore.test", "+1-555-0100",
                null, null, null, null, null, "USA"));
    }

    private ResultActions upload(String token, byte[] identity) throws Exception {
        return mockMvc.perform(multipart(kycPath + "/documents")
                .file(new MockMultipartFile("identity", "sample.pdf", "application/pdf", identity))
                .file(new MockMultipartFile("address", "sample.png", "image/png", SAMPLE_PNG))
                .header(HttpHeaders.AUTHORIZATION, token));
    }

    private UUID submissionId(ResultActions upload) throws Exception {
        String response = upload.andReturn().getResponse().getContentAsString();
        return UUID.fromString(objectMapper.readTree(response).get("submissionId").asText());
    }

    private ResultActions review(UUID submission, KycStatus state, String token) throws Exception {
        var request = new KycUpdateRequest(state, "Reviewed test documents", null, submission);
        return mockMvc.perform(patch(kycPath)
                .header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)));
    }

    private String documentPath(UUID submission, String type) {
        return kycPath + "/documents/" + submission + "/" + type;
    }
}
