# `mfsecuritymetrics` — Agent Guide

## Overview
Reactive Java 17 / Spring Boot 3.1.4 microservice (`port: 30035`, MongoDB: `securitymetrics-db`) calculating security metrics (e.g., CAGR, intrinsic value) from imported fundamentals and EOD prices. Parent POM: `de.hf.myfinance:root`.

## Key Structure (`src/main/java/de/hf/myfinance/securitymetrics/`)
- `api/SecurityMetricsApiImpl.java` — Implements `de.hf.myfinance.restapi.SecurityMetricsApi`.
- `service/SecurityMetricsService.java` — Validates, enriches, and calculates security metrics.
- `persistence/` — `DataReader`, MapStruct `InstrumentMapper` & `SecurityMetricsMapper`, repositories, and MongoDB entities:
  - `SecurityMetricsEntity` (`SecurityMetrics`), `InstrumentEntity` (`instruments`), `PriceEntity` (`Prices`).
- `events/in/` & `events/out/` — Spring Cloud Stream processors and producers.

## Interfaces & Contracts
- **REST Endpoints**: `GET /`, `GET /securityMetrics`.
- **RabbitMQ Inbound (`src/main/resources/application.yml`)**:
  - `saveInstrumentProcessor-in-0` ← `instrumentApproved`
  - `newEndOfDayPriceProcessor-in-0` ← `pricesupdated`
  - `validateImportedSecurityMetricsRequestProcessor-in-0` ← `securitymetricsupdated`
  - `validateSecurityMetricsRequestProcessor-in-0` ← `validateSecurityMetricsRequest`
  - `saveSecurityMetricsProcessor-in-0` ← `securityMetricsApproved`
- **RabbitMQ Outbound**:
  - `securityMetricsApproved-out-0` → `securityMetricsApproved`
  - `mflog-out-0` → `logStream`

## Build & Test
- **Tests**: 2 test files (17 tests in `SecurityMetricsServiceTest` + `EventProcessorTestBase`) in `src/test/java/de/hf/myfinance/securitymetrics/` (JUnit 5, `@SpringBootTest`, Testcontainers MongoDB, Spring Cloud Stream Test Binder). Requires Docker/OrbStack running.
- **Commands**:
  - Test: `mvn clean test` (uses default `~/.m2/settings.xml`; add `-Djacoco=true` for coverage)
  - Image: `jib-maven-plugin` → `holgerfischer/myfinance-mfsecuritymetrics:${project.version}`

## Specs & Maintenance
- **Living Specifications:** See [specs/README.md](./specs/README.md) and [specs/security-metrics-validation.md](./specs/security-metrics-validation.md) for imported vs. manual validation rules, date gating, currency-change reset, and test mappings.
- Follow the `spec-driven-change` workflow: update `specs/*.md`, tests, and this `AGENTS.md` whenever validation rules, calculation formulas, endpoints, or bindings change.
