package gps;

import java.util.EnumSet;
import java.util.Set;
import net.runelite.client.config.ConfigManager;

/** Built furniture belongs to a character. Manual mode can use earlier RuneLite profile choices. Auto-detect waits for character evidence. */
public final class PohFurnitureSettings implements PohDetectionService.Declarations {
    private static final Set<String> FEATURES = Set.of("usePohFairyRing", "usePohSpiritTree", "usePohObelisk", "pohJewelleryBoxTier");
    private final ShortestPathConfig config;
    private final ConfigManager profiles;

    public PohFurnitureSettings(ShortestPathConfig config, ConfigManager profiles) {
        this.config = config;
        this.profiles = profiles;
    }

    static boolean contains(String key) {
        if (FEATURES.contains(key)) return true;
        for (PohMount mount : PohMount.values()) if (mount.key.equals(key)) return true;
        return false;
    }

    <T> T value(String key, Class<T> type, T fallback) {
        T scoped = profiles == null ? null : profiles.getRSProfileConfiguration(ShortestPathPlugin.CONFIG_GROUP, key, type);
        if (scoped != null) return scoped;
        if (profiles != null && config.pohSmartDetect()) {
            if (type == Boolean.class) return type.cast(Boolean.FALSE);
            if (type == JewelleryBoxTier.class) return type.cast(JewelleryBoxTier.NONE);
        }
        return fallback;
    }

    public boolean fairyRing() { return value("usePohFairyRing", Boolean.class, config.usePohFairyRing()); }

    public boolean spiritTree() { return value("usePohSpiritTree", Boolean.class, config.usePohSpiritTree()); }

    public boolean obelisk() { return value("usePohObelisk", Boolean.class, config.usePohObelisk()); }

    public JewelleryBoxTier jewelleryBoxTier() { return value("pohJewelleryBoxTier", JewelleryBoxTier.class, config.pohJewelleryBoxTier()); }

    public boolean mounted(PohMount mount) { return value(mount.key, Boolean.class, mount.manual.test(config)); }

    public Set<PohMount> enabledMounts() {
        Set<PohMount> enabled = EnumSet.noneOf(PohMount.class);
        for (PohMount mount : PohMount.values())
            if (ConfigOverrides.override(mount.key, mounted(mount))) enabled.add(mount);
        return enabled;
    }

    @Override public void set(String key, Object value) {
        profiles.setRSProfileConfiguration(ShortestPathPlugin.CONFIG_GROUP, key, value);
    }
}
