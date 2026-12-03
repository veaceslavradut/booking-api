package dev.radut.booking.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** OpenAPI metadata shown in Swagger UI, including the JWT bearer scheme for "Authorize". */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

  private static final String BEARER_AUTH = "bearerAuth";

  @Bean
  OpenAPI bookingApiOpenApi(@Value("${spring.application.version:dev}") String version) {
    return new OpenAPI()
        .info(
            new Info()
                .title("Booking API")
                .version(version)
                .description(
                    "Booking and payments API for small service businesses:"
                        + " services, staff schedules, availability, bookings, payments and a"
                        + " plain-English booking assistant.")
                .contact(new Contact().name("Veaceslav Radut"))
                .license(new License().name("MIT").url("https://opensource.org/licenses/MIT")))
        .components(
            new Components()
                .addSecuritySchemes(
                    BEARER_AUTH,
                    new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")
                        .description("Token from POST /api/auth/login")))
        .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
  }
}
