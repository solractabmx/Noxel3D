# Diseño seguro del LOD — SolraCraft

## Estado

- Etapa 1 (separación visual sin pérdida): implementada en la rama de trabajo; pendiente de compilación y prueba en dispositivo.
- Etapa 2 (elegibilidad conservadora): clasificador inicial implementado; aún no conectado a selección de malla ni probado en dispositivo.
- Etapa 3 (prototipo de superficie y bordes): `buildSurfaceLod()` genera mallas CPU de paso 2 (LOD1) y paso 4 (LOD2), conserva una banda perimetral a resolución completa y construye paredes laterales conservadoras frente a vecinos más bajos. No se publica en GPU ni sustituye la malla normal.
- Etapa 4 (coordinación de vecindario): compuerta conservadora implementada en `LodCoordinator`; exige que los ocho vecinos estén elegibles y soliciten el mismo nivel. Todavía no está conectada al renderer.
- La selección y publicación real de LOD siguen pendientes; todos los chunks continúan dibujándose en LOD0.
- El LOD todavía no está activo y no cambia el formato de mundos, las partidas guardadas ni el protocolo LAN.

## Hallazgos de la inspección

- Los chunks miden 16 × 112 × 16 bloques y abarcan Y=-64..47.
- `ChunkMesher` crea una malla greedy de cubos, añade los bloques tipo `CROSS` y genera el agua por separado.
- Los árboles usan `LOG` y `LEAVES`; los arbustos usan `BUSH`.
- Las cuevas se generan como huecos reales dentro del volumen, no como una textura superficial.
- Los mods pueden introducir bloques cúbicos personalizados. Su definición actual no indica si son terreno, vegetación u objetos.
- Los chunks editados por jugadores se identifican con `Chunk.isModified()`, pero esa marca no clasifica cada bloque.
- El renderer mantiene una malla sólida y otra de agua por chunk; las revisiones de malla descartan resultados obsoletos.

## Reglas que no se deben romper

1. El LOD será exclusivamente visual: no modificará bloques, colisiones, raycast, inventario, guardado, generación, fluidos ni LAN.
2. Nunca se aplicará una reducción volumétrica genérica a un chunk que pueda contener cuevas, bloques especiales, construcciones o contenido de mods.
3. Las mallas de agua seguirán separadas y no se simplificarán junto con el terreno.
4. Las ediciones del jugador deben conservarse exactamente. Mientras no exista una clasificación por bloque, un chunk editado debe permanecer en LOD0.
5. Los bloques de mods deben permanecer en LOD0 por defecto hasta que el sistema de contenido permita declarar explícitamente su categoría visual.
6. Los chunks cercanos y las zonas de transición deben conservar bordes compatibles. No se aceptan grietas visibles ni caras duplicadas.
7. Los objetos no pueden desaparecer por una simplificación del terreno. La separación de objetos debe ser una salida adicional de malla, no una eliminación de bloques de la fuente.
8. Cada resultado CPU debe llevar la revisión y el nivel LOD solicitado; el renderer debe descartar resultados antiguos y liberar los recursos GPU sustituidos en el hilo GL.

## Clasificación visual prevista

- **Terreno:** superficie natural que puede admitir simplificación cuando se demuestre que el volumen es seguro.
- **Objetos:** troncos, hojas y bloques con renderizado `CROSS` (incluidos arbustos). Se emiten a una malla visual independiente; esto no reduce su detalle.
- **Contenido especial:** cuevas, ores expuestos, bloques cúbicos personalizados, estructuras y bloques colocados por jugadores. Se conserva en LOD0. Los bloques personalizados `CROSS` se separan por su tipo de renderizado, pero tampoco reciben simplificación.
- **Agua:** malla independiente, sin cambios en esta fase.

Los bloques cúbicos personalizados de mods se consideran contenido especial por defecto. No se inferirá su categoría a partir del nombre, textura o color.

## Implementación por etapas

### Etapa 1 — Separación sin pérdida (implementada; falta prueba en dispositivo)

