package dev.radut.booking.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** OpenAPI metadata shown in Swagger UI. */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

  @Bean
  OpenAPI bookingApiOpenApi(@Value("${spring.application.version:dev}") String version) {
    return new OpenAPI()
        .info(
            new Info()
                .title("Booking API")
                .version(version)
                .description(
                    "Booking and payments API for small service businesses:"
                        + " services, staff schedules, availability, bookings and payments.")
                .contact(new Contact().name("Veaceslav Radut"))
                .license(new License().name("MIT").url("https://opensource.org/licenses/MIT")));
  }
}
