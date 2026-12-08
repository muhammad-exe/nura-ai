package com.bemyeyes.app.dsa;

import java.util.EmptyStackException;

/**
 * Custom Generic Stack implementation with dynamic array resizing.
 *
 * Implemented without java.util collections to demonstrate custom DSA
 * fundamentals as required by the BeMyEyes specification.
 *
 * Used for maintaining in-app navigation history, screen flow tracking,
 * and conversational rollback operations.
 *
 * Time Complexity:
 * - Push: O(1) amortized
 * - Pop: O(1)
 * - Peek: O(1)
 * - Size / IsEmpty: O(1)
 *
 * Space Complexity:
 * - O(N) where N is current capacity.
 *
 * @param <T> Element type stored in stack.
 */
public class CustomStack<T> {

    private static final int DEFAULT_CAPACITY = 16;
    private Object[] elements;
    private int top;
    private int capacity;

    public CustomStack() {
        this(DEFAULT_CAPACITY);
    }

    public CustomStack(int initialCapacity) {
        this.capacity = Math.max(initialCapacity, 4);
        this.elements = new Object[this.capacity];
        this.top = -1;
    }

    /**
     * Pushes an item onto the top of the stack.
     */
    public synchronized void push(T item) {
        if (item == null) {
            throw new IllegalArgumentException("Cannot push null item onto CustomStack");
        }
        if (top + 1 >= capacity) {
            resize(capacity * 2);
        }
        elements[++top] = item;
    }

    /**
     * Removes and returns the item at the top of the stack.
     */
    @SuppressWarnings("unchecked")
    public synchronized T pop() {
        if (isEmpty()) {
            throw new EmptyStackException();
        }
        T item = (T) elements[top];
        elements[top--] = null; // Prevent memory leak / facilitate GC
        return item;
    }

    /**
     * Returns the item at the top of the stack without removing it.
     */
    @SuppressWarnings("unchecked")
    public synchronized T peek() {
        if (isEmpty()) {
            throw new EmptyStackException();
        }
        return (T) elements[top];
    }

    public synchronized boolean isEmpty() {
        return top == -1;
    }

    public synchronized int size() {
        return top + 1;
    }

    public synchronized void clear() {
        for (int i = 0; i <= top; i++) {
            elements[i] = null;
        }
        top = -1;
    }

    private void resize(int newCapacity) {
        Object[] newElements = new Object[newCapacity];
        System.arraycopy(elements, 0, newElements, 0, top + 1);
        this.elements = newElements;
        this.capacity = newCapacity;
    }
}
