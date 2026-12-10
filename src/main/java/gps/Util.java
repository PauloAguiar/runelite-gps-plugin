package gps;

import java.io.*;
import java.util.*;

/**
 * General utility helpers for I/O and primitive array manipulation used by the
 * shortest path plugin.
 */
public class Util {
    /**
     * Reads all bytes from the provided {@link InputStream} until EOF.
     * This method does not close the stream; the caller retains responsibility for
     * resource management.
     *
     * @param in the input stream to read from.
     * @return a newly allocated byte array containing all bytes read (may be empty,
     * never {@code null}).
     * @throws IOException if an I/O error occurs while reading.
     */
    public static byte[] readAllBytes(InputStream in) throws IOException {
        return in.readAllBytes();
    }

    /**
     * Concatenates the contents of multiple {@code int[]} arrays into one
     * contiguous array.
     * {@code null} elements in {@code arrays} are skipped. If all arrays are
     * {@code null} or empty, {@code null}
     * is returned (this mirrors the existing behavior relied upon by callers).
     *
     * @param arrays an array of {@code int[]} segments to concatenate (may contain
     *               {@code null}).
     * @return a new combined array, or {@code null} if there are no elements to
     * copy.
     */
    public static int[] concatenate(int[][] arrays) {
        return concatenateSegments(Arrays.asList(arrays));
    }

    public static int[] concatenateSegments(List<int[]> segments) {
        int[] combined = segments.stream().filter(Objects::nonNull).flatMapToInt(Arrays::stream).toArray();
        return combined.length == 0 ? null : combined;
    }
}
