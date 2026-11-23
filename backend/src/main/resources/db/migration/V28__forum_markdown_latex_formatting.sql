-- ============================================================================
-- V28__forum_markdown_latex_formatting.sql
-- Aplica formato Markdown y LaTeX (fórmulas matemáticas, matrices, potencias,
-- listas y bloques de código) a las publicaciones y comentarios ya cargados.
-- ============================================================================

DO $v28$
BEGIN
    -- ========================================================================
    -- V8 · EJEMPLO 1: Análisis Matemático II (CB001) - Gauss con tapa
    -- ========================================================================
    UPDATE posts SET body = $md$buenas, estoy haciendo un final viejo y en el punto 3 piden calcular el flujo de $\vec{F}(x,y,z) = (x^3 + \sin(yz),\; y^3 - e^x,\; 3z - x^2 z - y^2 z)$ a través del paraboloide $z = 4 - x^2 - y^2$ con $z \ge 0$ orientado hacia arriba.

como es abierto quise ir por Stokes o parametrizar directo pero me queda ese $\sin(yz)$ y el $e^x$ que son incalculables. ¿se puede mandar Gauss igual poniéndole una tapa en $z = 0$? me confunde para dónde tiene que apuntar la normal de la tapa cuando despejo$md$
    WHERE subject_code = 'CB001' AND title = 'duda con gauss cuando la superficie no es cerrada (ej de final)';

    UPDATE comments c SET body = $md$sii obvio, siempre que veas un $\sin(yz)$ en $P$ o cosas así raras que no dependen de la variable de esa componente es fija que tenés que usar divergencia porque al derivar se vuelan.

fijate que:
$$\operatorname{div}(\vec{F}) = 3x^2 + 3y^2 + 3 - x^2 - y^2 = 2(x^2 + y^2) + 3$$
queda re linda.

como Gauss pide superficie cerrada te armás $S_{\text{cerrada}} = S \cup \text{Tapa}$ (el círculo $x^2 + y^2 \le 4$ en $z = 0$).
para que las normales sean todas **salientes** al volumen: la del paraboloide hacia arriba ya sale, pero la de la tapa en $z = 0$ tiene que apuntar para abajo, o sea $\hat{n} = (0, 0, -1)$.

entonces:
$$\Phi_S + \Phi_{\text{Tapa}} = \iiint_V \operatorname{div}(\vec{F})\, dV$$
encima si reemplazás $z = 0$ en la 3ra componente de $\vec{F}$ te da $0$, así que $\Phi_{\text{Tapa}} = 0$ jajaja ni lo tenés que integrar. pasás la triple a cilíndricas y sale al toque$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB001' AND p.title = 'duda con gauss cuando la superficie no es cerrada (ej de final)'
      AND u.google_id = 'seed-u2-vcorrea';

    UPDATE comments c SET body = $md$ojo que si rendís en cátedra Mancilla o Zitto aclará sí o sí antes de plantear Gauss que $\vec{F}$ es $C^1$ en todo $\mathbb{R}^3$ y que la superficie cerrada encierra un volumen simple. si no ponés las hipótesis te bajan medio punto aunque el número te dé bien, son re pesados con eso$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB001' AND p.title = 'duda con gauss cuando la superficie no es cerrada (ej de final)'
      AND u.google_id = 'seed-u15-lciapponi';

    UPDATE comments c SET body = $md$por Stokes sale también eh, tomás el borde que es la circunferencia en $z = 0$ y listo$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB001' AND p.title = 'duda con gauss cuando la superficie no es cerrada (ej de final)'
      AND u.google_id = 'seed-u5-lrial';

    UPDATE comments c SET body = $md$@Lucas no podés usar Stokes acá porque te piden el flujo de $\vec{F}$, no del rotor $\nabla \times \vec{F}$... tendrías que buscar un potencial vectorial de $\vec{F}$ que es un parto$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB001' AND p.title = 'duda con gauss cuando la superficie no es cerrada (ej de final)'
      AND u.google_id = 'seed-u7-fbarreneche';

    UPDATE comments c SET body = $md$uh no había visto que en $z = 0$ se anulaba la tercera componente de $\vec{F}$, qué ciego. ahí me dio $48\pi$, gracias Valen y Lauta!!$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB001' AND p.title = 'duda con gauss cuando la superficie no es cerrada (ej de final)'
      AND u.google_id = 'seed-u1-tszejnfeld';

    -- ========================================================================
    -- V8 · EJEMPLO 3: Algoritmos (CB100) - Valgrind Invalid read en Hash
    -- ========================================================================
    UPDATE posts SET body = $md$gente estoy hace 3 horas con esto y me estoy volviendo loca. me pasan todas las pruebas locales del hash abierto menos las de volumen con valgrind porque me salta `Invalid read of size 8` adentro de `hash_destruir`.

para borrar cada balde recorro la lista con un iterador externo, adentro del `while` hago `free(par->clave)`, si hay `destruir_dato` hago `destruir_dato(par->dato)`, después `free(par)` y avanzo el iterador. cuando termina el `while` llamo a `lista_destruir(tabla[i], NULL)`.

si le paso `NULL` a `lista_destruir` ¿por qué se queja valgrind?$md$
    WHERE subject_code = 'CB100' AND title = 'valgrind me tira Invalid read of size 8 en hash_destruir y no entiendo por que';

    UPDATE comments c SET body = $md$fijate dos cosas:

1. ¿para qué creás un iterador externo si vas a vaciar toda la lista? hacé directamente:
```c
while (!lista_esta_vacia(balde)) {
    par = lista_borrar_primero(balde);
    ...
}
lista_destruir(balde, NULL);
```
te ahorrás allocar el iterador.

2. casi seguro que el `Invalid read` no es culpa de `hash_destruir` sino de `hash_guardar` o de `redimensionar`. cuando reemplazás una clave que ya existía o cuando redimensionás la tabla, seguro hiciste `free(par)` de algún elemento pero dejaste el nodo vivo adentro de la lista apuntando a basura, entonces cuando llegás a `hash_destruir` querés hacer `free(par->clave)` de un par que ya liberaste antes.

correlo con `valgrind --track-origins=yes` y mirá abajo del `Invalid read` donde dice `Address 0x... is 0 bytes inside a block free'd at`, ahí te dice la línea exacta donde hiciste el primer `free`$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB100' AND p.title = 'valgrind me tira Invalid read of size 8 en hash_destruir y no entiendo por que'
      AND u.google_id = 'seed-u11-nzulaica';

    -- ========================================================================
    -- V8 · EJEMPLO 4: Probabilidad y Estadística (CB003) - Triángulo U = Y/X
    -- ========================================================================
    UPDATE posts SET body = $md$buenas! en el ej de la guía donde $(X, Y)$ es uniforme en el triángulo $0 < y < x < 1$, o sea $f(x,y) = 2$ en ese recinto, piden la densidad de $U = Y/X$.

