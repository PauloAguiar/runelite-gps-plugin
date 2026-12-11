package gps.pathfinder;

/**
 * A minimal growable FIFO of primitive {@code int} node ids backed by a ring buffer.
 * <p>
 * Replaces the {@code ArrayDeque<Node>} boundary queue in {@link Pathfinder} so the search frontier
 * no longer boxes node references. Only the operations the pathfinder needs are implemented; it is
 * single-threaded (worker only) like the queue it replaces.
 */
public final class IntDeque {
    private int[] elements;
    private int head;
    private int tail;
    private int size;

    public IntDeque(int initialCapacity) { elements = new int[Math.max(1, initialCapacity)]; }

    public boolean isEmpty() { return size == 0; }

    public void addLast(int value) {
        if (size == elements.length) grow();
        elements[tail] = value;
        tail = increment(tail);
        size++;
    }

    /**
     * @return the removed first element, or {@link NodeGraph#NO_NODE} if empty.
     */
    public int pollFirst() {
        if (size == 0) return NodeGraph.NO_NODE;
        int value = elements[head];
        head = increment(head);
        size--;
        return value;
    }

    private int increment(int index) { return index + 1 == elements.length ? 0 : index + 1; }

    private void grow() {
        int oldCapacity = elements.length;
        var grown = new int[oldCapacity << 1];
        for (int i = 0; i < size; i++) grown[i] = elements[(head + i) % oldCapacity];
        elements = grown;
        head = 0;
        tail = size;
    }
}
