package com.noxel3d.content;

/** A kind of creature or object that can move and be hurt. Registered in {@link Entities}. */
public final class EntityDef {
    public final String key;
    public final String name;
    public final float maxHealth;
    public final float speed;
    public final boolean hostile;

    public EntityDef(String key, String name, float maxHealth, float speed, boolean hostile) {
        this.key = key;
        this.name = name;
        this.maxHealth = maxHealth;
        this.speed = speed;
        this.hostile = hostile;
    }
}
