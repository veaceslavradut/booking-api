# Booking API

Booking and payments backend for small service businesses (salons, clinics, tutors),
built with Java 21 and Spring Boot 4.

> Work in progress. The full README with diagrams, demo credentials and example requests
> comes with the first feature release.

## Quick start

```bash
cp .env.example .env
docker compose up --build
```

| URL | What |
|-----|------|
| http://localhost:8080/swagger-ui.html | Swagger UI |
| http://localhost:8080/actuator/health | Health check |
| http://localhost:8025 | Mailpit inbox (local emails) |

## Build and test

```bash
./mvnw verify
```

Runs formatting checks (Spotless), Checkstyle, PMD, unit and integration tests
(Testcontainers, needs Docker), ArchUnit architecture rules and the JaCoCo coverage gate.

## License

[MIT](LICENSE)
