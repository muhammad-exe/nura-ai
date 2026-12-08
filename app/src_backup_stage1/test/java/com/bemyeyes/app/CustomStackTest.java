package com.bemyeyes.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.bemyeyes.app.dsa.CustomStack;

import org.junit.Before;
import org.junit.Test;

import java.util.EmptyStackException;

/**
 * Unit tests for CustomStack data structure.
 */
public class CustomStackTest {

    private CustomStack<String> stack;

    @Before
    public void setUp() {
        stack = new CustomStack<>(4);
    }

    @Test
    public void testEmptyStack() {
        assertTrue(stack.isEmpty());
        assertEquals(0, stack.size());

        try {
            stack.pop();
            fail("Expected EmptyStackException when popping from empty stack");
        } catch (EmptyStackException expected) {
            // Success
        }

        try {
            stack.peek();
            fail("Expected EmptyStackException when peeking into empty stack");
        } catch (EmptyStackException expected) {
            // Success
        }
    }

    @Test
    public void testPushAndPopOrder() {
        stack.push("Screen1");
        stack.push("Screen2");
        stack.push("Screen3");

        assertEquals(3, stack.size());
        assertFalse(stack.isEmpty());
        assertEquals("Screen3", stack.peek());

        assertEquals("Screen3", stack.pop());
        assertEquals("Screen2", stack.pop());
        assertEquals("Screen1", stack.pop());

        assertTrue(stack.isEmpty());
        assertEquals(0, stack.size());
    }

    @Test
    public void testDynamicResizing() {
        for (int i = 1; i <= 25; i++) {
            stack.push("Screen " + i);
        }

        assertEquals(25, stack.size());
        assertEquals("Screen 25", stack.peek());

        for (int i = 25; i >= 1; i--) {
            assertEquals("Screen " + i, stack.pop());
        }

        assertTrue(stack.isEmpty());
    }

    @Test(expected = IllegalArgumentException.class)
    public void testPushNullThrowsException() {
        stack.push(null);
    }

    @Test
    public void testClear() {
        stack.push("Screen 1");
        stack.push("Screen 2");
        assertEquals(2, stack.size());

        stack.clear();
        assertTrue(stack.isEmpty());
        assertEquals(0, stack.size());
    }
}
