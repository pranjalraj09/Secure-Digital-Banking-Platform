package com.fincore.nexus.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI finCoreOpenAPI() {
        final String securitySchemeName = "BearerAuth";

        return new OpenAPI()
                .info(new Info()
                        .title("FinCore Nexus - Enterprise Digital Banking Platform API")
                        .description("Milestones 1, 2 & 3: Core Banking, Loan Origination & Servicing, and Payment & Settlement API Documentation\n\n" +
                                "Provides ACID-compliant account services, loan origination with Saga disbursement, EMI scheduling, " +
                                "collections & NPA classification, IMPS/NEFT/UPI payment Saga, fraud detection, T+0 settlement & reconciliation, and notifications.")
                        .version("2.0.0")
                        .contact(new Contact()
                                .name("FinCore Nexus Engineering Team")
                                .email("engineering@fincore.bank"))
                        .license(new License().name("Proprietary").url("https://fincore.bank")))
                .addSecurityItem(new SecurityRequirement().addList(securitySchemeName))
                .components(new Components()
                        .addSecuritySchemes(securitySchemeName,
                                new SecurityScheme()
                                        .name(securitySchemeName)
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                                        .description("Use a JWT issued by the backend. Local demo sign-in is available at /api/auth/demo-login when enabled.")));
    }
}
