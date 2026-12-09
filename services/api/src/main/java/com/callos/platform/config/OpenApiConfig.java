package com.callos.platform.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures versioned OpenAPI documentation for `/api/v1` endpoints.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI platformOpenApi(AppProperties properties) {
        return new OpenAPI()
                .info(new Info()
                        .title("CallOS Platform API")
                        .version(properties.version())
                        .description("Multi-tenant AI Call Management & Conversation Intelligence Platform API"))
                .servers(List.of(new Server().url("/").description("Active Server")));
    }
}
