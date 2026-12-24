# 1. Modular monolith

Status: accepted, 2026-12-24

## Context

The product spans seven business contexts but has one user and one developer. Separate services
would add network failures, deployments and distributed transactions without solving a real problem.

## Decision

Build one Spring Boot deployable with one module per bounded context, and one Angular application.
The stack is Java 25 LTS, Spring Boot 4.2, PostgreSQL 17 and Angular 22.

## Consequences

Use cases stay in one local transaction. Extraction remains possible because modules share no
tables and meet only through their `api` packages. All modules scale and deploy together.
