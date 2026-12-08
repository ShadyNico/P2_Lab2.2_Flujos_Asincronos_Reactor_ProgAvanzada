# lab22-reactor-reyes

Laboratorio 2.2: Flujos asíncronos con Project Reactor. Mono y Flux.

| Dato | Valor |
|---|---|
| Asignatura | Programación Avanzada — NRC 32808 — período 202651 |
| Estudiante | Reyes Zambrano Shadya Nicole |
| Fecha | 2026-12-08 |
| Repositorio | https://github.com/ShadyNico/P2_Lab2.2_Flujos_Asincronos_Reactor_ProgAvanzada.git|

## Requisitos y comandos

- JDK 21 (Temurin 21.0.12.1) y Apache Maven 3.9.16.
- `reactor-bom 2025.0.9` → `reactor-core 3.8.9` y `reactor-test 3.8.9`; JUnit Jupiter 5.11.4; Surefire 3.5.2; exec-maven-plugin 3.5.0.

Desde la carpeta que contiene `pom.xml` (en PowerShell, el argumento `-D` va entre comillas simples):

```text
mvn -v
mvn dependency:tree -Dincludes=io.projectreactor
mvn test
mvn -q compile exec:java '-Dexec.args=EXITO'        > evidencias/traza-exito.txt
mvn -q compile exec:java '-Dexec.args=ERROR'        > evidencias/traza-error.txt
mvn -q compile exec:java '-Dexec.args=CANCELACION'  > evidencias/traza-cancelacion.txt
mvn -q compile exec:java '-Dexec.mainClass=ec.edu.espe.pa.reactivo.Demostracion'
```

`exec.mainClass` se declara como propiedad del POM para que `-Dexec.mainClass` pueda reemplazar a `App`. `.mvn/jvm.config` fija la salida en UTF-8.

## Estructura

```text
src/main/java/ec/edu/espe/pa/reactivo/
  modelo/    EstadoIncidencia (enum), Incidencia (record con resumen())
  traza/     Traza (líneas con escenario, evento, id, t y hilo; CopyOnWriteArrayList)
  servicio/  ModoSimulacion, ServicioIncidencias (Mono<Incidencia> con Mono.delay de 200 ms)
  flujo/     FlujoResumenes (Flux<String> con concatMap, map y doOn*)
  Demostracion.java, App.java (consumidor con BaseSubscriber)
src/test/java/ec/edu/espe/pa/reactivo/
  ReactorDisponibleTest, ServicioIncidenciasTest, FlujoResumenesTest
evidencias/  bitacora.md, demostracion.txt, main-fase3.txt, main-fase4.txt,
             orden-concatmap.txt, orden-flatmap.txt, traza-*.txt, mvn-test.txt,
             mutaciones/, capturas/
```

## Descripción de la solución

- **ServicioIncidencias**: `consultar(id)` devuelve `Mono.delay(200 ms).flatMap(t -> buscar(id))` con `doOnSubscribe` que registra INICIO_CONSULTA. `buscar` devuelve `Mono.just`, o `Mono.error` con `IllegalStateException("Consulta fallida: INC-002")` en modo `FALLO_INC_002` y `NoSuchElementException` si el id no existe. No hay `Thread.sleep` ni `block`: `Mono.delay` programa un aviso en `Schedulers.parallel()` y libera el hilo.
- **FlujoResumenes**: `Flux.fromIterable(IDS).concatMap(servicio::consultar).map(Incidencia::resumen)` más `doOnSubscribe`, `doOnNext`, `doOnComplete`, `doOnError` y `doOnCancel`. Devuelve el `Flux` sin suscribirse.
- **Traza**: mide el tiempo con el `Scheduler` (real en App, virtual en las pruebas) y guarda líneas en una lista segura entre hilos.
- **App**: se suscribe con un `BaseSubscriber`, cancela en `hookOnNext` cuando el escenario es CANCELACION y espera en el borde del programa con un `CountDownLatch` de 5 s como máximo.