hice el cambio $U = Y/X$, $V = X$, saqué el jacobiano que me dio $v$, entonces $f_{UV}(u,v) = 2v$.

mi duda es cuando integro $v$ para sacar la marginal $f_U(u)$: yo integré $v$ entre $0$ y $1$ y me quedó $f_U(u) = 1$ entre $0$ y $1$, pero un amigo me dice que los límites de $v$ dependen de $u$ porque antes era un triángulo. a mí me cierra que dé entre $0$ y $1$ porque la integral da $1$, pero no sé si fue de casualidad$md$
    WHERE subject_code = 'CB003' AND title = 'duda con los limites de integracion en el ej del triangulo (guia 4)';

    UPDATE comments c SET body = $md$está bien como lo hiciste vos! te quedan independientes $U$ y $V$ aunque $X$ e $Y$ no lo sean.

mirá, como $x = v$ e $y = uv$, reemplazás en las desigualdades originales $0 < y < x < 1$:
1. $0 < uv \implies$ como $v > 0$, te queda $u > 0$
2. $uv < v \implies$ dividís por $v$ y te queda $u < 1$
3. $v < 1$ (y como $v = x > 0$, tenés $0 < v < 1$)

o sea, el triángulo en $(x,y)$ se transforma en el cuadrado $(0,1) \times (0,1)$ en el plano $(u,v)$. a tu amigo seguro le quedaron cruzados los límites porque habrá elegido $V = Y$ en vez de $V = X$, que ahí sí te queda $v < u < 1$ y es más molesto$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB003' AND p.title = 'duda con los limites de integracion en el ej del triangulo (guia 4)'
      AND u.google_id = 'seed-u7-fbarreneche';

    UPDATE comments c SET body = $md$más fácil todavía para el parcial: cuando te piden una sola variable $U = Y/X$ no hagas jacobiano con variable auxiliar, sacá la acumulada:
$$F_U(u) = P\!\left(\frac{Y}{X} \le u\right) = P(Y \le uX)$$
dibujás la recta $y = ux$ adentro del triángulo, calculás el área del triangulito de abajo que es $\frac{\text{base} \cdot \text{altura}}{2} = \frac{1 \cdot u}{2}$, multiplicás por la densidad conjunta que vale $2$ y te da $F_U(u) = u$. derivás y listo, 30 segundos y no le errás nunca al recinto$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB003' AND p.title = 'duda con los limites de integracion en el ej del triangulo (guia 4)'
      AND u.google_id = 'seed-u5-lrial';

    -- ========================================================================
    -- V8 · EJEMPLO 6: Análisis Matemático II (CB001) - 6 parciales resueltos
    -- ========================================================================
    UPDATE posts SET body = $md$buenas gente, subo una carpeta de drive con 6 primeros parciales que resolví practicando para el parcial del cuatri pasado y los fui chequeando en consulta con Mendieta y Centeno.

están todos los clásicos que toman siempre en Paseo Colón: hallar función potencial acoplada con una EDO lineal para sacar $h(y)$, plano tangente con Cauchy-Dini y multiplicadores de Lagrange en intersección de cilindro con plano. ojalá les sirva!$md$
    WHERE subject_code = 'CB001' AND title = '6 primeros parciales resueltos paso a paso (mancilla / maulhardt)';

    UPDATE comments c SET body = $md$sos gigante lauta. el del 1C 2025 punto 2 (el de hallar $f(x)$ para que admita potencial en un recinto simplemente conexo) lo tomaron casi igual en el recu pasado cambiando un exponente nomás$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB001' AND p.title = '6 primeros parciales resueltos paso a paso (mancilla / maulhardt)'
      AND u.google_id = 'seed-u3-mcapon';

    UPDATE comments c SET body = $md$che en el parcial 4 ej 1b cuando evaluás $\nabla F$ en el $(1, -1, 2)$ ¿no te tendría que dar $-3$ en la derivada respecto de $y$? creo que te comiste un menos al derivar $x^2 y^3$, igual el planteo de Dini se entiende perfecto$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB001' AND p.title = '6 primeros parciales resueltos paso a paso (mancilla / maulhardt)'
      AND u.google_id = 'seed-u1-tszejnfeld';

    UPDATE comments c SET body = $md$uh tenés razón Tomi, puse $(-1)^2 = -1$ como un campeón jajaja. ahí subí una nota al lado del pdf en el drive aclarándolo, gracias por avisar!$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB001' AND p.title = '6 primeros parciales resueltos paso a paso (mancilla / maulhardt)'
      AND u.google_id = 'seed-u15-lciapponi';

    -- ========================================================================
    -- V8 · EJEMPLO 7: Sistemas Operativos (TA043) - while vs if en cond_wait
    -- ========================================================================
    UPDATE posts SET body = $md$en la práctica de sincronización cuando vimos productor-consumidor con mutex y condition variables, Patricio remarcó mil veces que si en el parcial ponemos:
```c
if (cantidad == 0) pthread_cond_wait(&hay_datos, &mutex);
```
está mal y te tachan todo el ejercicio, que va con `while (cantidad == 0)`.

pero no termino de entender por qué: si el productor produce un ítem y tira `signal`, despierta a un consumidor solo, ¿cómo podría pasar que cuando ese consumidor se despierta `cantidad` vuelva a ser `0`?$md$
    WHERE subject_code = 'TA043' AND title = 'por que hay que poner while y no if en el cond_wait de monitores?';

    UPDATE comments c SET body = $md$pasa por dos cosas (porque `pthreads` usa semántica **Mesa** y no **Hoare**):
1. cuando el productor hace `signal` y suelta el mutex, el consumidor $C_1$ que estaba durmiendo pasa a *ready* esperando agarrar el mutex. pero nadie te garantiza que $C_1$ agarre el mutex primero: si justo cae otro consumidor $C_2$ nuevo a hacer `lock(&mutex)`, el scheduler le puede dar el lock a $C_2$ antes que a $C_1$. entonces $C_2$ ve que `cantidad == 1`, se come el ítem, deja `cantidad == 0` y suelta el mutex. cuando por fin entra $C_1$ y sale del `cond_wait`, si tenías un `if` sigue de largo y lee de un buffer vacío.
2. además existen los *spurious wakeups* (despertares espurios): por cómo está hecho `futex` en el kernel de Linux, un hilo puede despertarse del `wait` sin que nadie haya tirado `signal`.

