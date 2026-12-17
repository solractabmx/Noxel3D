# API de Noxel script

Referencia de todas las funciones que puede utilizar un mod. Todas están disponibles en cada archivo `.noxel`.

## Declaraciones

Estas funciones crean las entradas que el juego lee de la lista final de un mod.

### block(id, color)

Crea un bloque cúbico que se puede colocar, como piedra o madera.

- `id`: letras minúsculas, números y `_`; debe comenzar con una letra. Ejemplo: `"ruby"`.
- `color`: color en formato `"#rrggbb"`. La textura del bloque utiliza ese color con un poco de ruido visual.

Devuelve un registro de bloque. Dentro del juego, el bloque se identifica como `mod:id`, donde `mod` es el nombre del archivo del mod sin la extensión `.noxelmod`.

### item(id, color)

Crea un objeto que puedes llevar, pero que no puedes colocar como bloque, por ejemplo una gema o un fragmento. Se muestra como un sprite plano en la mano y en el suelo.

Se aplican las mismas reglas que en `block`.

### recipe(input, output, perInput)

Cuando la cuadrícula de fabricación contiene cualquier cantidad de `input`, produce esa cantidad multiplicada por `perInput` de `output`. La fabricación es instantánea.

- `input`, `output`: un nombre de este mod (`"ruby"`), de otro mod (`"other:gem"`) o un nombre integrado: `grass`, `dirt`, `stone`, `bedrock`, `log`, `leaves`, `planks`, `stick`, `blueberry`, `bush`.
- `perInput`: número entero igual o mayor que 1.

Una receta acepta cualquier cantidad de su ingrediente. La cuadrícula debe contener únicamente ese ingrediente.

## Texto y números

| Función | Devuelve |
| --- | --- |
| `str(x)` | El texto de cualquier valor |
| `len(x)` | La longitud de una lista, texto o registro |
| `min(a, b)`, `max(a, b)` | El menor o mayor de dos números |
| `abs(x)` | El valor absoluto de un número |
| `floor(x)` | El mayor entero que no supera a `x` |

## Listas

| Función | Devuelve |
| --- | --- |
| `range(n)` | `[0, 1, ..., n-1]`, para valores de `n` entre 0 y 1000 |
| `map(f, xs)` | Una lista nueva con `f` aplicada a cada elemento |
| `filter(f, xs)` | Los elementos para los que `f` devuelve `true` |
| `append(xs, x)` | Una lista nueva con `x` agregado al final |
| `get(c, k)` | El elemento `k` de una lista o el campo `k` de un registro |
| `sum(xs)` | La suma de una lista de números |

## Registro de mensajes

### log(value)

Escribe el texto de `value` en el registro de Android con la etiqueta `noxelmod`. No aparece dentro del juego. Úsalo para revisar valores mientras desarrollas un mod.

## Límites

- Entre todos los mods, se pueden agregar como máximo 16 bloques y 16 objetos.
- Los identificadores y nombres deben ser únicos dentro de cada mod.
- Un archivo no puede ejecutar `use` sobre sí mismo, ni directa ni indirectamente.

## Texturas

### texture(name, file)

Asigna una imagen a un bloque u objeto creado por este mod en lugar de utilizar su color plano.

- `name`: bloque u objeto perteneciente a este mod.
- `file`: archivo PNG dentro del ZIP del mod, por ejemplo `"ruby.png"`. Se acepta cualquier tamaño; la imagen se escala a 16 × 16 píxeles con bordes definidos. Los píxeles transparentes se recortan del bloque o sprite.

## Comportamiento de bloques

### drop(block, item, count)

Al romper `block`, entrega `count` unidades de `item` en lugar del propio bloque. `count` debe ser un entero de 1 o más. También funciona con bloques integrados: `drop("stone", "stick", 1)`.

### hardness(block, factor)

Multiplica el tiempo necesario para romper un bloque. El valor `2` tarda el doble y `0.5` tarda la mitad. `factor` debe ser mayor que 0.

### passable(block, yes)

Con `yes = true`, el bloque permite el paso de jugadores y objetos, y es transparente: los bloques que están detrás siguen dibujándose. Con `yes = false`, recupera el comportamiento normal.

## Generación del mundo

Las reglas se comprueban al generar cada chunk. Los resultados dependen únicamente de la semilla del mundo y de la posición, por lo que todos los jugadores ven el mismo mundo.

### scatter(block, on, one_in, min_y, max_y)

Coloca `block` encima de `on` aproximadamente en una de cada `one_in` columnas, cuando el bloque superior sea `on` y la altura esté entre `min_y` y `max_y`. Sirve para flores, rocas y otros elementos que aparecen en el suelo.

### ore(block, inside, one_in, min_y, max_y)

Reemplaza `inside` por `block` aproximadamente en uno de cada `one_in` bloques, dentro del intervalo de altura indicado. Sirve para minerales y vetas dentro de la piedra.

Las alturas permitidas van de -64 a 47, de acuerdo con los límites verticales actuales del mundo. Las reglas que hagan referencia a un bloque inexistente en el mundo producen un error.

## Ejemplo

    fn shard(name) = item(name, "#ff6f8a")

    [
      block("ruby", "#c02030"),
      map(shard, ["shard", "gem"]),
      recipe("stick", "shard", 2)
    ]

Consulta `examples/ruby/` para ver un mod completo con dos archivos de script, una textura PNG, una regla de drop, un cambio de dureza, mineral en piedra y una receta.
