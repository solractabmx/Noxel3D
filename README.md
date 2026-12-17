# SolraCraft

**SolraCraft** es un proyecto de sandbox voxel 3D para Android, basado en el código comunitario original **Noxel3D**. Esta continuación busca fortalecer el motor existente, mejorar su rendimiento en dispositivos móviles y ampliar sus herramientas sin perder compatibilidad innecesariamente.

**Idioma principal:** español. **Segundo idioma:** inglés. La aplicación inicia en español y permite cambiar el idioma desde Ajustes.

[English version / Versión en inglés](README.en.md)

## Estado del proyecto

El proyecto se encuentra en desarrollo activo. Los cambios recientes se han centrado en la identidad de SolraCraft, la seguridad del sistema de mods, el recorrido de bloques, la generación y construcción asíncrona de chunks, y la sincronización de datos del mundo.

> **Importante:** todavía no se ha ejecutado una compilación Android completa ni pruebas dentro del juego para esta rama. Los cambios descritos como revisados han pasado inspección estática del código, no una validación de ejecución.

## Base actual del motor

- Aplicación Android que requiere OpenGL ES 3.0.
- Mundo voxel con chunks y generación procedural de terreno.
- Renderizado de bloques y mallas sólidas y de agua.
- Movimiento en primera persona, controles táctiles y colisiones.
- Inventario, objetos, recetas y fabricación.
- Efectos de sonido y audio ambiental.
- Componentes de multijugador por red local (LAN).
- Lenguaje funcional de scripts y formato de mods `.noxelmod`.
- Herramientas internas para modelos 3D de objetos.

## Mejoras incorporadas en esta continuación

- Identidad de aplicación SolraCraft y namespace Android `com.solractabmx.craft`.
- Límites de tamaño y cantidad para archivos de mods.
- Límite de conexiones simultáneas del servidor LAN y tiempo máximo para completar el saludo inicial.
- Recorrido DDA para seleccionar bloques.
- Generación de chunks mediante una cola de trabajo acotada.
- Construcción de mallas sólidas y de agua en hilos de trabajo, con creación de recursos OpenGL en el hilo gráfico.
- Copias sincronizadas de regiones del mundo para evitar leer bloques mientras se modifican.
- Lecturas de bloques sin generación síncrona en las rutas críticas de física y raycast.
- Cola de mensajes multijugador limitada y procesamiento por presupuesto de fotogramas.
- Interfaz con español predeterminado e inglés seleccionable.

## Idiomas

Los recursos de idioma se organizan de esta manera:

- `app/src/main/res/values/strings.xml`: español, idioma principal y predeterminado.
- `app/src/main/res/values-en/strings.xml`: inglés.
- `LocaleManager.java`: aplica el idioma seleccionado antes de cargar las pantallas.
- `GameSettings.java`: guarda la preferencia de idioma en el dispositivo.

La selección se realiza desde **Ajustes → Idioma**. Cambiarla reinicia la pantalla principal para aplicar los recursos. Los nombres de mundos, nombres de mods y contenido creado por usuarios se conservan tal como fueron escritos.

## Identidad y compatibilidad

- Nombre de la aplicación: **SolraCraft**
- Namespace Android: `com.solractabmx.craft`
- Responsable de esta continuación: **SolracTabMX**
- Nombre del proyecto original: **Noxel3D**

El namespace de recursos Android es `com.solractabmx.craft`. Las clases existentes del motor permanecen temporalmente en el paquete Java `com.noxel3d` para reducir riesgos durante la migración. Las actividades y referencias a recursos se enlazan explícitamente. La reubicación completa de paquetes queda pendiente hasta disponer de una base de compilación y pruebas reproducible.

## Estructura y documentación

- [API para mods](docs/API.es.md)
- [Lenguaje de scripts Noxel](docs/LANGUAGE.es.md)
- [Modelado 3D interno](docs/MODELLING.es.md)
- [Créditos y procedencia](docs/ATTRIBUTION.md)
- [Índice de documentación](docs/README.md)
- [Ejemplos de mods](examples/)

Los documentos originales en inglés se conservan en `docs/API.md`, `docs/LANGUAGE.md` y `docs/MODELLING.md`.

## Entorno de desarrollo y compilación

El repositorio utiliza actualmente el formato de proyecto CodeAssist definido en `app/module.toml`.

- SDK de compilación: Android SDK 36.
- SDK mínimo: 29.
- SDK objetivo: 36.
- Nivel de lenguaje del motor actual: Java 8.
- No hay un Gradle Wrapper ni una configuración Gradle estándar en la raíz del repositorio.

Por ahora, abre el proyecto con una versión de CodeAssist compatible con `module.toml`. La estandarización del sistema de compilación y la incorporación de pruebas automatizadas forman parte del trabajo pendiente.

## Hoja de ruta

1. Establecer una compilación reproducible y pruebas automatizadas.
2. Probar en dispositivos reales el streaming de chunks, las colisiones y la edición de bloques.
3. Medir FPS, memoria y tiempos de generación en dispositivos de distintas capacidades.
4. Seguir revisando física, fluidos, persistencia y sincronización LAN.
5. Mejorar controles táctiles, ajustes gráficos y experiencia de juego.
6. Ampliar la API de mods con validaciones seguras.
7. Incorporar Kotlin gradualmente en módulos nuevos de Android sin reescribir de golpe el motor Java.

## Créditos y procedencia

SolraCraft es una continuación del proyecto comunitario **Noxel3D**. Se reconoce el nombre y la implementación original; este repositorio no atribuye esa autoría original a SolracTabMX.

El proyecto fue obtenido de un foro de desarrolladores cuyas reglas, según la información proporcionada para esta continuación, permiten publicar trabajos originales o de código abierto para su uso, modificación o consumo. El repositorio importado no incluía el nombre del autor original ni una licencia independiente. Si se recuperan la publicación original, el autor o los términos exactos de redistribución, se añadirán aquí sin inventar atribuciones.

**SolracTabMX** es responsable de la identidad SolraCraft y de los cambios originales realizados en esta continuación.

## Licencia

No se encontró un archivo de licencia independiente en el código importado. No se declara MIT, Apache-2.0 ni otra licencia SPDX hasta confirmar que los términos del código original y de todos los recursos incluidos permiten esa redistribución y relicenciamiento.
