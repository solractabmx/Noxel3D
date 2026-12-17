# Noxel script: lenguaje para mods

Noxel script es un lenguaje funcional pequeño y estático. Los valores no cambian después de crearse, las funciones no tienen efectos secundarios y el valor de un archivo es el resultado de su última expresión. Se utiliza para describir los mods: bloques, objetos y recetas que agregan.

## Archivos

Un mod es un archivo `.noxelmod`, que es un archivo ZIP. Contiene:

- `main.noxel` (obligatorio). Su último valor es la lista que lee el juego.
- Cualquier cantidad de archivos `.noxel` adicionales, que se cargan mediante `use`.

El juego lee todos los archivos `.noxelmod` de la carpeta de mods al iniciar y vuelve a leerlos cuando instalas o eliminas un mod desde Ajustes.

## Comentarios

    # todo lo que aparece después de # en una línea es un comentario

## Valores

| Tipo | Ejemplos |
| --- | --- |
| Número | `1`, `2.5`, `0.25` |
| Texto | `"hello"`, `"line\nbreak"` (escapes: `\n \t \" \\`) |
| Verdadero o falso | `true`, `false` |
| Lista | `[1, 2, "a"]`, `[]` |
| Registro | `{name: "ruby", size: 3}`, se consulta con `r.name` o `get(r, "name")` |
| Función | Un nombre creado con `fn` o una función integrada como `str` |
| Nada | El resultado de `log` |

Las listas y los registros no se pueden modificar. Utiliza `append` para obtener una lista nueva.

## Nombres

    let size = 4
    let area = size * size

Cada nombre se define una sola vez. Definir el mismo nombre dos veces en un archivo produce un error. Las funciones del archivo pueden utilizar cualquier nombre definido en ese mismo archivo.

## Funciones

    fn double(x) = x * 2
    fn add(a, b) = a + b

    let four = double(2)

Las funciones también se pueden pasar como valores:

    let doubled = map(double, [1, 2, 3])     # [2, 4, 6]

Las funciones pueden llamarse a sí mismas. Las llamadas anidadas a más de 200 niveles producen un error.

## Condiciones

    fn sign(n) = if n < 0 then -1 else if n == 0 then 0 else 1

`if` siempre necesita ambas ramas y su valor será el resultado de una de ellas.

## Operadores

| Operador | Significado |
| --- | --- |
| `+ - * / %` | Aritmética (`+` también concatena texto: `"a" + 1` produce `"a1"`) |
| `== != < <= > >=` | Comparaciones (números con números y texto con texto) |
| `and or not` | Lógica; `and` y `or` evalúan de forma abreviada |
| `-x` | Negación de un número |
| `f(x)` | Llamada a una función |
| `xs[i]` | Elemento de la lista en la posición `i` (comienza en 0) |
| `r.name` | Campo de un registro |

## Compartir código entre archivos

    # util.noxel
    fn shard(name) = item(name, "#ff6f8a")
    {shard: shard}

    # main.noxel
    let util = use "util.noxel"
    let shards = map(util.shard, ["shard", "gem"])

`use` ejecuta el archivo una vez y devuelve su valor. Los archivos no pueden utilizarse entre sí formando un ciclo.

## Listas en el resultado

La lista final de `main.noxel` puede contener listas anidadas en un nivel. Esto facilita combinar resultados, como en el mod de ejemplo.

## Errores

Un error indica el archivo y la línea: `main.noxel, line 4: expected a number but got text`. El mod se omite y la razón se muestra en la sección Mods de Ajustes.

## Funciones integradas

Consulta [docs/API.es.md](API.es.md), donde se enumeran todas las funciones disponibles.

## Límites del archivo de mod

Los archivos `.noxelmod` están limitados para evitar archivos excesivos o comprimidos de forma abusiva: máximo 128 entradas, hasta 1 MiB por entrada y hasta 8 MiB de datos descomprimidos en total.
