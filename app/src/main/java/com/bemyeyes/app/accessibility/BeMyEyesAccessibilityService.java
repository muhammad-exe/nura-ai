package com.bemyeyes.app.accessibility;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import com.bemyeyes.app.voice.NavigationState;

/**
 * AccessibilityService empowering blind and visually impaired users with:
 * - WhatsApp voice & touch interaction (inspecting chat titles, messages, composer, send, and calls)
 * - Touch-exploration announcements for accessible controls
 * - Global accessibility actions (Back, Home)
 * - Safe confirmation gates before clicking or sending
 */
public class BeMyEyesAccessibilityService extends AccessibilityService {

    private static final String TAG = "BeMyEyesA11yService";
    public static final String WHATSAPP_PKG = "com.whatsapp";

    private static WeakReference<BeMyEyesAccessibilityService> sInstance;
    private volatile String lastForegroundPackage;
    private volatile String lastForegroundClass;

    public static class ScreenInfo {
        private final String packageName;
        private final String appName;
        private final NavigationState navigationState;
        private final String contactName;
        private final String screenDescription;
        private final List<String> visibleControls;

        public ScreenInfo(String packageName, String appName, NavigationState navigationState, String contactName, String screenDescription) {
            this(packageName, appName, navigationState, contactName, screenDescription, new ArrayList<>());
        }

        public ScreenInfo(String packageName, String appName, NavigationState navigationState, String contactName, String screenDescription, List<String> visibleControls) {
            this.packageName = packageName != null ? packageName : "";
            this.appName = appName != null ? appName : "Unknown";
            this.navigationState = navigationState != null ? navigationState : NavigationState.IDLE;
            this.contactName = contactName;
            this.screenDescription = screenDescription != null ? screenDescription : "";
            this.visibleControls = (visibleControls != null) ? new ArrayList<>(visibleControls) : new ArrayList<>();
        }

        public String getPackageName() {
            return packageName;
        }

        public String getAppName() {
            return appName;
        }

        public NavigationState getNavigationState() {
            return navigationState;
        }

        public String getContactName() {
            return contactName;
        }

        public String getScreenDescription() {
            return screenDescription;
        }

        public List<String> getVisibleControls() {
            return new ArrayList<>(visibleControls);
        }
    }

    public static class WhatsAppMessage {
        private final String sender;
        private final String text;
        private final boolean isOutgoing;
        private final String mediaType;

        public WhatsAppMessage(String sender, String text, boolean isOutgoing) {
            this(sender, text, isOutgoing, null);
        }

        public WhatsAppMessage(String sender, String text, boolean isOutgoing, String mediaType) {
            this.sender = sender != null ? sender : "Unknown";
            this.text = text != null ? text : "";
            this.isOutgoing = isOutgoing;
            this.mediaType = mediaType;
        }

        public String getSender() {
            return sender;
        }

        public String getText() {
            return text;
        }

        public boolean isOutgoing() {
            return isOutgoing;
        }

        public String getMediaType() {
            return mediaType;
        }

        public boolean isMedia() {
            return mediaType != null && !mediaType.isEmpty();
        }
    }

    public static synchronized BeMyEyesAccessibilityService getInstance() {
        return (sInstance != null) ? sInstance.get() : null;
    }

    public static boolean isServiceBound() {
        return getInstance() != null;
    }

    public static Intent getAccessibilitySettingsIntent() {
        return new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        sInstance = new WeakReference<>(this);
        Log.i(TAG, "BeMyEyesAccessibilityService connected successfully.");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;

        CharSequence packageName = event.getPackageName();
        if (packageName == null) return;

        int eventType = event.getEventType();
        if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            lastForegroundPackage = packageName.toString();
            if (event.getClassName() != null) {
                lastForegroundClass = event.getClassName().toString();
            }
        }

