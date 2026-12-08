package com.example.hardwarestore.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * API documentation shown at http://localhost:8080/swagger-ui.html
 * <p>
 * The "bearerAuth" scheme adds an "Authorize" button in Swagger UI where you paste the JWT
 * access token (used from Phase 2 on).
 */
@Configuration
public class OpenApiConfig {

    private static final String BEARER_AUTH = "bearerAuth";

    @Bean
    public OpenAPI hardwareStoreOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Computer Hardware Store API")
                        .description("REST API for selling PC parts: products, cart, orders and payments")
                        .version("v1"))
                .components(new Components()
                        .addSecuritySchemes(BEARER_AUTH, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
    }
}
