package com.rankplugins.rankweapons;

/** One legendary weapon per Top 10 rank. */
public enum Weapon {
    GRAVITY_MACE(1, "MACE", "NETHERITE_AXE", "&5&lGravity Mace", false,
            "&7Hit: &fsends the enemy flying, then slams them down",
            "&eRight-click: &fgravity pulse - lifts everyone nearby, then crushes them"),
    FLAME_SWORD(2, "NETHERITE_SWORD", "NETHERITE_SWORD", "&6&lFlame Sword", false,
            "&7Hit: &fsets the enemy ablaze + bonus damage",
            "&eRight-click: &ffire wave burns everything in front of you"),
    ICE_BOW(3, "BOW", "BOW", "&b&lIce Bow", true,
            "&7Arrows: &ffreeze + slow the target, bonus damage",
            "&7Infinite arrows"),
    THUNDER_AXE(4, "NETHERITE_AXE", "NETHERITE_AXE", "&e&lThunder Axe", false,
            "&7Hit: &flightning strike on the enemy",
            "&eRight-click: &fthunderstorm on up to 5 enemies nearby"),
    VENOM_SPEAR(5, "NETHERITE_SPEAR", "TRIDENT", "&2&lVenom Spear", false,
            "&7Hit: &fpoison + wither",
            "&eRight-click: &fvenom cloud around you"),
    VAMPIRE_BLADE(6, "DIAMOND_SWORD", "DIAMOND_SWORD", "&4&lVampire Blade", false,
            "&7Hit: &fsteals health from the enemy"),
    EXPLOSIVE_BOW(7, "BOW", "BOW", "&c&lExplosive Bow", true,
            "&7Arrows: &fexplode on impact",
            "&7Infinite arrows"),
    EARTHQUAKE_AXE(8, "DIAMOND_AXE", "DIAMOND_AXE", "&8&lEarthquake Axe", false,
            "&7Hit: &fshockwave hurts everyone around the target",
            "&eRight-click: &fearthquake - damages + launches enemies nearby"),
    WIND_SPEAR(9, "DIAMOND_SPEAR", "TRIDENT", "&f&lWind Spear", false,
            "&7Hit: &fhuge knockback",
            "&eRight-click: &fdash forward"),
    SHADOW_BLADE(10, "IRON_SWORD", "IRON_SWORD", "&8&lShadow Blade", false,
            "&7Hit: &fblinds + slows, double damage from behind",
            "&eRight-click: &fshadow step (blink forward)");

    public final int rank;
    public final String material;
    public final String fallback;
    public final String display;
    public final boolean bow;
    public final String[] lore;

    Weapon(int rank, String material, String fallback, String display, boolean bow, String... lore) {
        this.rank = rank;
        this.material = material;
        this.fallback = fallback;
        this.display = display;
        this.bow = bow;
        this.lore = lore;
    }

    /** Accepts a rank number (1-10), the full name (FLAME_SWORD) or a part of it ("flame"). */
    public static Weapon parse(String input) {
        if (input == null) return null;
        String n = input.trim().toUpperCase().replace('-', '_').replace(' ', '_');
        try {
            return byRank(Integer.parseInt(n));
        } catch (NumberFormatException ignored) {
            // not a number
        }
        for (Weapon w : values()) if (w.name().equals(n)) return w;
        for (Weapon w : values()) if (w.name().startsWith(n)) return w;
        for (Weapon w : values()) if (w.name().contains(n)) return w;
        return null;
    }

    public static Weapon byRank(int rank) {
        for (Weapon w : values()) if (w.rank == rank) return w;
        return null;
    }
}