- `ChunkMesher.buildSeparated()` produce mallas independientes de terreno y objetos.
- Los bloques vecinos de ambas capas siguen participando en la misma prueba de visibilidad; no se borran caras por separar las salidas.
- El agua continúa como malla independiente.
- `ChunkRenderer` transporta, publica, dibuja y retira la capa de objetos junto con la malla sólida.
- Se conserva el límite total de 4 MiB para las dos mallas CPU combinadas.
- Se mantiene el método combinado anterior para compatibilidad con otros posibles llamadores.
- Verificación estática de integración: 10 comprobaciones de código pasaron. No equivale a compilación ni a prueba visual.

### Etapa 2 — Elegibilidad conservadora

- Inspeccionar el snapshot real del chunk, no asumir que el generador produjo terreno limpio.
- Rechazar LOD para chunks editados, con bloques de mods o con cavidades/elementos que no estén soportados por el simplificador.
- Si falta información o hay duda, usar LOD0.

### Etapa 3 — Prototipo de superficie y transición conservadora (parcial)

- `buildSurfaceLod()` genera una superficie CPU para `step=2` y `step=4` solo después de pasar el clasificador seguro.
- Se conserva una banda perimetral de celdas a resolución completa; la zona interior usa celdas gruesas alineadas con esa banda.
- Se corrige el muestreo del vértice exterior: la coordenada 16 usa la última columna interior del chunk, no la columna del vecino.
- Se generan paredes por segmento de un bloque en los cuatro bordes; cada segmento admite alturas distintas en sus dos extremos.
- Si los perfiles propios y vecinos se cruzan dentro de un segmento, la pared se divide en un triángulo en el punto exacto de intersección y solo se emite el lado donde este chunk es más alto.
- Las cuatro esquinas validan las dos columnas laterales y la columna diagonal. Si no coinciden en altura, se rechaza el LOD para evitar un cierre ambiguo.
- Las columnas vecinas deben ser naturales, continuas y sin bloques especiales. El renderer todavía no consume estas mallas: LOD0 sigue activo.

### Etapa 4 — Coordinación de niveles (compuerta inicial implementada)

- `LodCoordinator.resolveLevel()` acepta LOD1 o LOD2 únicamente si los ocho vecinos también solicitan exactamente ese nivel y todos pasaron la validación de superficie.
- Si falta un arreglo, su tamaño no es ocho, un vecino no es elegible o los niveles difieren, devuelve LOD0.
- LOD0 no requiere elegibilidad de vecinos y funciona como fallback universal.
- La clase es determinista y no toca mundo, guardado, LAN ni OpenGL. Aún falta conectarla a la captura de snapshots, a la selección por distancia y al renderer; por tanto, no activa LOD visual.

### Etapa 5 — Objetos y selección adaptativa

- Definir niveles de detalle independientes para objetos.
- No retirar árboles, hojas ni vegetación solo porque el terreno use un LOD inferior.
- Seleccionar el nivel por distancia y calidad, con histéresis para evitar cambios constantes.
- Medir vértices, memoria CPU/GPU y tiempo de construcción antes de afirmar que hay una mejora.

## Criterios de aceptación

- La separación de mallas no cambia la geometría visible en LOD0.
- No se pierden bloques ni aparecen huecos en cuevas, construcciones, árboles, vegetación, agua o contenido de mods.
- No aparecen grietas en los límites entre niveles, incluidos bordes planos, perfiles variables y esquinas.
- Las columnas vecinas ausentes o con contenido no natural provocan fallback a LOD0; la coordinación explícita con el estado de modificación de vecinos queda pendiente de integración.
- Los perfiles variables se subdividen por segmento; los cruces se triangulan y las esquinas que no comparten altura provocan fallback a LOD0.
- Las ediciones siguen visibles después de reconstruir una malla.
- Los resultados asíncronos obsoletos no sustituyen mallas nuevas.
- Se documentan mediciones comparables de vértices, bytes y tiempo de construcción.
- Si una condición de seguridad no puede demostrarse, el chunk se dibuja en LOD0.

## Archivos que previsiblemente participarán

- `world/ChunkMesher.java`
- `world/MeshData.java`
- `engine/render/ChunkMesh.java`
- `engine/render/ChunkRenderer.java`
- `world/LodCoordinator.java`
- Posteriormente, metadatos de clasificación visual en el registro de contenido y documentación para mods.

No se deben modificar `WorldSave`, el formato de guardado ni el protocolo de red para implementar LOD.