así que grabátelo a fuego: siempre `while (!condicion) wait()`$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'TA043' AND p.title = 'por que hay que poner while y no if en el cond_wait de monitores?'
      AND u.google_id = 'seed-u11-nzulaica';

    -- ========================================================================
    -- V8 · EJEMPLO 8: Modelación Numérica (CB051) - Flujo 2D
    -- ========================================================================
    UPDATE posts SET body = $md$buenas! somos dos de mecánica y una chica de civil haciendo el TP de simulación de flujo en cavidad (*lid-driven cavity*) para $Re = 1000$.

cuando discretizamos el término convectivo con diferencias centradas se nos va todo al demonio y diverge a menos que pongamos una grilla gigante, pero en Python con `numpy` nos tarda como 15 minutos cada corrida.

¿alguno sabe si conviene cambiar a esquema *upwind* aunque meta difusión numérica o estamos armando mal el solver? y de paso si a alguien de informática le copa sumarse al grupo para darnos una mano optimizando el código nos re sirve!!$md$
    WHERE subject_code = 'CB051' AND title = 'nos diverge la matriz del tp de flujo 2D en python + buscamos alguien de info para el grupo';

    UPDATE comments c SET body = $md$hola Mateo! en hidráulica nos pasó lo mismo cuando el número de Peclet de la malla ($\text{Pe} = \frac{u \cdot \Delta x}{\nu}$) pasa de $2$. con diferencias centradas te quedan coeficientes negativos en la diagonal vecina y te aparecen oscilaciones por todos lados.

si no quieren que el *upwind* de orden $1$ les planche todo el vórtice secundario, usen un esquema híbrido (que cambia a *upwind* solo en las celdas donde $\text{Pe} > 2$) y armen la matriz con `scipy.sparse` en formato CSR usando `spsolve` en vez de matriz densa de `numpy`, a nosotros nos bajó de 12 minutos a 3 segundos literal$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB051' AND p.title = 'nos diverge la matriz del tp de flujo 2D en python + buscamos alguien de info para el grupo'
      AND u.google_id = 'seed-u6-sklinger';

    UPDATE comments c SET body = $md$qué buen tema de TP! yo soy de informática pero sigo el foro porque el cuatri pasado hice el TP de concurrente paralelizando mallas de fluidos. si tienen dos `for` anidados en Python recorriendo los nodos $i, j$ para armar o iterar Gauss-Seidel, importen `numba` y pónganle arriba `@njit(parallel=True)` a la función: se los compila a código máquina como si fuera C sin tocar nada y vuela. ahí te mando mail Mateo por si todavía tienen lugar en el grupo!$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB051' AND p.title = 'nos diverge la matriz del tp de flujo 2D en python + buscamos alguien de info para el grupo'
      AND u.google_id = 'seed-u2-vcorrea';

    -- ========================================================================
    -- V8 · EJEMPLO 9: Probabilidad y Estadística (CB003) - Colab TCL y Markov
    -- ========================================================================
    UPDATE posts SET body = $md$buenas, les dejo un Google Colab y el repo de GitHub que fui armando mientras hacía las guías (sirve para Pérez, Bello, Kornblit, Sosa, etc).

tiene dos partes:
1. un script chiquito con `scipy.stats` para sacar las probabilidades y cuantiles de Normal, $\chi^2$, $t$-Student, Poisson, Binomial y Gamma sin tener que andar interpolando en la tabla de papel mientras hacen la guía.
2. 20 ejercicios resueltos de procesos de Poisson, cadenas de Markov (cómo armar la matriz $P$ y sacar el vector estacionario $\pi = \pi P$ sin hacer mil cuentas) y TCL con corrección por continuidad.$md$
    WHERE subject_code = 'CB003' AND title = 'Colab con calculadora de distribuciones + 20 ejercicios resueltos de TCL y Markov';

    UPDATE comments c SET body = $md$en Pérez también dejan usar la app del celu! lo que sí piden que escribas en la hoja el planteo de estandarización $P\!\left(Z \le \frac{x - \mu}{\sigma}\right)$ antes de poner el numerito$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB003' AND p.title = 'Colab con calculadora de distribuciones + 20 ejercicios resueltos de TCL y Markov'
      AND u.google_id = 'seed-u13-jmendana';

    -- ========================================================================
    -- V8 · EJEMPLO 11: Programación Concurrente (TB026) - Rust mpsc
    -- ========================================================================
    UPDATE posts SET body = $md$estoy armando el pool de workers para el TP individual en Rust y quiero que 4 threads consuman tareas de la misma cola. creé un `mpsc::channel()` pero cuando quiero clonar el `Receiver` (`rx`) para pasárselo a cada `thread::spawn` me dice que `Receiver` no implementa `Clone` (solo `Sender` es clonable).

le mandé `Arc<Mutex<Receiver<Tarea>>>` y compila, pero me hace ruido meter un mutex alrededor de un canal... ¿está bien hacer eso para la cátedra o me van a matar en la corrección?$md$
    WHERE subject_code = 'TB026' AND title = 'el borrow checker no me deja mover el receiver de un mpsc::channel adentro de varios threads';

    UPDATE comments c SET body = $md$es totalmente válido y de hecho es el patrón que muestra el libro oficial de Rust (*The Rust Programming Language*, cap. 20 cuando arman el `ThreadPool` del servidor web)!

el canal de la librería estándar se llama `mpsc` justamente por *Multiple Producer, Single Consumer*. como en la consigna del TP no nos dejan usar crates externos tipo `crossbeam-channel` (que sí tiene `mpmc`), la única forma con `std` de tener múltiples consumidores sacando de la misma cola es envolver el `rx` en `Arc<Mutex<mpsc::Receiver<T>>>`.

lo único que se fijan mucho Ariel y Pablo al corregir es que sueltes el lock del mutex **antes** de ponerte a ejecutar la tarea pesada:
```rust
let tarea = rx.lock().unwrap().recv();
```
y que el `MutexGuard` muera ahí mismo antes de procesar la tarea, sino serializás todos los workers y te queda secuencial jajaja$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'TB026' AND p.title = 'el borrow checker no me deja mover el receiver de un mpsc::channel adentro de varios threads'
      AND u.google_id = 'seed-u11-nzulaica';

    UPDATE comments c SET body = $md$ojo con lo que dice Nico al final!! si ponés `match rx.lock().unwrap().recv() { Ok(tarea) => procesar(tarea) ... }` el temporal del `MutexGuard` vive durante todo el `match` entero hasta la llave de cierre y te bloquea a los otros 3 threads mientras corre `procesar(tarea)`. ¡guardá el resultado del `recv()` en una variable `let` antes del `match`!$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'TB026' AND p.title = 'el borrow checker no me deja mover el receiver de un mpsc::channel adentro de varios threads'
      AND u.google_id = 'seed-u14-surbano';

    -- ========================================================================
    -- V8 · EJEMPLO 14: Organización del Computador (TB023) - RISC-V ra
    -- ========================================================================
    UPDATE posts SET body = $md$estoy haciendo los ejercicios de subrutinas en assembler RISC-V para el parcial y veo que en algunos resueltos al principio hacen:
