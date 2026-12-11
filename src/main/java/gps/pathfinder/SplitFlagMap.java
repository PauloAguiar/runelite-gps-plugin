package gps.pathfinder;

import java.io.*;
import java.util.*;
import java.util.zip.*;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import static net.runelite.api.Constants.REGION_SIZE;

import gps.*;

public class SplitFlagMap {
    private static final int FLAG_COUNT = 2;
    private static final int BITS_PER_PLANE = REGION_SIZE * REGION_SIZE * FLAG_COUNT;
    private static final int BYTES_PER_PLANE = BITS_PER_PLANE / Byte.SIZE;
    private static final int REGION_MASK = REGION_SIZE - 1;

    @Getter private static RegionExtent regionExtents;

    private final RegionExtent bounds = regionExtents;
    private final byte[][] flags = new byte[bounds.regionCount()][];

    public SplitFlagMap(Map<Integer, byte[]> compressedRegions) {
        compressedRegions.forEach((position, bytes) -> {
            // Each zip member already is a little-endian bit vector. Preserve the prior
            // BitSet plane-count convention: trailing zeroes do not describe another plane.
            int length = bytes.length;
            while (length > 0 && bytes[length - 1] == 0) length--;
            flags[bounds.index(unpackX(position), unpackY(position))] = Arrays.copyOf(bytes, length);
        });
    }

    public static int unpackX(int position) { return position & 0xFFFF; }

    public static int unpackY(int position) { return (position >> 16) & 0xFFFF; }

    public static int packPosition(int x, int y) { return (x & 0xFFFF) | ((y & 0xFFFF) << 16); }

    public static SplitFlagMap fromResources() {
        Map<Integer, byte[]> compressedRegions = new HashMap<>();
        try (ZipInputStream in = new ZipInputStream(Objects.requireNonNull(ShortestPathPlugin.class.getResourceAsStream("/collision-map.zip")))) {
            var xs = new IntSummaryStatistics();
            var ys = new IntSummaryStatistics();
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                String[] n = entry.getName().split("_");
                int x = Integer.parseInt(n[0]);
                int y = Integer.parseInt(n[1]);
                xs.accept(x);
                ys.accept(y);
                compressedRegions.put(packPosition(x, y), in.readAllBytes());
            }

            regionExtents = new RegionExtent(xs.getMin(), ys.getMin(), xs.getMax(), ys.getMax());
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        return new SplitFlagMap(compressedRegions);
    }

    public byte getRegionPlaneCounts(int index) {
        byte[] region = flags[index];
        return region == null ? 0 : (byte) ((region.length + BYTES_PER_PLANE - 1) / BYTES_PER_PLANE);
    }

    public boolean get(int x, int y, int z, int flag) {
        int index = bounds.forTile(x, y);
        if (index < 0 || z < 0 || z >= getRegionPlaneCounts(index)) return false;
        int bit = (z * REGION_SIZE * REGION_SIZE + (y & REGION_MASK) * REGION_SIZE + (x & REGION_MASK)) * FLAG_COUNT + flag;
        int offset = bit >>> 3;
        byte[] region = flags[index];
        return offset < region.length && (region[offset] & 1 << (bit & 7)) != 0;
    }

    @RequiredArgsConstructor @Getter public static class RegionExtent {
        public final int minX, minY, maxX, maxY;

        int regionCount() { return (getWidth() + 1) * (getHeight() + 1); }

        int index(int regionX, int regionY) {
            if (regionX < minX || regionX > maxX || regionY < minY || regionY > maxY) return -1;
            return regionX - minX + (regionY - minY) * (getWidth() + 1);
        }

        int forTile(int x, int y) { return index(x / REGION_SIZE, y / REGION_SIZE); }

        public int getWidth() { return maxX - minX; }

        public int getHeight() { return maxY - minY; }
    }
}
