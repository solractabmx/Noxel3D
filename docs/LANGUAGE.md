# Noxel script: the modding language

Noxel script is a small, static, functional language. Values never change once
they are made, functions have no side effects, and a file's value is its last
expression. It is used to describe mods: the blocks, items and recipes they add.

## Files

A mod is a `.noxelmod` file, which is a zip archive. It holds:

- `main.noxel` (required). Its last value is the list the game reads.
- Any number of other `.noxel` files, which it loads with `use`.

The game reads every `.noxelmod` file in its mods folder when it starts, and again
whenever you install or remove a mod in Settings.

## Comments

    # everything after a # on a line is a comment

## Values

| Kind | Examples |
| --- | --- |
| Number | `1`, `2.5`, `0.25` |
| Text | `"hello"`, `"line\nbreak"` (escapes: `\n \t \" \\`) |
| True or false | `true`, `false` |
| List | `[1, 2, "a"]`, `[]` |
| Record | `{name: "ruby", size: 3}`, read with `r.name` or `get(r, "name")` |
| Function | a name made with `fn`, or a built-in such as `str` |
| Nothing | the result of `log` |

Lists and records cannot be changed. Use `append` to get a new list.

## Names

    let size = 4
    let area = size * size

A name is set once. Defining the same name twice in one file is an error. A name
in a file can be used by any function in that file.

## Functions

    fn double(x) = x * 2
    fn add(a, b) = a + b

    let four = double(2)

Functions can be passed around as values:

    let doubled = map(double, [1, 2, 3])     # [2, 4, 6]

Functions can call themselves. Calls nested more than 200 levels deep are an error.

## Choices

    fn sign(n) = if n < 0 then -1 else if n == 0 then 0 else 1

`if` always needs both branches, and its value is one of them.

## Operators

| Operator | Meaning |
| --- | --- |
| `+ - * / %` | arithmetic (`+` also joins text: `"a" + 1` is `"a1"`) |
| `== != < <= > >=` | comparisons (numbers with numbers, text with text) |
| `and or not` | logic, with `and` and `or` stopping early |
| `-x` | negate a number |
| `f(x)` | call a function |
| `xs[i]` | the item at position `i` in a list (starts at 0) |
| `r.name` | a field of a record |

## Sharing code between files

    # util.noxel
    fn shard(name) = item(name, "#ff6f8a")
    {shard: shard}

    # main.noxel
    let util = use "util.noxel"
    let shards = map(util.shard, ["shard", "gem"])

`use` runs the file once and gives back its value. Files may not use each other in
a loop.

## Lists in the result

The list that main.noxel ends with may contain lists, one level deep. This makes it
easy to combine results, as in the example mod.

## Errors

An error names the file and the line: `main.noxel, line 4: expected a number but got text`.
The mod is skipped and the reason is shown under Mods in Settings.

## Built-in names

See `docs/API.md`, which lists every function you can call.

## Mod archive limits

Mod archives are bounded to protect the app from oversized or highly-compressed files: at most 128 entries, up to 1 MiB per entry, and up to 8 MiB of total decompressed data.
