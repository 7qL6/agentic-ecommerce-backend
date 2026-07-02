package com.ecommerce.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI recommendationOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Multi-Agent E-Commerce Recommendation API")
                        .description("Internship-ready backend service for orchestrated recommendation, experimentation, and history tracing.")
                        .version("v1")
                        .contact(new Contact()
                                .name("Lenovo Internship Project")
                                .url("https://example.com"))
                        .license(new License()
                                .name("Internal Demo Use")
                                .url("https://example.com/license")));
    }

    @Bean
    public GroupedOpenApi publicApi() {
        return GroupedOpenApi.builder()
                .group("public")
                .pathsToMatch("/api/**")
                .build();
    }
}
