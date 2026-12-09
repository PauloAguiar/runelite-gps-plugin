package gps;

import java.util.Set;
import net.runelite.client.config.ConfigManager;

/** Built furniture belongs to a character. Earlier RuneLite profile choices are the fallback until that character scans or edits. */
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
        return scoped == null ? fallback : scoped;
    }

    @Override public boolean fairyRing() { return value("usePohFairyRing", Boolean.class, config.usePohFairyRing()); }

    @Override public boolean spiritTree() { return value("usePohSpiritTree", Boolean.class, config.usePohSpiritTree()); }

    @Override public boolean obelisk() { return value("usePohObelisk", Boolean.class, config.usePohObelisk()); }

    @Override public JewelleryBoxTier jewelleryBoxTier() { return value("pohJewelleryBoxTier", JewelleryBoxTier.class, config.pohJewelleryBoxTier()); }

    public boolean mounted(PohMount mount) { return value(mount.key, Boolean.class, mount.manual.test(config)); }

    @Override public void set(String key, Object value) {
        profiles.setRSProfileConfiguration(ShortestPathPlugin.CONFIG_GROUP, key, value);
    }
}