```asm
addi sp, sp, -16
sw ra, 12(sp)
```
pero en otros ni tocan el `sp`. si mi función es una función hoja (no tiene ningún `jal` adentro), ¿me bajan puntos si no guardo `ra` en el stack o al revés me bajan por guardarlo al cohete?$md$
    WHERE subject_code = 'TB023' AND title = 'en RISC-V hace falta guardar ra en el stack si mi funcion no llama a ninguna otra?';

    UPDATE comments c SET body = $md$en una función hoja (*leaf procedure*) **no** hace falta guardar `ra` en el stack porque nadie te lo va a pisar! de hecho en los parciales de Volpi y de Benítez a veces te ponen como restricción *"sin realizar accesos innecesarios a memoria"*, y si armás stack frame para guardar `ra` en una función hoja que solo usa registros temporales (`t0..t6`) y argumentos (`a0..a7`) te descuentan puntos por hacer `sw`/`lw` de más.

ahora: si tu función es recursiva o llama a otra función con `jal`, o si necesitás usar algún registro salvado (`s0..s11`), ahí sí o sí tenés que restar al `sp` (acordate que en RISC-V el `sp` siempre se mantiene alineado a múltiplos de $16$ bytes por convención ABI!) y guardar `ra` y los `sX` que toques.$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'TB023' AND p.title = 'en RISC-V hace falta guardar ra en el stack si mi funcion no llama a ninguna otra?'
      AND u.google_id = 'seed-u17-rberruezo';

    -- ========================================================================
    -- V8 · EJEMPLO 15: Paradigmas de Programación (TB025) - Reduce
    -- ========================================================================
    UPDATE comments c SET body = $md$el acumulador de `reduce` puede ser cualquier estructura inmutable! no tiene por qué ser un número solo.

podés pasar como valor inicial del `reduce` un vector de dos elementos `[0 {}]` o un mapa `{:contador 0 :resultado {}}` y usar destructuring en los parámetros de la función anónima:
```clojure
(reduce (fn [[cont mapa] elem] [(inc cont) (assoc mapa elem cont)]) [0 {}] coleccion)
```
y si encima lo que querías hacer era simplemente tener el índice mientras recorrés, chusmeá `(map-indexed vector coleccion)` que ya te devuelve los pares `[indice elemento]` servidos en bandeja y no tenés ni que llevar el contador a mano!$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'TB025' AND p.title = 'como evitar usar recursividad explicita cuando necesito acumular dos cosas a la vez en funcional?'
      AND u.google_id = 'seed-u2-vcorrea';

    -- ========================================================================
    -- V8 · EJEMPLO 18: Análisis Matemático III (CB005) - Residuos y Laplace
    -- ========================================================================
    UPDATE posts SET body = $md$buenas, como vi que casi no hay material subido de Análisis III les paso un pdf con 18 ejercicios resueltos de las guías de Murmis y de González.

