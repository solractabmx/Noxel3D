# Internal 3D modelling

Item models are defined in data, not in Java. They are internal to the engine: mods cannot
reach them.

## Where things are

- `assets/models/items.model`: the model definitions. Read once at startup by
  `Models.load(context)`, which the home and game screens call.
- `engine/model/ModelFile`: parses the file. An error names its line; if the file fails to
  parse, the game logs the error and items fall back to sprites.
- `engine/model/Models`: the registry. Builds each model on first use and caches it.
- `engine/model/Mesh`, `Transform`, `Primitives`: the building blocks (triangles, moving and
  turning, boxes and spheres).
- `engine/render/ItemModels`: connects an item to the model with the same name.

## File format

```
model stick
  held 0.9                     size multiplier in the hand
  drop 0.7                     size multiplier on the ground
  box size=0.055,0.46,0.055 tile=stick

model blueberry
  sphere r=0.15 at=0,-0.12,0 tile=blueberry
```

- `box size=hx,hy,hz`: a box with those half sizes.
- `sphere r=R lat=L lon=N`: a round shape (`lat` and `lon` default to 6 and 8).
- Every part also takes `at=x,y,z` (position), `rot=x,y,z` (turns in degrees, X first, then Y,
  then Z) and `tile=name` (the block whose texture the part uses).
- Lines starting with `#` are comments.

## Adding an item model

1. Add a `model <item name>` block to `items.model`, with parts and `held` and `drop` sizes.
2. Give the item's texture in `TextureAtlas`. Models use the block's textures, so an opaque
   texture works best on 3D faces.

The item uses the model with the same name as itself, so no Java change is needed.

## Limits

- `BlockOverlay` has room for 1,500 vertices per model. A model with more needs that limit raised.
- Models are cached. Changing the file takes effect on the next app start.
