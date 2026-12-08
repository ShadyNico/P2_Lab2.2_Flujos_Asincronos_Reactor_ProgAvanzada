package ec.edu.espe.pa.reactivo;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;

public class Demostracion {

    public static void main(String[] args) throws InterruptedException {
        // 1) Definir no ejecuta: esta declaración no imprime nada ni inicia la demora
        Mono<String> saludo = Mono.delay(Duration.ofMillis(200))
                .map(tick -> "hola desde " + Thread.currentThread().getName())
                .doOnSubscribe(s -> System.out.println(
                        "onSubscribe en " + Thread.currentThread().getName()));
        System.out.println("Mono definido; todavía no hay suscripción");

        // 2) Señales de datos y de error en un Flux
        Flux<Integer> numeros = Flux.just(1, 2, 3)
                .map(n -> {
                    if (n == 3) throw new IllegalStateException("falla en " + n);
                    return n * 10;
                })
                .doOnNext(n -> System.out.println("onNext " + n))
                .doOnComplete(() -> System.out.println("onComplete")) // no se ejecutará
                .doOnError(e -> System.out.println("onError " + e.getMessage()));

        // 3) Suscribirse enciende la canalización
        CountDownLatch fin = new CountDownLatch(1);
        saludo.doFinally(senal -> fin.countDown())
                .subscribe(texto -> System.out.println("Recibido: " + texto));
        System.out.println("main sigue libre mientras corre la demora");
        numeros.subscribe(n -> { }, e -> { }); // el segundo lambda consume el error
        fin.await(); // espera en el borde del programa, fuera de la canalización

        // Paso 2.2: posición de doOnCancel respecto de take(n)
        Flux<String> fuente = Flux.just("A", "B", "C");

        System.out.println("--- a) doOnCancel ANTES de take(1)");
        fuente.doOnCancel(() -> System.out.println("cancelación observada"))
                .take(1)
                .subscribe(System.out::println);

        System.out.println("--- b) doOnCancel DESPUÉS de take(1)");
        fuente.take(1)
                .doOnCancel(() -> System.out.println("nunca se imprime"))
                .subscribe(System.out::println);

        System.out.println("--- c) doOnCancel ANTES de take(3)");
        fuente.doOnCancel(() -> System.out.println("cancelación observada con take(3)"))
                .doOnComplete(() -> System.out.println("la fuente completó sola"))
                .take(3)
                .subscribe(System.out::println);

        System.out.println("--- d) doOnCancel ANTES de take(4)");
        fuente.doOnCancel(() -> System.out.println("cancelación observada con take(4)"))
                .doOnComplete(() -> System.out.println("la fuente completó sola"))
                .take(4)
                .subscribe(System.out::println);
    }
}