        if (WHATSAPP_PKG.contentEquals(packageName)) {
            if (eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED
                    || eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
                handleWhatsAppTouchExploration(event);
            }
        }
    }

    private void handleWhatsAppTouchExploration(AccessibilityEvent event) {
        AccessibilityNodeInfo source = event.getSource();
        if (source == null) return;

        CharSequence text = source.getText();
        CharSequence desc = source.getContentDescription();
        CharSequence label = !TextUtils.isEmpty(desc) ? desc : text;

        if (!TextUtils.isEmpty(label)) {
            Log.d(TAG, "WhatsApp focused element: " + label);
        }
    }

    /**
     * Inspects active window to retrieve visible chat title in WhatsApp.
     */
    public String getActiveWhatsAppChatTitle() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return null;

        try {
            return extractActiveConversationTitle(root);
        } finally {
            root.recycle();
        }
    }

    /**
     * Reads recent message bubbles from the active WhatsApp conversation.
     */
    public List<WhatsAppMessage> readActiveWhatsAppMessages(int maxCount) {
        List<WhatsAppMessage> messages = new ArrayList<>();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return messages;

        try {
            // Find message text elements
            List<AccessibilityNodeInfo> textNodes = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/message_text");
            if (textNodes == null || textNodes.isEmpty()) {
                // Fallback: search for class android.widget.TextView containing message content
                textNodes = new ArrayList<>();
                collectTextNodes(root, textNodes);
            }

            int count = Math.min(textNodes.size(), maxCount);
            int startIdx = Math.max(0, textNodes.size() - count);

            String chatTitle = getActiveWhatsAppChatTitle();
            String defaultSender = (chatTitle != null) ? chatTitle : "Contact";

            for (int i = startIdx; i < textNodes.size(); i++) {
                AccessibilityNodeInfo node = textNodes.get(i);
                CharSequence text = node.getText();
                if (!TextUtils.isEmpty(text)) {
                    // Check if node is outgoing (e.g. status_icon present or right-aligned)
                    boolean isOutgoing = isNodeOutgoing(node);
                    String sender = isOutgoing ? "You" : defaultSender;
                    String mediaType = detectMediaType(node);
                    messages.add(new WhatsAppMessage(sender, text.toString().trim(), isOutgoing, mediaType));
                }
            }
        } finally {
            root.recycle();
        }
        return messages;
    }

    private String detectMediaType(AccessibilityNodeInfo node) {
        if (node == null) return null;
        CharSequence desc = node.getContentDescription();
        if (desc != null) {
            String d = desc.toString().toLowerCase();
            if (d.contains("photo") || d.contains("tasveer") || d.contains("image")) return "Photo";
            if (d.contains("voice message") || d.contains("voice note") || d.contains("audio")) return "Voice note";
            if (d.contains("video")) return "Video";
            if (d.contains("document") || d.contains("pdf") || d.contains("file")) return "Document";
        }
        AccessibilityNodeInfo parent = node.getParent();
        if (parent != null) {
            CharSequence pDesc = parent.getContentDescription();
            if (pDesc != null) {
                String pd = pDesc.toString().toLowerCase();
                if (pd.contains("photo") || pd.contains("tasveer") || pd.contains("image")) return "Photo";
                if (pd.contains("voice message") || pd.contains("voice note") || pd.contains("audio")) return "Voice note";
                if (pd.contains("video")) return "Video";
                if (pd.contains("document") || pd.contains("pdf") || pd.contains("file")) return "Document";
            }
        }
        return null;
    }

    private void collectTextNodes(AccessibilityNodeInfo node, List<AccessibilityNodeInfo> result) {
        if (node == null) return;
        if ("android.widget.TextView".contentEquals(node.getClassName()) && !TextUtils.isEmpty(node.getText())) {
            result.add(node);
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            collectTextNodes(node.getChild(i), result);
        }
    }

    private boolean isNodeOutgoing(AccessibilityNodeInfo node) {
        if (node == null) return false;
        AccessibilityNodeInfo parent = node.getParent();
        if (parent != null) {
            CharSequence desc = parent.getContentDescription();
            if (desc != null && desc.toString().toLowerCase().contains("your message")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Inserts text into the active WhatsApp message composer.
     */
    public boolean insertTextIntoWhatsAppComposer(String text) {
        if (text == null) return false;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;

        try {
            List<AccessibilityNodeInfo> editTexts = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry");
            if (editTexts == null || editTexts.isEmpty()) {
                editTexts = new ArrayList<>();
                collectEditTextNodes(root, editTexts);
            }

            if (!editTexts.isEmpty()) {
                AccessibilityNodeInfo composer = editTexts.get(0);
                Bundle arguments = new Bundle();
                arguments.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
                return composer.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments);
            }
        } finally {
            root.recycle();
        }
        return false;
    }

    private void collectEditTextNodes(AccessibilityNodeInfo node, List<AccessibilityNodeInfo> result) {
        if (node == null) return;
        if ("android.widget.EditText".contentEquals(node.getClassName()) || node.isEditable()) {
            result.add(node);
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            collectEditTextNodes(node.getChild(i), result);
        }
    }

    /**
     * Clicks the WhatsApp send button after user confirmation.
     */
    public boolean clickWhatsAppSendButton() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;

        try {
            List<AccessibilityNodeInfo> sendNodes = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/send");
            if (sendNodes != null && !sendNodes.isEmpty()) {
                return sendNodes.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }

            // Fallback: search by content description "Send"
            List<AccessibilityNodeInfo> descNodes = root.findAccessibilityNodeInfosByText("Send");
            if (descNodes != null && !descNodes.isEmpty()) {
                for (AccessibilityNodeInfo n : descNodes) {
                    if (n.isClickable() && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        return true;
                    }
                }
            }
        } finally {
            root.recycle();
        }
        return false;
    }

    /**
     * Returns the most recent incoming message from the active WhatsApp conversation.
     */
    public WhatsAppMessage getLastIncomingWhatsAppMessage() {
        List<WhatsAppMessage> list = readActiveWhatsAppMessages(10);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (!list.get(i).isOutgoing()) {
                return list.get(i);
            }
        }
        return null;
    }

    /**
     * Returns the most recent outgoing message from the active WhatsApp conversation.
     */
    public WhatsAppMessage getLastOutgoingWhatsAppMessage() {
        List<WhatsAppMessage> list = readActiveWhatsAppMessages(10);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).isOutgoing()) {
                return list.get(i);
            }
        }
        return null;
    }

    /**
     * Returns the second-to-last message from the active WhatsApp conversation.
     */
    public WhatsAppMessage getPreviousWhatsAppMessage() {
        List<WhatsAppMessage> list = readActiveWhatsAppMessages(10);
        if (list.size() >= 2) {
            return list.get(list.size() - 2);
        }
        return null;
    }

    /**
     * Returns true if WhatsApp is currently the foreground active window.
     */
    public boolean isWhatsAppInForeground() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        try {
            CharSequence pkg = root.getPackageName();
            return pkg != null && WHATSAPP_PKG.contentEquals(pkg);
        } finally {
            root.recycle();
        }
    }

    /**
     * Initiates WhatsApp voice note recording via UI controls.
     */
    public boolean triggerWhatsAppVoiceNote() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;

        try {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/voice_note_btn");
            if (nodes != null && !nodes.isEmpty()) {
                AccessibilityNodeInfo btn = nodes.get(0);
                if (btn.isClickable()) {
                    return btn.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                }
            }

            // Fallback: search by content description
            List<AccessibilityNodeInfo> byText = root.findAccessibilityNodeInfosByText("Voice note");
            if (byText != null && !byText.isEmpty()) {
                for (AccessibilityNodeInfo n : byText) {
                    if (n.isClickable() && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        return true;
                    }
                }
            }
        } finally {
            root.recycle();
        }
        return false;
    }

    /**
     * Stops ongoing WhatsApp voice note recording.
     */
    public boolean stopWhatsAppVoiceNote() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;

        try {
            // Check for stop button or send button
            List<AccessibilityNodeInfo> stopNodes = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/stop_btn");
            if (stopNodes != null && !stopNodes.isEmpty()) {
                return stopNodes.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
            List<AccessibilityNodeInfo> sendNodes = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/send");
            if (sendNodes != null && !sendNodes.isEmpty()) {
                return sendNodes.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
        } finally {
            root.recycle();
        }
        return false;
    }

    /**
     * Triggers WhatsApp voice or video call on active conversation.
     */
    public boolean triggerWhatsAppCall(boolean isVideo) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;

        try {
            String viewId = isVideo ? "com.whatsapp:id/video_call" : "com.whatsapp:id/voice_call";
            List<AccessibilityNodeInfo> callNodes = root.findAccessibilityNodeInfosByViewId(viewId);
            if (callNodes != null && !callNodes.isEmpty()) {
                return callNodes.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
        } finally {
            root.recycle();
        }
        return false;
    }

    /**
     * Checks if WhatsApp call screen is currently active.
     */
    public boolean isWhatsAppCallScreenActive() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;

        try {
            CharSequence pkg = root.getPackageName();
            if (pkg == null || !WHATSAPP_PKG.contentEquals(pkg)) return false;

            String[] ids = new String[]{
                    "com.whatsapp:id/call_state",
                    "com.whatsapp:id/end_call_btn",
                    "com.whatsapp:id/footer_end_call_btn",
                    "com.whatsapp:id/call_end_btn"
            };
            for (String id : ids) {
                List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(id);
                if (nodes != null && !nodes.isEmpty()) {
                    return true;
                }
            }

            List<AccessibilityNodeInfo> byText = root.findAccessibilityNodeInfosByText("End call");
            if (byText != null && !byText.isEmpty()) {
                return true;
            }
        } finally {
            root.recycle();
        }
        return false;
    }

    /**
     * Ends an active WhatsApp call.
     */
    public boolean endWhatsAppCall() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;

        try {
            String[] ids = new String[]{
                    "com.whatsapp:id/end_call_btn",
                    "com.whatsapp:id/footer_end_call_btn",
                    "com.whatsapp:id/call_end_btn"
            };
            for (String id : ids) {
                List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(id);
                if (nodes != null && !nodes.isEmpty()) {
                    for (AccessibilityNodeInfo n : nodes) {
                        if (n.isClickable() && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                            return true;
                        }
                    }
                }
            }

            List<AccessibilityNodeInfo> byText = root.findAccessibilityNodeInfosByText("End call");
            if (byText != null && !byText.isEmpty()) {
                for (AccessibilityNodeInfo n : byText) {
                    if (n.isClickable() && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        return true;
                    }
                    AccessibilityNodeInfo parent = n.getParent();
                    if (parent != null && parent.isClickable() && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        return true;
                    }
                }
            }
        } finally {
            root.recycle();
        }
        return false;
    }

    /**
     * Inspects active window and returns real-time ScreenInfo.
     */
    public ScreenInfo getCurrentScreenInfo() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        String pkg = (root != null && root.getPackageName() != null) ? root.getPackageName().toString() : lastForegroundPackage;
        if (pkg == null || pkg.isEmpty()) {
            if (root != null) root.recycle();
            return new ScreenInfo("", "Unknown", NavigationState.IDLE, null, "Screen ki maloomat dastiyab nahi hai.");
        }

        try {
            if (WHATSAPP_PKG.equals(pkg)) {
                return analyzeWhatsAppScreen(root, pkg);
            }

            List<String> visibleControls = new ArrayList<>();
            collectVisibleControls(root, visibleControls);

            if ("com.bemyeyes.app".equals(pkg)) {
                return new ScreenInfo(pkg, "Nura", NavigationState.APP_HOME, null, "Aap Nura app mein hain.", visibleControls);
            }

            if (pkg.contains("launcher") || pkg.contains("quickstep") || "com.android.launcher3".equals(pkg) || "com.google.android.apps.nexuslauncher".equals(pkg)) {
                return new ScreenInfo(pkg, "Home Screen", NavigationState.APP_HOME, null, "Aap phone ki home screen par hain.", visibleControls);
            }

            if ("com.google.android.youtube".equals(pkg)) {
                return new ScreenInfo(pkg, "YouTube", NavigationState.OTHER_APP_SCREEN, null, "Aap YouTube app mein hain.", visibleControls);
            }

            if ("com.android.settings".equals(pkg)) {
                return new ScreenInfo(pkg, "Settings", NavigationState.OTHER_APP_SCREEN, null, "Aap Settings mein hain.", visibleControls);
            }

            return new ScreenInfo(pkg, pkg, NavigationState.OTHER_APP_SCREEN, null, "Aap " + pkg + " screen par hain.", visibleControls);
        } finally {
            if (root != null) {
                root.recycle();
            }
        }
    }

    /**
     * Comprehensive WhatsApp UI hierarchy analysis:
     * - Voice / Video Call screen
     * - Contact search screen
     * - Contact info screen
     * - Individual conversation screen with reliable contact name extraction
     * - WhatsApp home / chat list
     * - Other WhatsApp screens
     */
    public ScreenInfo analyzeWhatsAppScreen(AccessibilityNodeInfo root, String pkg) {
        List<String> visibleControls = new ArrayList<>();
        if (root == null) {
            return new ScreenInfo(pkg, "WhatsApp", NavigationState.WHATSAPP_OTHER_SCREEN, null, "Aap WhatsApp par hain.", visibleControls);
        }

        collectVisibleControls(root, visibleControls);

        // 1. Voice / Video Call Screen
        if (isWhatsAppCallScreenActiveInternal(root)) {
            boolean isVideo = isWhatsAppVideoCallInternal(root);
            NavigationState callState = isVideo ? NavigationState.WHATSAPP_VIDEO_CALL_SCREEN : NavigationState.WHATSAPP_CALL_SCREEN;
            String desc = isVideo ? "Aap WhatsApp video call screen par hain." : "Aap WhatsApp voice call screen par hain.";
            Log.i(TAG, "[A11Y_SCREEN_DETECT] Detected WhatsApp call screen (isVideo=" + isVideo + ")");
            return new ScreenInfo(pkg, "WhatsApp", callState, null, desc, visibleControls);
        }

        // 2. Contact Search Screen
        if (isWhatsAppSearchScreenInternal(root)) {
            Log.i(TAG, "[A11Y_SCREEN_DETECT] Detected WhatsApp contact search screen.");
            return new ScreenInfo(pkg, "WhatsApp", NavigationState.WHATSAPP_CONTACT_SEARCH, null, "Aap WhatsApp contact search screen par hain.", visibleControls);
        }

        // 3. Contact Info Screen
        if (isWhatsAppContactInfoScreenInternal(root)) {
            String title = extractContactInfoTitleInternal(root);
            String desc = (title != null) ? "Aap " + title + " ki contact info screen par hain." : "Aap WhatsApp contact info screen par hain.";
            Log.i(TAG, "[A11Y_SCREEN_DETECT] Detected WhatsApp contact info screen: " + title);
            return new ScreenInfo(pkg, "WhatsApp", NavigationState.WHATSAPP_CONTACT_INFO, title, desc, visibleControls);
        }

        // 4. WhatsApp Home / Chat List
        if (isWhatsAppChatListInternal(root)) {
            Log.i(TAG, "[A11Y_SCREEN_DETECT] Detected WhatsApp chat list / home screen.");
            return new ScreenInfo(pkg, "WhatsApp", NavigationState.WHATSAPP_CHAT_LIST, null, "Aap WhatsApp ki main screen par hain.", visibleControls);
        }

        // 5. Individual Conversation Screen
        boolean isConversation = isWhatsAppConversation(root);
        if (isConversation) {
            String chatTitle = extractActiveConversationTitle(root);
            String title = (chatTitle != null && !chatTitle.isEmpty()) ? chatTitle : null;
            String desc = (title != null)
                    ? "Aap WhatsApp par " + title + " ki chat mein hain."
                    : "Aap WhatsApp chat conversation mein hain.";
            Log.i(TAG, "[A11Y_SCREEN_DETECT] Detected WhatsApp conversation: Title='" + title + "' (isConvNode=" + isConversation + ")");
            return new ScreenInfo(pkg, "WhatsApp", NavigationState.WHATSAPP_CONVERSATION, title, desc, visibleControls);
        }

        // 6. Other WhatsApp Screen
        Log.i(TAG, "[A11Y_SCREEN_DETECT] Detected general WhatsApp screen.");
        return new ScreenInfo(pkg, "WhatsApp", NavigationState.WHATSAPP_OTHER_SCREEN, null, "Aap WhatsApp screen par hain.", visibleControls);
    }

    public boolean isWhatsAppCallScreenActiveInternal(AccessibilityNodeInfo root) {
        if (root == null) return false;
        String[] ids = new String[]{
                "com.whatsapp:id/call_state",
                "com.whatsapp:id/end_call_btn",
                "com.whatsapp:id/footer_end_call_btn",
                "com.whatsapp:id/call_end_btn",
                "com.whatsapp:id/voice_call_view"
        };
        for (String id : ids) {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(id);
            if (nodes != null && !nodes.isEmpty()) {
                return true;
            }
        }
        List<AccessibilityNodeInfo> byText = root.findAccessibilityNodeInfosByText("End call");
        return byText != null && !byText.isEmpty();
    }

    public boolean isWhatsAppVideoCallInternal(AccessibilityNodeInfo root) {
        if (root == null) return false;
        List<AccessibilityNodeInfo> byText = root.findAccessibilityNodeInfosByText("Video call");
        if (byText != null && !byText.isEmpty()) return true;
        List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/video_call_view");
        return nodes != null && !nodes.isEmpty();
    }

    public boolean isWhatsAppSearchScreenInternal(AccessibilityNodeInfo root) {
        if (root == null) return false;
        List<AccessibilityNodeInfo> searchNodes = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/search_src_text");
        if (searchNodes != null && !searchNodes.isEmpty()) return true;
        searchNodes = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/search_input");
        if (searchNodes != null && !searchNodes.isEmpty()) return true;

        List<AccessibilityNodeInfo> all = new ArrayList<>();
        collectAllNodes(root, all, 30);
        for (AccessibilityNodeInfo n : all) {
            if (n.isEditable()) {
                CharSequence hint = n.getHintText();
                if (hint != null && hint.toString().toLowerCase().contains("search")) {
                    return true;
                }
            }
        }
        return false;
    }

    public boolean isWhatsAppContactInfoScreenInternal(AccessibilityNodeInfo root) {
        if (root == null) return false;
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        collectAllNodes(root, all, 40);
        boolean hasMedia = false;
        boolean hasMute = false;
        for (AccessibilityNodeInfo n : all) {
            CharSequence text = n.getText();
            if (text != null) {
                String s = text.toString().toLowerCase();
                if (s.contains("media, links") || s.contains("disappearing messages")) hasMedia = true;
                if (s.contains("mute notifications") || s.contains("custom notifications")) hasMute = true;
            }
        }
        return hasMedia || hasMute;
    }

    public String extractContactInfoTitleInternal(AccessibilityNodeInfo root) {
        if (root == null) return null;
        List<AccessibilityNodeInfo> titleNodes = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/collapsing_toolbar");
        if (titleNodes != null && !titleNodes.isEmpty()) {
            CharSequence text = titleNodes.get(0).getText();
            if (!TextUtils.isEmpty(text) && isValidContactName(text.toString())) return text.toString().trim();
        }
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        collectAllNodes(root, all, 30);
        for (AccessibilityNodeInfo n : all) {
            if ("android.widget.TextView".contentEquals(n.getClassName())) {
                CharSequence text = n.getText();
                if (text != null && isValidContactName(text.toString()) && isHeaderNode(n)) {
                    return text.toString().trim();
                }
            }
        }
        return null;
    }

    public boolean isWhatsAppConversation(AccessibilityNodeInfo root) {
        if (root == null) return false;

        // Presence of message composer edit text
        List<AccessibilityNodeInfo> editNodes = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry");
        if (editNodes != null && !editNodes.isEmpty()) {
            return true;
        }

        List<AccessibilityNodeInfo> all = new ArrayList<>();
        collectAllNodes(root, all, 50);
        for (AccessibilityNodeInfo n : all) {
            String viewId = n.getViewIdResourceName();
            if (viewId != null) {
                if (viewId.equals("com.whatsapp:id/entry")
                        || viewId.equals("com.whatsapp:id/voice_note_btn")
                        || viewId.equals("com.whatsapp:id/send")
                        || viewId.equals("com.whatsapp:id/conversation_contact_name")
                        || viewId.equals("com.whatsapp:id/attach")
                        || viewId.equals("com.whatsapp:id/voice_call")
                        || viewId.equals("com.whatsapp:id/video_call")) {
                    return true;
                }
            }
            if (n.isEditable()) {
                CharSequence hint = n.getHintText();
                CharSequence text = n.getText();
                if ((hint != null && hint.toString().toLowerCase().contains("message"))
                        || (text != null && text.toString().toLowerCase().contains("message"))) {
                    return true;
                }
            }
            CharSequence desc = n.getContentDescription();
            if (desc != null) {
                String d = desc.toString().toLowerCase();
                if (d.contains("voice message") || d.contains("attach") || d.equals("send")) {
                    return true;
                }
            }
        }
        return false;
    }

    public boolean isWhatsAppChatListInternal(AccessibilityNodeInfo root) {
        if (root == null) return false;
        List<AccessibilityNodeInfo> entry = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/entry");
        if (entry != null && !entry.isEmpty()) return false;

        List<AccessibilityNodeInfo> fab = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/fab");
        if (fab != null && !fab.isEmpty()) return true;

        List<AccessibilityNodeInfo> tabs = root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/tabs");
        if (tabs != null && !tabs.isEmpty()) return true;

        List<AccessibilityNodeInfo> all = new ArrayList<>();
        collectAllNodes(root, all, 30);
        int tabCount = 0;
        for (AccessibilityNodeInfo n : all) {
            CharSequence text = n.getText();
            if (text != null) {
                String s = text.toString();
                if (s.equals("Chats") || s.equals("Updates") || s.equals("Calls") || s.equals("Communities")) {
                    tabCount++;
                }
            }
        }
        return tabCount >= 2;
    }

    public String extractActiveConversationTitle(AccessibilityNodeInfo root) {
        if (root == null) return null;

        // 1. Direct validated WhatsApp View IDs
        String[] titleIds = new String[]{
                "com.whatsapp:id/conversation_contact_name",
                "com.whatsapp:id/conversation_title",
                "com.whatsapp:id/chat_title",
                "com.whatsapp:id/action_bar_title",
                "com.whatsapp:id/contact_name",
                "com.whatsapp:id/title",
                "com.whatsapp:id/name"
        };
        for (String id : titleIds) {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(id);
            if (nodes != null && !nodes.isEmpty()) {
                for (AccessibilityNodeInfo n : nodes) {
                    CharSequence text = n.getText();
                    if (!TextUtils.isEmpty(text) && isValidContactName(text.toString())) {
                        return text.toString().trim();
                    }
                }
            }
        }

        // 2. Profile picture or header content descriptions
        List<AccessibilityNodeInfo> allNodes = new ArrayList<>();
        collectAllNodes(root, allNodes, 40);
        for (AccessibilityNodeInfo n : allNodes) {
            CharSequence desc = n.getContentDescription();
            if (desc != null) {
                String d = desc.toString().trim();
                String extracted = extractNameFromDescription(d);
                if (extracted != null && isValidContactName(extracted)) {
                    return extracted;
                }
            }
        }

        // 3. Header toolbar structural search: Top TextView
        for (AccessibilityNodeInfo n : allNodes) {
            if ("android.widget.TextView".contentEquals(n.getClassName())) {
                CharSequence text = n.getText();
                if (text != null) {
                    String s = text.toString().trim();
                    if (isValidContactName(s) && isHeaderNode(n)) {
                        return s;
                    }
                }
            }
        }

        return null;
    }

    public static boolean isValidContactName(String s) {
        if (s == null) return false;
        String trimmed = s.trim();
        if (trimmed.length() < 2 || trimmed.length() > 60) return false;
        String lower = trimmed.toLowerCase();
        if (lower.equals("whatsapp") || lower.equals("chats") || lower.equals("updates")
                || lower.equals("calls") || lower.equals("communities")
                || lower.equals("search") || lower.equals("search…") || lower.equals("search...")
                || lower.equals("status") || lower.contains("status") || lower.startsWith("add status")
                || lower.equals("my status") || lower.contains("channel")
                || lower.equals("online") || lower.equals("typing...") || lower.equals("typing")
                || lower.startsWith("last seen") || lower.contains("tap here for contact info")
                || lower.equals("message") || lower.equals("voice message") || lower.equals("send")
                || lower.equals("photo") || lower.equals("video") || lower.equals("document")
                || lower.equals("audio") || lower.equals("camera") || lower.equals("more options")
                || lower.equals("navigate up") || lower.equals("back")
                || lower.matches("^(?:[0-1]?[0-9]|2[0-3]):[0-5][0-9](?:\\s*[apAP][mM])?$")
                || lower.equals("yesterday") || lower.equals("today")) {
            return false;
        }
        return true;
    }

    public static String extractNameFromDescription(String d) {
        if (d == null) return null;
        String lower = d.toLowerCase();
        if (lower.startsWith("profile picture of ")) {
            return d.substring(19).trim();
        }
        if (lower.startsWith("profile photo of ")) {
            return d.substring(17).trim();
        }
        if (lower.startsWith("details for ")) {
            return d.substring(12).trim();
        }
        if (lower.startsWith("chat with ")) {
            return d.substring(10).trim();
        }
        if (lower.startsWith("contact info for ")) {
            return d.substring(17).trim();
        }
        if (lower.endsWith("'s profile")) {
            return d.substring(0, d.length() - 10).trim();
        }
        return null;
    }

    public static boolean isHeaderNode(AccessibilityNodeInfo n) {
        if (n == null) return false;
        Rect bounds = new Rect();
        n.getBoundsInScreen(bounds);
        return bounds.top >= 0 && bounds.top < 450 && bounds.bottom > 0;
    }

    public void collectVisibleControls(AccessibilityNodeInfo root, List<String> result) {
        if (root == null || result == null) return;
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        collectAllNodes(root, all, 50);
        for (AccessibilityNodeInfo n : all) {
            if (result.size() >= 25) break;
            if (n.isClickable() || n.isEditable()) {
                CharSequence desc = n.getContentDescription();
                CharSequence text = n.getText();
                String label = (!TextUtils.isEmpty(desc)) ? desc.toString().trim()
                        : (!TextUtils.isEmpty(text)) ? text.toString().trim() : null;
                if (label != null && !label.isEmpty() && !result.contains(label)) {
                    result.add(label);
                }
            }
        }
    }

    private void collectAllNodes(AccessibilityNodeInfo node, List<AccessibilityNodeInfo> list, int maxCount) {
        if (node == null || list.size() >= maxCount) return;
        list.add(node);
        int childCount = node.getChildCount();
        for (int i = 0; i < childCount && list.size() < maxCount; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                collectAllNodes(child, list, maxCount);
            }
        }
    }

    /**
     * Performs accessible global Back gesture.
     */
    public boolean performGlobalBack() {
        return performGlobalAction(GLOBAL_ACTION_BACK);
    }

    /**
     * Performs accessible global Home gesture.
     */
    public boolean performGlobalHome() {
        return performGlobalAction(GLOBAL_ACTION_HOME);
    }

    @Override
    public void onInterrupt() {
        Log.w(TAG, "BeMyEyesAccessibilityService interrupted");
    }

    @Override
    public boolean onUnbind(Intent intent) {
        sInstance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        sInstance = null;
    }
}