## Trazas

| Escenario | Eventos clave (tiempos reales) |
|---|---|
| EXITO | DATO_EMITIDO a 265, 469 y 677 ms; cada INICIO_CONSULTA justo después del dato anterior y en el mismo hilo; FINALIZACION + CONSUMIDOR_COMPLETA a 677 ms. |
| ERROR | INC-001 a 274 ms; INICIO INC-002 a 274 ms; ERROR `IllegalStateException: Consulta fallida: INC-002` a 481 ms en `parallel-2`; ninguna línea de INC-003 ni FINALIZACION. |
| CANCELACION | INC-001 a 270 ms; CANCELACION y CONSUMIDOR_CANCELA a 270 ms en `parallel-1`; nada más hasta FIN_OBSERVACION a 885 ms. |

En las tres trazas MAIN_LIBRE aparece a ≈60 ms, antes del primer dato. El hilo principal se llama `ec.edu.espe.pa.reactivo.App.main()` porque `exec:java` ejecuta la clase en un hilo propio.

## Pruebas

| Caso | Esperado | Obtenido |
|---|---|---|
| Prueba de humo | A, B y onComplete | Aprobada |
| Consulta INC-001 (NORMAL) | nada en 199 ms; incidencia a 200 ms | Aprobada |
| Consulta INC-002 (FALLO_INC_002) | nada en 199 ms; IllegalStateException a 200 ms | Aprobada |
| Definir sin suscribirse | traza vacía | Aprobada |
| Éxito | tres líneas en orden, separadas 200 ms, onComplete | Aprobada |
| Error | INC-001, error con tipo y mensaje exactos, sin INC-003 | Aprobada |
| Cancelación | INC-001, cancel, sonda cancelada, sin INICIO INC-002 | Aprobada |

`mvn test`: **Tests run: 7, Failures: 0, Errors: 0, Skipped: 0 — BUILD SUCCESS** (`evidencias/mvn-test.txt`).

Mutación manual (`evidencias/mutaciones/`):

| Cambio | Pruebas que fallaron |
|---|---|
| concatMap → flatMap | 3: éxito, error y cancelación de FlujoResumenesTest |
| Mensaje "Consulta con error" | 2: prueba de error del flujo y del servicio |
| Sin doOnCancel | 1: cancelación (aserción sobre la traza) |
| Demora 100 ms | 2: pruebas temporales de ServicioIncidenciasTest |

## Análisis

1. **¿Por qué definir un Mono o un Flux no ejecuta su código?** Los operadores solo arman una descripción. En la Demostración, "Mono definido" sale antes que "onSubscribe", y en la Fase 4 `consultar("INC-001")` sin suscripción dejó 0 líneas. onSubscribe ocurre en el hilo que llama a `subscribe` (el principal); onNext, onError y onComplete llegan en `parallel-N`, donde vence la demora.
2. **¿Por qué concatMap conserva el orden?** Se suscribe a un Mono interno a la vez y pide el siguiente id solo cuando el anterior completa. En la traza de éxito los datos salen a 265, 469 y 677 ms (≈620 ms). Con flatMap, las tres consultas iniciaron entre 59 y 62 ms y los datos salieron juntos a 266 ms en el orden INC-002, INC-001, INC-003. La prueba de éxito lo detecta con `expectNoEvent(199 ms)` entre datos.
3. **¿Cancelación frente a finalización normal?** La finalización (onComplete) baja de la fuente al consumidor y aparece como FINALIZACION + CONSUMIDOR_COMPLETA. La cancelación sube del consumidor a la fuente: aparece CANCELACION (doOnCancel) y después CONSUMIDOR_CANCELA. Tras cancelar no hay onComplete porque la fuente deja de producir y nadie emite una señal terminal.
4. **¿Qué indican tiempos e hilos?** Los saltos de ≈200 ms confirman la demora y el orden. El paso del hilo principal a `parallel-N` solo indica dónde se entrega la señal. Que la espera no es bloqueante lo respaldan MAIN_LIBRE a ≈60 ms, antes de cualquier dato, la ausencia de `Thread.sleep`/`block` en la canalización y las pruebas con tiempo virtual: 600 ms de demoras se verificaron en ≈0.2 s.

