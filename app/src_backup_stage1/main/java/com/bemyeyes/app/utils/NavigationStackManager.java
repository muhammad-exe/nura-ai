package com.bemyeyes.app.utils;

import com.bemyeyes.app.dsa.CustomStack;

/**
 * Singleton navigation stack manager backed by CustomStack to preserve in-app
 * screen history for accessibility navigation and voice rollback commands.
 */
public class NavigationStackManager {

    private static NavigationStackManager instance;
    private final CustomStack<String> backStack;

    private NavigationStackManager() {
        this.backStack = new CustomStack<>();
    }

    public static synchronized NavigationStackManager getInstance() {
        if (instance == null) {
            instance = new NavigationStackManager();
        }
        return instance;
    }

    public synchronized void recordNavigation(String screenName) {
        if (screenName != null && !screenName.trim().isEmpty()) {
            backStack.push(screenName);
        }
    }

    public synchronized String popPreviousScreen() {
        if (backStack.isEmpty()) {
            return null;
        }
        return backStack.pop();
    }

    public synchronized String getCurrentScreen() {
        if (backStack.isEmpty()) {
            return null;
        }
        return backStack.peek();
    }

    public synchronized int getHistoryDepth() {
        return backStack.size();
    }

    public synchronized void clearHistory() {
        backStack.clear();
    }
}
