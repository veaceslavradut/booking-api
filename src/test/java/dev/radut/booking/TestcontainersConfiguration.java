package dev.radut.booking;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Starts the same PostgreSQL and Mailpit versions as docker-compose for integration tests. */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

  public static final int MAILPIT_SMTP_PORT = 1025;
  public static final int MAILPIT_API_PORT = 8025;

  @Bean
  @ServiceConnection
  PostgreSQLContainer postgresContainer() {
    return new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"));
  }

  /** Catches every email the tests send; its HTTP API lets tests read them. */
  @Bean
  GenericContainer<?> mailpitContainer() {
    return new GenericContainer<>(DockerImageName.parse("axllent/mailpit:v1.34"))
        .withExposedPorts(MAILPIT_SMTP_PORT, MAILPIT_API_PORT)
        .waitingFor(Wait.forHttp("/livez").forPort(MAILPIT_API_PORT));
  }

  @Bean
  DynamicPropertyRegistrar mailpitProperties(GenericContainer<?> mailpitContainer) {
    return registry -> {
      registry.add("spring.mail.host", mailpitContainer::getHost);
      registry.add("spring.mail.port", () -> mailpitContainer.getMappedPort(MAILPIT_SMTP_PORT));
    };
  }
}