expliqué bien paso a paso cómo elegir el contorno (la semicircunferencia superior o el contorno con muesca cuando tenés un polo simple justo sobre el eje real usando el lema de las indentaciones) y cómo clasificar singularidades aisladas (evitable, polo de orden $m$ o esencial) sin tener que desarrollar toda la serie de Laurent entera cuando no te la piden.$md$
    WHERE subject_code = 'CB005' AND title = 'Ejercicios resueltos de integrales reales por Teorema de los Residuos y Transformada Z / Laplace';

    UPDATE comments c SET body = $md$uhh Franco te pasaste, en electricista e ingeniería electrónica necesitamos esto como el agua y nunca nadie sube nada de AM3. el truco para sacar el residuo de un cociente $\frac{P(z)}{Q(z)}$ como $\frac{P(z_0)}{Q'(z_0)}$ cuando es un cero simple de $Q$ ahorra media hora de cuentas$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB005' AND p.title = 'Ejercicios resueltos de integrales reales por Teorema de los Residuos y Transformada Z / Laplace'
      AND u.google_id = 'seed-u13-jmendana';

    -- ========================================================================
    -- V8 · EJEMPLO 20: Álgebra Lineal (CB002) - Autovalores de matriz 3x3
    -- ========================================================================
    UPDATE posts SET body = $md$estoy practicando los verdadero o falso de final y hay uno que dice:

> *"Sea $A \in \mathbb{R}^{3 \times 3}$ tal que $\det(A) = -5$. Entonces $A$ es diagonalizable en $\mathbb{R}$."*

yo sé que es falso porque puede tener autovalores complejos o multiplicidad geométrica menor a la algebraica, pero mi duda es: para armar un contraejemplo, ¿puedo poner una matriz de $3 \times 3$ que tenga los 3 autovalores complejos y ninguno real? ¿o sí o sí tiene que tener al menos uno real?$md$
    WHERE subject_code = 'CB002' AND title = 'si una matriz real de 3x3 tiene determinante negativo, puede no tener ningun autovalor real??';

    UPDATE comments c SET body = $md$sí o sí tiene al menos un autovalor real (y encima negativo)!

pensalo así: como $A$ es de $3 \times 3$ con coeficientes reales, su polinomio característico tiene grado $3$ (impar) y coeficientes reales. las raíces complejas de un polinomio real vienen siempre de a pares conjugados ($a + bi$ y $a - bi$), así que nunca podés tener $3$ complejas: o tenés $3$ reales, o tenés $2$ complejas conjugadas y $1$ real.

y como $\det(A) = \lambda_1 \cdot \lambda_2 \cdot \lambda_3 = -5 < 0$, y el producto de dos complejos conjugados da $(a + bi)(a - bi) = a^2 + b^2 > 0$, el autovalor real que queda suelto tiene que ser negativo sí o sí.

para armar el contraejemplo bien fácil de que **no** es diagonalizable en $\mathbb{R}$, ponete una matriz triangular con tres autovalores reales (por ejemplo $-5$, $1$ y $1$ en la diagonal) y metele un $1$ arriba del segundo $1$ para que el autovalor $\lambda = 1$ tenga multiplicidad algebraica $2$ pero geométrica $1$:
$$A = \begin{pmatrix} -5 & 0 & 0 \\ 0 & 1 & 1 \\ 0 & 0 & 1 \end{pmatrix}$$
esa tiene $\det(A) = -5$ y no es diagonalizable!$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB002' AND p.title = 'si una matriz real de 3x3 tiene determinante negativo, puede no tener ningun autovalor real??'
      AND u.google_id = 'seed-u7-fbarreneche';

    UPDATE comments c SET body = $md$otro contraejemplo re lindo usando una rotación en $\mathbb{R}^2$ es poner en el bloque de arriba a la izquierda la rotación de $90^\circ$, $\begin{pmatrix} 0 & -1 \\ 1 & 0 \end{pmatrix}$ (que no tiene autovalores reales porque su polinomio característico es $\lambda^2 + 1$), y abajo a la derecha el $-5$. tiene $\det = 1 \cdot (-5) = -5$ y no es diagonalizable en $\mathbb{R}$ porque le faltan autovalores reales$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB002' AND p.title = 'si una matriz real de 3x3 tiene determinante negativo, puede no tener ningun autovalor real??'
      AND u.google_id = 'seed-u6-sklinger';

    -- ========================================================================
    -- V9 · POST 21: CB001 · Intersección de dos cilindros
    -- ========================================================================
    UPDATE posts SET body = $md$buenas! estoy con el ej 14 de la guía de Stokes y me pide la circulación en la curva intersección entre $x^2 + y^2 = 4$ y $x^2 + z^2 = 4$ en el primer octante.

siempre que tengo cilindro con plano uso $\cos(t)$ y $\sin(t)$ y despejo la otra, pero acá como las dos son cuadráticas si pongo $x = 2\cos(t)$ ¿me queda $z = 2\cos(t)$ también? me re mareé con el dibujo$md$
    WHERE subject_code = 'CB001' AND title = 'alguien me explica como parametrizar la interseccion de dos cilindros?';

    UPDATE comments c SET body = $md$sii exacto! si estás en el primer octante donde $x, y, z \ge 0$, al restar las dos ecuaciones te queda $y^2 - z^2 = 0$, y como son positivos te queda $y = z$ (o sea, ¡la curva vive sobre el plano $y = z$!).

entonces parametrizás re fácil:
$$x(t) = 2\cos(t), \quad y(t) = 2\sin(t), \quad z(t) = 2\sin(t), \qquad t \in \left[0, \frac{\pi}{2}\right]$$
porque es primer octante. fijate que si hacés $x^2 + z^2$ te da $4\cos^2(t) + 4\sin^2(t) = 4$, así que verifica las dos superficies$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB001' AND p.title = 'alguien me explica como parametrizar la interseccion de dos cilindros?'
      AND u.google_id = 'seed-u28-clago';

    UPDATE comments c SET body = $md$mejor todavía: como la curva vive en el plano $y = z$, si te piden circulación por Stokes ni parametrices la curva, usá como superficie el pedazo de plano $z = y$ adentro del cilindro $x^2 + y^2 \le 4$! la normal del plano es constante, $\vec{n} = (0, -1, 1)$, y la integral doble sale en dos patadas$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB001' AND p.title = 'alguien me explica como parametrizar la interseccion de dos cilindros?'
      AND u.google_id = 'seed-u15-lciapponi';

    -- ========================================================================
    -- V9 · POST 22: CB001 · Cuádricas y coordenadas
    -- ========================================================================
    UPDATE posts SET body = $md$les dejo una hoja A4 que me hice con todos los gráficos de conos, paraboloides, hiperboloides de una y dos hojas y cómo quedan las ecuaciones cuando están desplazados.

atrás le puse la tablita de coordenadas polares, cilíndricas $(r, \theta, z)$ y esféricas $(\rho, \varphi, \theta)$ con el dibujo de dónde se mide cada ángulo en FIUBA porque en algunos videos de YouTube miden $\varphi$ al revés y después te dan mal los límites$md$
    WHERE subject_code = 'CB001' AND title = 'Resumen de graficos de cuadricas + cambio a cilindricas y esfericas con jacobianos';

    UPDATE comments c SET body = $md$gracias!! me re confundía el ángulo $\varphi$ de esféricas cuando el cono corta a una esfera desplazada en $z$, con el dibujito se ve re claro que sale con $\cos(\varphi)$ $md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB001' AND p.title = 'Resumen de graficos de cuadricas + cambio a cilindricas y esfericas con jacobianos'
      AND u.google_id = 'seed-u19-fcapra';

    -- ========================================================================
    -- V9 · POST 23: CB001 · Diferenciabilidad en (0,0)
    -- ========================================================================
    UPDATE posts SET body = $md$buenas! en un parcial viejo de Mancilla dan una función partida y piden analizar diferenciabilidad en $(0,0)$.

yo calculé por definición la derivada direccional para un versor genérico $\hat{v} = (a, b)$ y vi que cuando $a \neq 0$ y $b \neq 0$ el límite ni siquiera existe (o no es lineal en $a$ y $b$). con eso ya puedo poner directamente *"no es diferenciable"* ¿o en esta cátedra quieren sí o sí que plantee el límite de la definición de diferenciabilidad con la norma?$md$
    WHERE subject_code = 'CB001' AND title = 'para demostrar que f no es diferenciable en (0,0) alcanza con que no exista una derivada direccional?';

    UPDATE comments c SET body = $md$alcanza totalmente! por teorema, si $f$ es diferenciable en $P_0$ entonces existen **todas** las derivadas direccionales en $P_0$ y además cumplen:
$$f'(P_0, \hat{v}) = \nabla f(P_0) \cdot \hat{v}$$

así que por contrarrecíproco tenés 3 formas rápidas de refutar diferenciabilidad que en Mancilla te toman como válidas:
1. que $f$ no sea continua en $P_0$
2. que no exista alguna derivada direccional
3. que existan todas pero que $f'(P_0, \hat{v}) \neq \nabla f(P_0) \cdot \hat{v}$

el límite largo con la norma de $(h, k)$ solo tenés que hacerlo cuando **todas** las condiciones necesarias dan bien y tenés que probar que efectivamente **sí** es diferenciable$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB001' AND p.title = 'para demostrar que f no es diferenciable en (0,0) alcanza con que no exista una derivada direccional?'
      AND u.google_id = 'seed-u15-lciapponi';

    UPDATE comments c SET body = $md$ojo igual en el parcial: si usás la 3) escribí la frase *"como $f$ es diferenciable $\implies f'(P_0, \hat{v}) = \nabla f(P_0) \cdot \hat{v}$, y acá no se cumple, por contrarrecíproco no es diferenciable"*. Centeno dijo en clase que si tirás la cuenta sola sin enunciar la propiedad te bajan puntos$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB001' AND p.title = 'para demostrar que f no es diferenciable en (0,0) alcanza con que no exista una derivada direccional?'
      AND u.google_id = 'seed-u20-cdimatteo';

    -- ========================================================================
    -- V9 · POST 25: CB002 · Producto interno no canónico
    -- ========================================================================
    UPDATE posts SET body = $md$buenas! estoy haciendo un parcial de Vargas del año pasado donde definen el producto interno:
