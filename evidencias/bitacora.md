# Bitácora de desarrollo — Laboratorio 2.2

- Estudiante: Reyes Zambrano Shadya Nicole
- NRC: 32808 — Programación Avanzada
- Proyecto: `lab22-reactor-reyes`
- Fecha de inicio: 2026-12-08

## Fase 1. Preparación del proyecto (2026-12-08 17:53)

- Qué hice: creé el proyecto Maven (`ec.edu.espe.pa:lab22-reactor-reyes`), agregué el BOM `reactor-bom 2025.0.9`, `reactor-core`, `reactor-test`, `junit-jupiter 5.11.4`, Surefire 3.5.2 y exec-maven-plugin 3.5.0. Escribí `ReactorDisponibleTest`.
- Esperaba: Java 21 en `mvn -v`, reactor-core y reactor-test 3.8.x sin versión explícita en el POM y 1 prueba aprobada.
- Ocurrió: Maven 3.9.16, Temurin 21.0.12.1; `dependency:tree` listó `reactor-core:3.8.9:compile` y `reactor-test:3.8.9:test`; `Tests run: 1, Failures: 0` y BUILD SUCCESS.
- Problemas: `mvn` no estaba en el PATH de la terminal; usé la distribución 3.9.16 descargada por el wrapper en `~/.m2/wrapper/dists` y la añadí al PATH de la sesión.
