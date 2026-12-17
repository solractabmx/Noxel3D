# Noxel script API

Everything a mod can call. All of these are available in every `.noxel` file.

## Declarations

These build the entries the game reads from a mod's final list.

### block(id, color)

A placeable cube, such as a stone or wood block.

- `id`: lowercase letters, digits and `_`, starting with a letter. Example: `"ruby"`.
- `color`: `"#rrggbb"`. The block's texture is this colour with a little noise.

Returns a block record. In the game, the block is named `mod:id`, where `mod` is the
mod's file name without `.noxelmod`.

### item(id, color)

Something you carry but cannot place, such as a gem or a shard. It shows as a flat
sprite in your hand and on the ground.

Same rules as `block`.

### recipe(input, output, perInput)

When the crafting grid holds any number of `input`, it makes `perInput` times as many
`output`. Crafting is instant.

- `input`, `output`: a name from this mod (`"ruby"`), another mod (`"other:gem"`), or a
  built-in name: `grass`, `dirt`, `stone`, `bedrock`, `log`, `leaves`, `planks`,
  `stick`, `blueberry`, `bush`.
- `perInput`: a whole number of 1 or more.

A recipe applies to any amount of its input. The grid must hold only that input.

## Text and numbers

| Function | Gives back |
| --- | --- |
| `str(x)` | the text of any value |
| `len(x)` | the length of a list, text, or record |
| `min(a, b)`, `max(a, b)` | the smaller or larger of two numbers |
| `abs(x)` | the size of a number without its sign |
| `floor(x)` | the largest whole number not above `x` |

## Lists

| Function | Gives back |
| --- | --- |
| `range(n)` | `[0, 1, ..., n-1]`, for `n` from 0 to 1000 |
| `map(f, xs)` | a new list with `f` applied to each item |
| `filter(f, xs)` | the items for which `f` gives `true` |
| `append(xs, x)` | a new list with `x` added to the end |
| `get(c, k)` | item `k` of a list, or field `k` of a record |
| `sum(xs)` | the total of a list of numbers |

## Logging

### log(value)

Writes the text of `value` to the Android log under the tag `noxelmod`. It does not
show in the game. Use it to check values while you write a mod.

## Limits

- A mod can add at most 16 blocks and 16 items, across all mods together.
- Ids and names must be unique within a mod.
- A file can't `use` itself, directly or through another file.


## Textures

### texture(name, file)

Gives a block or item made by this mod an image instead of its flat colour.

- `name`: a block or item from this mod.
- `file`: a PNG file in the mod's zip, such as `"ruby.png"`. Any size is accepted;
  the image is scaled to 16 x 16 pixels with hard edges. Transparent pixels are cut out
  of the block or sprite.

## Block behaviour

### drop(block, item, count)

Breaking `block` gives `count` of `item` instead of the block itself. `count` is a whole
number, 1 or more. Works for built-in blocks too: `drop("stone", "stick", 1)`.

### hardness(block, factor)

Multiplies how long breaking takes. `2` takes twice as long, `0.5` half as long.
`factor` must be more than 0.

### passable(block, yes)

`yes` true makes the block walk-through (players and items pass through it) and
see-through (the blocks behind it stay drawn). `yes` false restores normal behaviour.

## World generation

Rules are checked for every chunk when it is generated. Results depend only on the
world seed and the position, so every player sees the same world.

### scatter(block, on, one_in, min_y, max_y)

Puts `block` on top of `on` in about 1 of every `one_in` columns, where the top
block is `on` and the height is between `min_y` and `max_y`. Use it for flowers,
rocks or anything that sits on the ground.

### ore(block, inside, one_in, min_y, max_y)

Replaces `inside` with `block` in about 1 of every `one_in` blocks between heights
`min_y` and `max_y`. Use it for ores and veins inside stone.

Heights range from -64 to 47, matching the world's current vertical bounds. Rules that name a block not in the world are an error.

## Example

    fn shard(name) = item(name, "#ff6f8a")

    [
      block("ruby", "#c02030"),
      map(shard, ["shard", "gem"]),
      recipe("stick", "shard", 2)
    ]

See `examples/ruby/` for a complete mod: two script files, a PNG texture, a
drop, a hardness change, ore in stone, and a recipe.