$$\langle x, y \rangle = x^T A y \qquad \text{con } A = \begin{pmatrix} 2 & 1 & 0 \\ 1 & 2 & 0 \\ 0 & 0 & 3 \end{pmatrix}$$
piden hallar el complemento ortogonal de $S = \operatorname{gen}\{(1, -1, 2)\}$.

yo planteé $(x_1, x_2, x_3) \cdot (1, -1, 2) = 0$ como hacía en el CBC pero en la resolución multiplican primero por la matriz $A$ y les queda otro plano nada que ver. siempre que te cambian el producto interno ¿hay que meter la matriz $A$ en el medio para ortogonalidad?$md$
    WHERE subject_code = 'CB002' AND title = 'duda con complemento ortogonal cuando el producto interno no es el canonico';

    UPDATE comments c SET body = $md$sii claro! "ortogonal" significa que $\langle u, v \rangle = 0$ con el producto interno que te define el ejercicio, **no** con el producto escalar común del CBC.

si el producto interno viene dado por una matriz simétrica definida positiva $A$, entonces:
$$\langle x, v \rangle = 0 \iff x^T A v = 0$$
el truquito para no hacer cuentas de más es calcular primero $w = A v$ (multiplicás la matriz $A$ por el generador de $S$), y recién a ese vector $w$ le hacés el producto escalar común con $(x_1, x_2, x_3) = 0$. ¡ahí te sale la ecuación del plano en 10 segundos!$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB002' AND p.title = 'duda con complemento ortogonal cuando el producto interno no es el canonico'
      AND u.google_id = 'seed-u4-jponti';

    UPDATE comments c SET body = $md$ojo también cuando en el punto b) te piden proyectar un vector sobre $S$ con ese producto interno: en la fórmula de proyección $\frac{\langle u, v \rangle}{\langle v, v \rangle} v$ tenés que usar el producto interno con $A$ tanto arriba como abajo en la norma al cuadrado! es la trampa clásica de Gabriela Vargas$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB002' AND p.title = 'duda con complemento ortogonal cuando el producto interno no es el canonico'
      AND u.google_id = 'seed-u34-bgarcia';

    -- ========================================================================
    -- V9 · POST 26: CB002 · Parciales Vargas
    -- ========================================================================
    UPDATE posts SET body = $md$buenas! subo los parciales que fuimos juntando en el grupo de WhatsApp de la comisión 01A de los lunes y miércoles a la mañana.