## Preguntas de evaluación

1. **Mono frente a Flux.** Mono emite 0 o 1 valor; Flux, 0..N. Una consulta por id produce una incidencia (`Mono<Incidencia>`); el resumen produce una línea por id (`Flux<String>`).
2. **Mono.delay frente a Thread.sleep().** `Mono.delay` programa una tarea en el scheduler y devuelve el hilo; `Thread.sleep` lo retiene. Con `sleep` dentro de la canalización, cada `parallel-N` quedaría ocupado 200 ms sin trabajar y, con muchas consultas, el pool (un hilo por núcleo) se agotaría.
3. **¿Por qué no se emite INC-003 en el error?** onError es terminal: concatMap propaga el error y cancela la fuente de ids, así que nunca se suscribe a `consultar("INC-003")`. Con `onErrorResume` dentro de concatMap (solo para INC-002), el error se reemplaza y continúa con INC-003; después de concatMap, el flujo original ya terminó y solo se podría emitir un valor alternativo al final.
4. **Ubicación de doOnCancel.** Solo ve la cancelación si está entre la fuente y el punto que corta la demanda. Ejemplo sin efecto: `fuente.take(1).doOnCancel(...)`, porque aguas abajo de take llega onComplete (Demostración, caso b).
5. **withVirtualTime.** Las pruebas son rápidas y deterministas: `thenAwait` adelanta el reloj sin esperar. El flujo se construye dentro del proveedor para que `Mono.delay` y la traza tomen el `VirtualTimeScheduler` en lugar de `Schedulers.parallel()` real.
6. **PublisherProbe.assertWasCancelled().** `thenCancel()` solo indica que el verificador canceló; la sonda confirma que la señal llegó al publicador envuelto. En la mutación sin `doOnCancel` la sonda seguía viendo la cancelación, por eso también verifiqué la línea CANCELACION en la traza.

## Bitácora resumida

Ver `evidencias/bitacora.md`. Diferencias destacadas: `take(3)` sobre tres elementos sí canceló la fuente (take corta al recibir el n-ésimo dato); `-Dexec.mainClass` no tenía efecto hasta convertir `mainClass` en propiedad; las tildes salían corruptas hasta agregar `.mvn/jvm.config`.

## Conclusiones

- concatMap garantizó orden y secuencia: cada consulta empezó al terminar la anterior (≈200 ms entre datos), mientras que flatMap terminó en ≈266 ms y desordenó la salida.
- Error y cancelación cortan el flujo por caminos distintos: el error baja como señal terminal; la cancelación sube y no produce onComplete ni onError.
- Las pruebas con tiempo virtual detectaron las cuatro mutaciones, incluida la sustitución por flatMap.

## Recomendaciones

- Devolver el Flux/Mono sin suscribirse y dejar la suscripción al consumidor.
- Derivar las esperas de las pruebas de la constante `DEMORA` y añadir al menos una prueba con el valor absoluto.
- Comprobar la cancelación con la sonda y también con un observador interno.

## Registro de uso de inteligencia artificial

| Campo | Detalle |
|---|---|
| Herramienta | Claude (asistente de código) |
| Objetivo | Revisar la implementación de los TODO, preparar las capturas de consola y redactar el informe. |
| Prompt relevante | "Requiero que hagas esta tarea con el formato laboratorio y redactes lo importante, capturas reales de lo que hace." |
| Sugerencia aplicada | Comprobar la cancelación también con la traza (además de `PublisherProbe`). |
| Verificación | Mutación sin `doOnCancel`: solo esa aserción falló; `mvn test` final 7/7. |
| Limitación / descartado | Se descartó usar `flatMapSequential`: ordena la salida pero inicia las consultas en paralelo, lo que incumple la regla de la guía. |
