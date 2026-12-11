package gps.pathfinder;

import java.util.Arrays;

/** Primitive min-heap for the sea and distance-field floods. A* overrides the priority comparison. */
public class LongHeap {
    private long[] heap;
    private int size;

    public LongHeap(int capacity) { heap = new long[Math.max(1, capacity)]; }

    protected boolean less(long a, long b) { return a < b; }
    public boolean isEmpty() { return size == 0; }
    public void clear() { size = 0; }

    public void add(long value) {
        if (size == heap.length) heap = Arrays.copyOf(heap, size * 2);
        int i = size++;
        while (i > 0) {
            int parent = (i - 1) >> 1;
            if (!less(value, heap[parent])) break;
            heap[i] = heap[parent];
            i = parent;
        }
        heap[i] = value;
    }

    public long poll() {
        if (isEmpty()) return NodeGraph.NO_NODE;
        long top = heap[0], last = heap[--size];
        int i = 0;
        while (i < size / 2) {
            int child = 2 * i + 1;
            if (child + 1 < size && less(heap[child + 1], heap[child])) child++;
            if (!less(heap[child], last)) break;
            heap[i] = heap[child];
            i = child;
        }
        heap[i] = last;
        return top;
    }
}
