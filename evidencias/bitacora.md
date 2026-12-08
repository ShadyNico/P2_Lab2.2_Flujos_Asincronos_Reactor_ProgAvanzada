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

## Fase 3. Modelo y traza (2026-12-08 17:59)

- Qué hice: enum `EstadoIncidencia`, record `Incidencia` con validación de id y estado (`Objects.requireNonNull`) y `resumen()` que devuelve `id + " - " + estado`. Completé `Traza.registrar` con tiempo relativo según el `Scheduler`, nombre del hilo, `String.formatted` y `CopyOnWriteArrayList`.
- Esperaba: `INC-002 - EN_PROCESO`, rechazo de id/estado nulos y dos líneas con las mismas columnas y t creciente.
- Ocurrió (main temporal `PruebaFase3`, salida en `main-fase3.txt`):
  - `escenario=PRUEBA | evento=SUSCRIPCION         | id=-       | t=    0 ms | hilo=ec.edu.espe.pa.reactivo.PruebaFase3.main()`
  - `escenario=PRUEBA | evento=DATO_EMITIDO        | id=INC-001 | t=    3 ms | hilo=ec.edu.espe.pa.reactivo.PruebaFase3.main() | detalle=INC-001 - ABIERTA`
- En la captura la segunda línea marcó t=3 ms y en la ejecución guardada en el archivo t=0 ms: el tiempo nunca disminuye, pero depende de la carga de la JVM.
- Decisión: rellené evento (19), id (7) y t (5) con ancho fijo para que las columnas queden alineadas al comparar trazas. El reloj es el `Scheduler` y no `System.currentTimeMillis()`, para que en las pruebas con tiempo virtual t avance con `thenAwait`.
- Eliminé el main temporal al terminar.

## Fase 4. Consulta simulada con Mono.delay (2026-12-08 18:00)

- ¿Por qué `buscar(id)` va dentro de `flatMap` y no antes de `Mono.delay`? Si se llamara antes, la búsqueda (y un posible `Mono.error`) se armaría al invocar `consultar(id)`, sin suscripción y sin esperar. Dentro de `flatMap` se ejecuta solo cuando llega el tick de la demora, así que el dato o el error aparecen 200 ms después de suscribirse.
- Predicción: sin suscribirse, 0 líneas. Con suscripción: INICIO_CONSULTA en el hilo principal y la incidencia unos 200 ms después en `parallel-N`. En FALLO_INC_002, el error también después de ~200 ms.
- Ocurrió (`main-fase4.txt`): 0 líneas sin suscripción. INICIO_CONSULTA de INC-001 en `PruebaFase4.main()` con t=60 ms y la incidencia en `parallel-1` con t=273 ms (213 ms después del inicio). En modo fallo, INICIO en t=1 ms y `IllegalStateException: Consulta fallida: INC-002` en `parallel-2` con t=220 ms.
- Diferencia: los 60 ms iniciales del primer caso no son demora del servicio; la traza se creó antes de cargar las clases de Reactor por primera vez. Lo que importa es la diferencia INICIO→dato (≈200 ms).
- Eliminé el main temporal.

## Fase 5. Flujo de resúmenes con concatMap (2026-12-08 18:01)

- Paso 5.2, qué espero de cada observador: `doOnSubscribe` → SUSCRIPCION una sola vez al encender el flujo, en el hilo principal; `doOnNext` → DATO_EMITIDO por cada línea, en el hilo `parallel-N` donde terminó la demora; `doOnComplete` → FINALIZACION después del último dato; `doOnError` → ERROR solo en modo fallo; `doOnCancel` → CANCELACION solo si el consumidor corta la demanda.
- Predicción concatMap: INICIO INC-001 ≈0 ms, DATO INC-001 ≈200 ms seguido de INICIO INC-002, DATO INC-002 ≈400 ms, DATO INC-003 ≈600 ms y FINALIZACION.
- Ocurrió con concatMap (`orden-concatmap.txt`): INICIO INC-001 t=58 ms; DATO INC-001 t=263 ms e INICIO INC-002 en el mismo instante e hilo (`parallel-1`); DATO INC-002 t=473 ms; DATO INC-003 t=678 ms; FINALIZACION t=678 ms. Saltos de ≈205-210 ms entre datos, ≈620 ms en total.
- Ocurrió con flatMap (`orden-flatmap.txt`): los tres INICIO_CONSULTA entre t=59 y 62 ms en el hilo principal; los tres datos a t=266 ms y en el orden INC-002, INC-001, INC-003. El orden de salida no está garantizado y el total bajó a ≈266 ms.
- Conclusión: concatMap no se suscribe al siguiente Mono hasta que el anterior completa, por eso cada INICIO aparece justo después del DATO anterior y en el mismo hilo. Restauré concatMap y eliminé el main temporal.

