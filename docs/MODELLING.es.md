# Modelado 3D interno

Los modelos de objetos se definen mediante datos, no en Java. Son internos del motor y los mods no pueden acceder a ellos.

## Ubicación de los componentes

- `assets/models/items.model`: definiciones de modelos. Se lee una vez al iniciar mediante `Models.load(context)`, llamado desde las pantallas principal y de juego.
- `engine/model/ModelFile`: analiza el archivo. Si ocurre un error, indica la línea; si no se puede analizar el archivo, el juego registra el error y los objetos utilizan sprites como alternativa.
- `engine/model/Models`: registro de modelos. Construye cada modelo cuando se utiliza por primera vez y lo guarda en caché.
- `engine/model/Mesh`, `Transform`, `Primitives`: componentes básicos para crear triángulos, mover y girar elementos, y construir cajas y esferas.
- `engine/render/ItemModels`: conecta un objeto con el modelo que tiene el mismo nombre.

## Formato del archivo

```
model stick
  held 0.9                     multiplicador de tamaño en la mano
  drop 0.7                     multiplicador de tamaño en el suelo
  box size=0.055,0.46,0.055 tile=stick

model blueberry
  sphere r=0.15 at=0,-0.12,0 tile=blueberry
```

- `box size=hx,hy,hz`: caja con esas semidimensiones.
- `sphere r=R lat=L lon=N`: forma redonda (`lat` y `lon` tienen valores predeterminados de 6 y 8).
- Cada parte también admite `at=x,y,z` (posición), `rot=x,y,z` (rotación en grados, primero X, luego Y y finalmente Z) y `tile=name` (bloque cuya textura utiliza la parte).
- Las líneas que comienzan con `#` son comentarios.

## Agregar un modelo de objeto

1. Agrega un bloque `model <nombre del objeto>` a `items.model`, con sus partes y los tamaños `held` y `drop`.
2. Asigna la textura del objeto en `TextureAtlas`. Los modelos utilizan las texturas de los bloques, por lo que conviene utilizar una textura opaca en las caras 3D.

El objeto utiliza el modelo que tiene su mismo nombre, así que no es necesario modificar Java.

## Límites

- `BlockOverlay` admite 1,500 vértices por modelo. Si un modelo necesita más, se debe aumentar ese límite.
- Los modelos se guardan en caché. Los cambios al archivo se aplican al iniciar la aplicación nuevamente.