están resueltos por nosotros pero corregidos en clase práctica con Florencia Torlasco y Nora Peralta. hay varios de hallar la matriz de una TL en bases distintas de la canónica $M_{BB'}(T)$ y de roto-proyecciones en $\mathbb{R}^3$.$md$
    WHERE subject_code = 'CB002' AND title = '4 parciales y 3 recuperatorios resueltos de Catedra Vargas / Torlasco (2025-2026)';

    UPDATE comments c SET body = $md$uhh me viene bárbaro Juan Cruz, estaba buscando justo ejercicios de $M_{BB'}(T)$ con polinomios y matrices de $2 \times 2$ que en la guía hay re poquitos$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB002' AND p.title = '4 parciales y 3 recuperatorios resueltos de Catedra Vargas / Torlasco (2025-2026)'
      AND u.google_id = 'seed-u31-ltorres';

    -- ========================================================================
    -- V9 · POST 27: CB003 · Hipergeométrica vs Binomial
    -- ========================================================================
    UPDATE comments c SET body = $md$Silvia lo explicó el martes en la teórica! fijate si te dan el tamaño finito $N$ del lote o no:
- si te dicen *"se eligen 5 piezas de un lote de 40 piezas donde hay 6 defectuosas"*, al no reponer cambia la probabilidad en cada extracción y como $N = 40$ es chico vas sí o sí con $\text{Hipergeométrica}(N=40,\, K=6,\, n=5)$.
- en cambio si te dicen *"una máquina produce un 15% de piezas defectuosas y se toman 5 piezas al azar de la producción"*, se asume población infinita (o $N$ gigante) así que la probabilidad $p = 0.15$ se mantiene constante en cada pieza e independiza los ensayos $\to \text{Binomial}(n=5,\, p=0.15)$.

y acordate que si $N$ es muy grande respecto de $n$ ($n / N < 0.05$) podés aproximar la hipergeométrica por una binomial con $p = K / N$!$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB003' AND p.title = 'cuando se usa hipergeometrica vs binomial si el enunciado dice que sacan piezas de un lote?'
      AND u.google_id = 'seed-u13-jmendana';

    -- ========================================================================
    -- V9 · POST 29 & 30: CB100 · Dijkstra y Complejidades
    -- ========================================================================
    UPDATE comments c SET body = $md$muy buena pregunta Agus! Dijkstra falla porque es un algoritmo *greedy* que asume que cuando sacás un vértice $u$ del heap de mínimos, su distancia `dist[u]` ya es la definitiva y nunca más vas a encontrar un camino más corto hacia $u$ (por eso lo marcás como visitado y no lo volvés a procesar).

esa invariante solo se cumple si todos los pesos son $\ge 0$ (porque agregar más aristas a un camino nunca lo puede achicar). si tenés una arista negativa ($w \to u$ de peso $-10$), puede pasar que $u$ salga primero del heap con costo $5$, y más tarde proceses $w$ con costo $12$ que al pasar por la arista de $-10$ llegaría a $u$ con costo $2$, ¡pero $u$ ya salió del heap!

y ojo con la segunda pregunta que es re de parcial: si el grafo tiene pesos negativos en general usás Bellman-Ford que es $O(V \cdot E)$. **pero** como dijiste que tu grafo es un DAG (dirigido acíclico), no hace falta Bellman-Ford: sacás un orden topológico y relajás las aristas en ese orden en $O(V + E)$ lineal, incluso con pesos negativos!$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB100' AND p.title = 'por que Dijkstra no funciona con aristas de peso negativo aunque no haya ciclos negativos?'
      AND u.google_id = 'seed-u2-vcorrea';

    UPDATE comments c SET body = $md$ese exacto ejercicio de camino mínimo en un DAG con pesos negativos usando orden topológico en $O(V + E)$ lo tomaron en el recuperatorio del cuatri pasado! ténganlo re presente$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB100' AND p.title = 'por que Dijkstra no funciona con aristas de peso negativo aunque no haya ciclos negativos?'
      AND u.google_id = 'seed-u30-lsalluzzi';

    UPDATE comments c SET body = $md$che en el readme en la tabla de Hash cerrado pusiste que buscar en el peor caso es $O(1)$ y es $O(n)$ ($O(1)$ es en promedio bajo hipótesis de hashing uniforme), por si lo querés corregir para que nadie meta la pata en el parcialito!$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB100' AND p.title = 'Tabla de complejidades de todos los TDAs + Guia de seguimiento de ABB, AVL, Heap y Grafos'
      AND u.google_id = 'seed-u19-fcapra';

    -- ========================================================================
    -- V9 · POST 31: TA044 · Normalización 3FN vs FNBC
    -- ========================================================================
    UPDATE posts SET body = $md$estoy practicando normalización para el parcial y en un ejercicio me queda una relación $R(A, B, C)$ con $F = \{AB \to C,\; C \to B\}$.

las claves candidatas me dieron $AB$ y $AC$, así que está en 3FN (porque $B$ es primo) pero **no** está en FNBC porque $C$ no es superclave.

si la parto en $R_1(C, B)$ y $R_2(A, C)$ me queda en FNBC sin pérdida de información pero pierdo la dependencia $AB \to C$. en el examen ¿qué pretende Lucas Román que hagamos en este caso?$md$
    WHERE subject_code = 'TA044' AND title = 'cuando descompongo a FNBC y pierdo una dependencia funcional, en el parcial dejo 3FN o FNBC?';

    UPDATE comments c SET body = $md$depende de lo que pida la consigna, pero Lucas siempre dice que en el parcial escribas **las dos** cosas para mostrar que entendés el *trade-off*:
1. primero hacés el algoritmo de descomposición a 3FN (que te garantiza siempre unión sin pérdida y preservación de dependencias). acá como ya estaba en 3FN te queda $R(A, B, C)$ igual.
2. abajo ponés: *"Si se prioriza llegar a FNBC para eliminar toda redundancia causada por DF aunque no se preserve $AB \to C$, se descompone en $R_1(C, B)$ y $R_2(A, C)$."*

haciendo esa aclaración de 2 renglones te ponen el 100% del puntaje sea cual sea el criterio de la grilla$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'TA044' AND p.title = 'cuando descompongo a FNBC y pierdo una dependencia funcional, en el parcial dejo 3FN o FNBC?'
      AND u.google_id = 'seed-u26-kspasiuk';

    UPDATE comments c SET body = $md$buenísimo Kevin, hago eso de dejar escritas las dos opciones justificando que se pierde $AB \to C$ así me aseguro el punto. gracias!!$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'TA044' AND p.title = 'cuando descompongo a FNBC y pierdo una dependencia funcional, en el parcial dejo 3FN o FNBC?'
      AND u.google_id = 'seed-u21-msantoni';

    -- ========================================================================
    -- V9 · POST 33: TA043 · Paginación multinivel
    -- ========================================================================
    UPDATE comments c SET body = $md$sale siempre con la misma cuentita, miralo paso a paso:
1. Tamaño de página $= 4\text{ KB} = 2^{12}\text{ bytes} \implies$ los últimos $12$ bits de la dirección virtual son el `OFFSET`.
2. Te quedan $32 - 12 = 20\text{ bits}$ para numerar páginas.
3. Si una tabla tiene que entrar justo en una página de $4\text{ KB}$ ($2^{12}$ bytes) y cada entrada (PTE) mide $4\text{ bytes} = 2^2\text{ bytes}$, ¿cuántas entradas entran por tabla?
$$\frac{2^{12}}{2^2} = 2^{10} = 1024 \text{ entradas por tabla}$$
4. Para indexar $2^{10}$ entradas necesitás exactamente $10$ bits por nivel!

como tenías $20$ bits para páginas y cada nivel consume $10$ bits, te quedan $2$ niveles: $10\text{ bits}$ (Nivel 1) $+ 10\text{ bits}$ (Nivel 2) $+ 12\text{ bits}$ (Offset) $= 32\text{ bits}$ (esquema clásico de x86 32-bit)$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'TA043' AND p.title = 'como saco cuantos bits van para cada nivel de la tabla de paginas si me dicen que cada tabla entra justo en un marco?'
      AND u.google_id = 'seed-u35-nlongo';

    -- ========================================================================
    -- V9 · POST 34: TB021 · readlines() con bloque de código Python
    -- ========================================================================
    UPDATE comments c SET body = $md$**SII NO USES `readlines()` EN EL PARCIALITO!!** tanto en Essaya como en Guarna y Azcurra te lo marcan como error conceptual grave porque el archivo podría pesar 50 GB y no entrar en RAM.

siempre iterá línea por línea directo sobre el archivo o con `csv.reader`:
```python
import csv
with open(ruta, "r", encoding="utf-8") as archivo:
    lector = csv.reader(archivo)
    encabezado = next(lector, None)
    for fila in lector:
        # procesas la fila aca
```
con eso ocupás $O(1)$ de memoria por línea y los correctores quedan chochos$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'TB021' AND p.title = 'en el parcialito 2 se puede usar readlines() para leer un csv o te bajan todo el punto?'
      AND u.google_id = 'seed-u22-abocaccio';

    -- ========================================================================
    -- V9 · POST 37: CB051 · Modelación Numérica - Estabilidad RK4
    -- ========================================================================
    UPDATE posts SET body = $md$buenas! en la práctica vimos un sistema masa-resorte-amortiguador con dos constantes de tiempo muy distintas ($\lambda_1 = -1$ y $\lambda_2 = -10000$).

si Runge-Kutta 4 tiene error de truncamiento $O(h^4)$ que es muchísimo más preciso que Euler implícito $O(h)$, ¿por qué en el laboratorio con RK4 se iba al infinito a menos que pusiéramos un paso $h = 0.0001$ minúsculo y con Euler implícito andaba bien con $h = 0.1$?$md$
    WHERE subject_code = 'CB051' AND title = 'cuando una EDO es stiff (rigida) por que conviene Euler implicito en vez de Runge-Kutta de orden 4?';

    UPDATE comments c SET body = $md$porque el problema en los sistemas rígidos (*stiff*) no es la precisión sino la **estabilidad absoluta**!

la componente rápida $e^{-10000 t}$ desaparece físicamente casi al instante (en $t = 0.001$ ya vale $\approx 0$), así que no necesitás paso chico para dibujarla bien. pero en cualquier método **explícito** (Euler explícito, RK2, RK4), la región de estabilidad es acotada: para que el término rápido no explote numéricamente necesitás que $|h \cdot \lambda_{\max}| < C$ (en RK4 es $\approx 2.78$), lo que te obliga a usar:
$$h < \frac{2.78}{10000} = 0.000278$$
durante toda la simulación!

en cambio Euler implícito o Crank-Nicolson son $A$-estables (su región de estabilidad abarca todo el semiplano izquierdo $\operatorname{Re}(h\lambda) < 0$), así que podés elegir $h$ según la escala lenta ($\lambda_1 = -1$) sin que explote nunca$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB051' AND p.title = 'cuando una EDO es stiff (rigida) por que conviene Euler implicito en vez de Runge-Kutta de orden 4?'
      AND u.google_id = 'seed-u33-dschwarz';

    -- ========================================================================
    -- V9 · POST 39: CB024 · Física para Informática - Gauss eléctrico
    -- ========================================================================
    UPDATE posts SET body = $md$buenas! en el ej 8 de electroestática tenemos un alambre infinito con densidad $\lambda$ positiva en el eje y rodeándolo un cascarón cilíndrico conductor descargado de radio interior $a$ y exterior $b$.

entiendo que adentro de la carne del conductor ($a < r < b$) el campo $\vec{E} = \vec{0}$ porque está en equilibrio electroestático, pero cuando me piden las densidades superficiales inducidas $\sigma_a$ y $\sigma_b$ me mareo con los signos y las superficies gaussianas. ¿alguien me tira un centro?$md$
    WHERE subject_code = 'CB024' AND title = 'campo electrico adentro de la carne de un conductor cilindrico hueco con una carga lineal en el eje';

    UPDATE comments c SET body = $md$tomate un cilindro gaussiano de radio $r$ metido adentro del metal (con $a < r < b$) y largo $L$.

como en el metal $E = 0$, el flujo por esa gaussiana es $0 \implies$ por Ley de Gauss la carga neta encerrada adentro de $r$ tiene que ser $0$!
adentro de esa gaussiana tenés el alambre central (carga $+\lambda L$) y la pared interna de radio $a$ del conductor (carga $Q_{\text{int}} = \sigma_a \cdot 2\pi a L$).

para que sumen $0$:
$$Q_{\text{int}} = -\lambda L \implies \sigma_a = -\frac{\lambda}{2\pi a}$$
y como el cascarón conductor estaba originalmente descargado ($Q_{\text{total}} = 0$), la carga $+\lambda L$ que faltó adentro se tuvo que ir a la superficie externa de radio $b$:
$$\sigma_b = +\frac{\lambda}{2\pi b}$$ $md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB024' AND p.title = 'campo electrico adentro de la carne de un conductor cilindrico hueco con una carga lineal en el eje'
      AND u.google_id = 'seed-u16-adiazm';

    -- ========================================================================
    -- V9 · POST 44: TA047 · Ciencia de Datos - PCA y estandarización
    -- ========================================================================
    UPDATE comments c SET body = $md$te olvidaste de escalar las variables con `StandardScaler` antes de aplicar PCA!!

como PCA busca las direcciones de máxima varianza y la varianza depende de las unidades al cuadrado, una columna en millones de pesos tiene una varianza del orden de $10^{12}$ mientras que la edad en años tiene varianza $\sim 100$. si no llevás todas las columnas a media $0$ y desvío $1$ antes, la PC1 apunta directo a la variable con los números más grandes.

metele `StandardScaler()` antes del `PCA(n_components=2)` y vas a ver cómo se reparte bien la varianza explicada$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'TA047' AND p.title = 'por que la primera componente principal de PCA me queda 99.9% alineada con una sola columna del dataset?'
      AND u.google_id = 'seed-u4-jponti';

    -- ========================================================================
    -- Datos demo de perfil dev (si ya estuvieran cargados en la base local)
    -- ========================================================================
    UPDATE posts SET body = $md$¿Por qué son $2^n - 1$ movimientos?$md$
    WHERE subject_code = 'CB100' AND title = 'Torres de Hanoi: no entiendo la cantidad de movimientos';

    UPDATE comments c SET body = $md$La recurrencia es $T(n) = 2 \cdot T(n-1) + 1$ con $T(1) = 1$. Si lo desarrollás llegás a $2^n - 1$.$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB100' AND p.title = 'Torres de Hanoi: no entiendo la cantidad de movimientos'
      AND u.google_id = 'demo-foros-camila';

    UPDATE comments c SET body = $md$Después de $k$ pasos quedan $\frac{n}{2^k}$ elementos. Termina cuando $\frac{n}{2^k} = 1$, o sea $k = \log_2(n)$.$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB100' AND p.title = '¿Por qué la búsqueda binaria es O(log n)?'
      AND u.google_id = 'demo-foros-lucia';

    UPDATE comments c SET body = $md$Y si $n$ es grande y $p$ chico, la Binomial se aproxima con una Poisson de $\lambda = n \cdot p$.$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB003' AND p.title = '¿Cuándo uso Binomial y cuándo Poisson?'
      AND u.google_id = 'demo-foros-lucia';

    UPDATE comments c SET body = $md$Es la probabilidad, bajo $H_0$, de observar algo tan extremo como tu muestra. Como $0.03 < 0.05$, rechazás $H_0$ al $5\%$.$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB003' AND p.title = '¿Qué significa un p-valor de 0,03?'
      AND u.google_id = 'demo-foros-sofia';

    UPDATE comments c SET body = $md$El promedio de muchas variables independientes es aproximadamente normal: lo estandarizás con media $\mu$ y desvío $\frac{\sigma}{\sqrt{n}}$.$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB003' AND p.title = '¿Para qué sirve el Teorema Central del Límite en los ejercicios?'
      AND u.google_id = 'demo-foros-martin';

    UPDATE comments c SET body = $md$Con el determinante del hessiano: si es positivo y $f_{xx} > 0$ es mínimo, si $f_{xx} < 0$ es máximo; si es negativo, punto silla.$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB001' AND p.title = '¿Cómo clasifico un punto crítico con el hessiano?'
      AND u.google_id = 'demo-foros-julian';

    UPDATE comments c SET body = $md$Cuando la región o el integrando tienen simetría circular. No te olvides del jacobiano $r$.$md$
    FROM posts p, users u
    WHERE c.post_id = p.id AND c.author_id = u.id
      AND p.subject_code = 'CB001' AND p.title = '¿Cuándo conviene pasar a coordenadas polares?'
      AND u.google_id = 'demo-foros-camila';
END $v28$;
