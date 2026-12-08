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

## Fase 2. Demostración de señales (2026-12-08 17:58)

- Predicción: primero "Mono definido", luego "onSubscribe" en el hilo principal, "main sigue libre", después `onNext 10`, `onNext 20`, `onError falla en 3` (sin onComplete) y, a los ~200 ms, "Recibido: hola desde parallel-1".
- Ocurrió: el orden coincidió. El hilo principal no se llama `main` sino `ec.edu.espe.pa.reactivo.Demostracion.main()`, porque `exec:java` ejecuta la clase en un hilo propio dentro de la JVM de Maven. El valor del Mono llegó en `parallel-1`.
- Por qué "Mono definido" sale antes que onSubscribe: definir `Mono.delay(...).map(...).doOnSubscribe(...)` solo arma la cadena; `doOnSubscribe` se ejecuta cuando `subscribe(...)` la enciende, y esa llamada está después del `println`.
- Paso 2.2: con `doOnCancel` antes de `take(1)` se imprime "cancelación observada"; después de `take(1)` no, porque aguas abajo de take solo llega onComplete.
- take(3): predije que no habría cancelación, pero SÍ apareció "cancelación observada con take(3)". Al revisar `FluxTake`, cuando recibe el n-ésimo dato cancela la fuente y emite onComplete por su cuenta, sin esperar el onComplete de la fuente. Con `take(4)` (más que los 3 elementos) la fuente completa sola: no hay cancelación y se imprime "la fuente completó sola".
- Problema: `-Dexec.mainClass=...Demostracion` ejecutaba `App`, porque el `<mainClass>` fijo del POM tiene prioridad sobre la propiedad. Lo resolví declarando `exec.mainClass` en `<properties>` y usando `${exec.mainClass}` en la configuración. Además agregué `.mvn/jvm.config` con `-Dstdout.encoding=UTF-8` porque las tildes salían corruptas.
