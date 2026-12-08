package com.bemyeyes.app.dsa;

import java.util.NoSuchElementException;

/**
 * Custom Generic Circular Array Queue with dynamic capacity expansion.
 *
 * Implemented without java.util collections to demonstrate custom DSA
 * fundamentals as required by the BeMyEyes specification.
 *
 * Used for sequential TTS utterance dispatch, speech feedback queuing,
 * and background command scheduling.
 *
 * Time Complexity:
 * - Enqueue: O(1) amortized
 * - Dequeue: O(1)
 * - Peek: O(1)
 * - Size / IsEmpty: O(1)
 *
 * Space Complexity:
 * - O(N) where N is current queue capacity.
 *
 * @param <T> Element type stored in queue.
 */
public class CustomQueue<T> {

    private static final int DEFAULT_CAPACITY = 16;
    private Object[] elements;
    private int front;
    private int rear;
    private int size;
    private int capacity;

    public CustomQueue() {
        this(DEFAULT_CAPACITY);
    }

    public CustomQueue(int initialCapacity) {
        this.capacity = Math.max(initialCapacity, 4);
        this.elements = new Object[this.capacity];
        this.front = 0;
        this.rear = 0;
        this.size = 0;
    }

    /**
     * Enqueues an item to the rear of the circular queue.
     * Expands capacity automatically if full.
     */
    public synchronized void enqueue(T item) {
        if (item == null) {
            throw new IllegalArgumentException("Cannot enqueue null item into CustomQueue");
        }
        if (size == capacity) {
            resize(capacity * 2);
        }
        elements[rear] = item;
        rear = (rear + 1) % capacity;
        size++;
    }

    /**
     * Dequeues and returns the item at the front of the queue.
     */
    @SuppressWarnings("unchecked")
    public synchronized T dequeue() {
        if (isEmpty()) {
            throw new NoSuchElementException("Cannot dequeue from an empty CustomQueue");
        }
        T item = (T) elements[front];
        elements[front] = null; // Prevent memory leak / facilitate GC
        front = (front + 1) % capacity;
        size--;
        return item;
    }

    /**
     * Peeks at the front item without removing it.
     * Returns null if empty.
     */
    @SuppressWarnings("unchecked")
    public synchronized T peek() {
        if (isEmpty()) {
            return null;
        }
        return (T) elements[front];
    }

    public synchronized int size() {
        return size;
    }

    public synchronized boolean isEmpty() {
        return size == 0;
    }

    public synchronized void clear() {
        for (int i = 0; i < capacity; i++) {
            elements[i] = null;
        }
        front = 0;
        rear = 0;
        size = 0;
    }

    private void resize(int newCapacity) {
        Object[] newElements = new Object[newCapacity];
        for (int i = 0; i < size; i++) {
            newElements[i] = elements[(front + i) % capacity];
        }
        this.elements = newElements;
        this.front = 0;
        this.rear = size;
        this.capacity = newCapacity;
    }
}
