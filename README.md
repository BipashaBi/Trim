# Trim — Distributed URL Shortener

A distributed URL shortener built with Java and Spring Boot, featuring custom aliases, QR codes, link management and click analytics.

[Project Website](https://bipashabi.github.io/Trim/) · [Architecture](docs/architecture.md) · [Benchmarks](docs/performance.md)

## Features

- URL shortening and custom aliases
- QR code generation
- Private links and expiration controls
- Click analytics and CSV exports
- Authentication and role-based access
- Rate limiting and distributed caching
- Admin dashboard

## Tech Stack

**Backend:** Java 21, Spring Boot, Spring Security, Hibernate  
**Frontend:** Thymeleaf, HTML, CSS, JavaScript  
**Database:** PostgreSQL, Redis, Flyway  
**Infrastructure:** Apache Kafka, Nginx, Docker, GitHub Actions  
**Testing:** JUnit, Testcontainers, Playwright, k6

## Preview

![Homepage](docs/desktop.png)
![Dashboard](docs/dashboard.png)

## Architecture

```mermaid
flowchart LR
    Client --> Nginx
    Nginx --> App[Spring Boot × 3]
    App --> Redis
    App --> PostgreSQL
    App --> Kafka
    Kafka --> Consumer[Analytics Consumer]
    Consumer --> PostgreSQL
```

## Quick Start

```bash
git clone https://github.com/BipashaBi/Trim.git
cd Trim
cp .env.example .env
```

Set `DB_PASSWORD` in `.env`.

```bash
docker compose up -d --build --wait
```

Access the application at [localhost:3000](http://localhost:49748).

## Distributed Mode

```bash
docker compose down
docker compose -f compose.distributed.yaml build trim1
docker compose -f compose.distributed.yaml up -d --wait --wait-timeout 360
```



## Documentation

[System Design](docs/system-design.md) · [Database](docs/database.md) · [Security](docs/security.md) · [Deployment](docs/deployment.md) · [Testing](docs/verification.md)