## Fase 6. Escenarios con trazas (2026-12-08 18:03)

- Predicción ERROR: SUSCRIPCION, INICIO INC-001, MAIN_LIBRE, DATO y RECIBE INC-001 (~200 ms), INICIO INC-002, ERROR y CONSUMIDOR_ERROR (~400 ms). No deberían aparecer INC-003 ni FINALIZACION.
- Predicción CANCELACION: igual hasta RECIBE INC-001; luego CANCELACION y CONSUMIDOR_CANCELA en el mismo hilo; nada más hasta FIN_OBSERVACION (~800 ms). No deberían aparecer INICIO INC-002 ni FINALIZACION.
- Ocurrió: ambas predicciones se cumplieron (`traza-error.txt`, `traza-cancelacion.txt`). En éxito, datos a 265/469/677 ms y FINALIZACION + CONSUMIDOR_COMPLETA a 677 ms.
- ¿Por qué en la cancelación no aparece INICIO_CONSULTA de INC-002? `cancel()` se ejecuta dentro de `hookOnNext` de INC-001, mientras concatMap todavía no ha pedido la siguiente consulta; la cancelación sube, concatMap cancela la fuente de ids y ya no se suscribe a `consultar("INC-002")`. No hay FINALIZACION porque cancelar no es completar: la fuente nunca envía onComplete.
- ¿Por qué CANCELACION antes que CONSUMIDOR_CANCELA? `BaseSubscriber.cancel()` primero cancela la suscripción (la señal recorre los operadores aguas arriba, donde está doOnCancel) y luego invoca `hookOnCancel`.
- MAIN_LIBRE aparece en t≈60 ms, antes del primer dato: `subscribe` devolvió el control a main de inmediato.

## Fase 7. Pruebas con StepVerifier (2026-12-08 18:04)

- Paso 7.1: cada `expectNoEvent(199 ms)` comprueba que durante la demora de una consulta no llega ningún dato ni señal terminal; el `thenAwait(1 ms)` siguiente completa los 200 ms y entonces sí debe llegar la línea. Si INC-002 empezara antes de tiempo (junto con INC-001), su dato llegaría a los 200 ms y el segundo `expectNoEvent` fallaría.
- Pasos 7.2-7.4: completé error (`expectErrorSatisfies` con tipo y mensaje exacto + traza sin INC-003), cancelación (`thenCancel`, `PublisherProbe.assertWasSubscribed/assertWasCancelled`, traza con CANCELACION y sin INICIO_CONSULTA de INC-002) y las tres pruebas del servicio.
- Resultado: `Tests run: 7, Failures: 0, Errors: 0` (`mvn-test.txt`). Con tiempo virtual, la traza de prueba marcó exactamente t=200 y t=400 ms y el hilo `main`.
- Paso 7.5, mutaciones (una a la vez, restauradas con `git checkout`):
  - Mensaje "Consulta con error": fallaron `errorEnInc002...` (expected `Consulta fallida: INC-002`) y `enModoDePruebaInc002...` (predicate failed). 2 fallos.
  - Sin `doOnCancel`: falló solo `cancelacionTrasLaPrimeraLinea...` por la aserción "doOnCancel debe registrar CANCELACION". `assertWasCancelled()` seguía pasando, porque la sonda envuelve el flujo por fuera y ve la cancelación aunque falte el observador interno; por eso agregué la comprobación sobre la traza.
  - Demora de 100 ms: fallaron las 2 pruebas temporales de `ServicioIncidenciasTest` (usan 199 ms fijos). Las de `FlujoResumenesTest` siguieron pasando porque calculan sus esperas a partir de `ServicioIncidencias.DEMORA`; detectan el orden, no el valor absoluto de la demora.
- Paso 7.6, mutación concatMap → flatMap: 3 fallos en `FlujoResumenesTest`: éxito ("Unexpected completion during a no-event expectation"), cancelación ("No debe iniciarse la consulta de INC-002") y error ("Unexpected error during a no-event expectation"). Restauré concatMap y volvieron a pasar las 7.

## Fase 8. Evidencias y README (2026-12-08 18:08)

- Organicé `evidencias/` (trazas, salidas de los main temporales, `mvn-test.txt`, `mutaciones/`, `capturas/`) y escribí el README con comandos, análisis, preguntas y el registro de uso de IA.
- Pendiente antes de entregar: completar la URL del repositorio en el README y generar el ZIP `LAB22_Reyes_Shadya.zip` sin `target/`.
