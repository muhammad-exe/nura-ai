package com.bemyeyes.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.bemyeyes.app.dsa.CustomQueue;

import org.junit.Before;
import org.junit.Test;

import java.util.NoSuchElementException;

/**
 * Unit tests for CustomQueue circular array queue.
 */
public class CustomQueueTest {

    private CustomQueue<String> queue;

    @Before
    public void setUp() {
        queue = new CustomQueue<>(4);
    }

    @Test
    public void testEmptyQueue() {
        assertTrue(queue.isEmpty());
        assertEquals(0, queue.size());
        assertNull(queue.peek());

        try {
            queue.dequeue();
            fail("Expected NoSuchElementException when dequeuing from empty queue");
        } catch (NoSuchElementException expected) {
            // Success
        }
    }

    @Test
    public void testEnqueueAndDequeueOrder() {
        queue.enqueue("First");
        queue.enqueue("Second");
        queue.enqueue("Third");

        assertEquals(3, queue.size());
        assertFalse(queue.isEmpty());
        assertEquals("First", queue.peek());

        assertEquals("First", queue.dequeue());
        assertEquals("Second", queue.dequeue());
        assertEquals("Third", queue.dequeue());

        assertTrue(queue.isEmpty());
        assertEquals(0, queue.size());
    }

    @Test
    public void testDynamicResizing() {
        // Enqueue beyond initial capacity of 4
        for (int i = 1; i <= 20; i++) {
            queue.enqueue("Item " + i);
        }

        assertEquals(20, queue.size());

        for (int i = 1; i <= 20; i++) {
            assertEquals("Item " + i, queue.dequeue());
        }

        assertTrue(queue.isEmpty());
    }

    @Test
    public void testCircularWrapAround() {
        // Fill 3 items, dequeue 2, enqueue 3 more to test wrap around
        queue.enqueue("A");
        queue.enqueue("B");
        queue.enqueue("C");

        assertEquals("A", queue.dequeue());
        assertEquals("B", queue.dequeue());

        queue.enqueue("D");
        queue.enqueue("E");
        queue.enqueue("F");

        assertEquals("C", queue.dequeue());
        assertEquals("D", queue.dequeue());
        assertEquals("E", queue.dequeue());
        assertEquals("F", queue.dequeue());
        assertTrue(queue.isEmpty());
    }

    @Test(expected = IllegalArgumentException.class)
    public void testEnqueueNullThrowsException() {
        queue.enqueue(null);
    }

    @Test
    public void testClear() {
        queue.enqueue("Item 1");
        queue.enqueue("Item 2");
        assertEquals(2, queue.size());

        queue.clear();
        assertTrue(queue.isEmpty());
        assertEquals(0, queue.size());
        assertNull(queue.peek());
    }
}
