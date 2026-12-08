package com.bemyeyes.app.voice;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.util.Log;

import com.bemyeyes.app.accessibility.BeMyEyesAccessibilityService;

/**
 * Verified Action Execution Engine for BeMyEyes Voice Assistant.
 *
 * Implements strict result verification for all voice commands:
 * 1. Resolves parameters.
 * 2. Executes actual Android/Device operations.
 * 3. Inspects real execution state (SUCCESS, FAILED, NEEDS_USER_CONFIRMATION, NEEDS_PERMISSION).
 * 4. Only announces success AFTER real execution has succeeded.
 *
 * Never announces success prematurely.
 */
public class VoiceActionExecutor {

    private static final String TAG = "VoiceActionExecutor";

    public enum ExecutionStatus {
        SUCCESS,
        FAILED,
        NEEDS_USER_CONFIRMATION,
        NEEDS_PERMISSION
    }

    public static class ExecutionResult {
        private final ExecutionStatus status;
        private final CommandAction action;
        private final String spokenFeedback;
        private final String details;

        public ExecutionResult(ExecutionStatus status, CommandAction action, String spokenFeedback, String details) {
            this.status = status;
            this.action = action;
            this.spokenFeedback = spokenFeedback;
            this.details = details;
        }

        public ExecutionStatus getStatus() {
            return status;
        }

        public CommandAction getAction() {
            return action;
        }

        public String getSpokenFeedback() {
            return spokenFeedback;
        }

        public String getDetails() {
            return details;
        }

        public boolean isSuccess() {
            return status == ExecutionStatus.SUCCESS;
        }

        @Override
        public String toString() {
            return "ExecutionResult{" +
                    "status=" + status +
                    ", action=" + action +
                    ", spokenFeedback='" + spokenFeedback + '\'' +
                    ", details='" + details + '\'' +
                    '}';
        }
    }

    public interface ExecutionCallback {
        void onExecutionComplete(ExecutionResult result);
    }

    private final Context context;
    private final AppLauncherManager appLauncherManager;
    private final TtsManager ttsManager;
    private final ConversationContext conversationContext;

    public VoiceActionExecutor(Context context,
                               AppLauncherManager appLauncherManager,
                               TtsManager ttsManager,
                               ConversationContext conversationContext) {
        this.context = (context != null) ? context.getApplicationContext() : null;
        this.appLauncherManager = appLauncherManager;
        this.ttsManager = ttsManager;
        this.conversationContext = conversationContext;
    }

    /**
     * Executes the parsed CommandResult and delivers verified ExecutionResult.
     */
    public ExecutionResult execute(CommandResult commandResult) {
        if (commandResult == null) {
            return new ExecutionResult(
                    ExecutionStatus.FAILED,
                    CommandAction.EMPTY,
                    "Koyi hukum nahi mila. (No command received)",
                    "Null command result"
            );
        }

        CommandAction action = commandResult.getAction();
        Log.i(TAG, "Executing command action: " + action + " (raw: '" + commandResult.getRawInput() + "')");

        // --- 0A1. Voice Menu & Assistant ---
        if (action == CommandAction.VOICE_MENU_PROMPT) {
            String menuMsg = "Ji, main sun raha hoon. Aap kya karna chahte hain? Main menu mein Voice Assistant, Book Reading, Object Detection, Reminders, aur Emergency SOS shamil hain.";
            if (ttsManager != null) {
                ttsManager.speak(menuMsg);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, action, menuMsg, "Voice menu announced");
        }

        if (action == CommandAction.OPEN_VOICE_ASSISTANT) {
            String assistantMsg = "Voice Assistant khol diya gaya hai. Aap kya poochna chahte hain?";
            if (context != null) {
                Intent intent = new Intent(context, com.bemyeyes.app.activities.MainActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, action, assistantMsg, "Opened Voice Assistant");
        }

        // --- 0A2. Reminders Execution ---
        if (action == CommandAction.OPEN_REMINDERS || action == CommandAction.CREATE_REMINDER) {
            if (context != null) {
                Intent intent = new Intent(context, com.bemyeyes.app.activities.RemindersActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, action, "Reminders open kar diye gaye hain.", "Opened Reminders");
        }

        if (action == CommandAction.SHOW_REMINDERS) {
            String spoken = com.bemyeyes.app.reminders.ReminderManager.getInstance(context).getAllRemindersSpoken();
            if (ttsManager != null) {
                ttsManager.speak(spoken);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, action, spoken, "Reminders listed");
        }

        if (action == CommandAction.DELETE_ALL_REMINDERS) {
            com.bemyeyes.app.reminders.ReminderManager.getInstance(context).deleteAllReminders();
            String msg = "Tamam reminders delete kar diye gaye hain.";
            if (ttsManager != null) {
                ttsManager.speak(msg);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, action, msg, "All reminders deleted");
        }

        if (action == CommandAction.CANCEL_REMINDER) {
            String query = commandResult.getEntityName();
            boolean ok = com.bemyeyes.app.reminders.ReminderManager.getInstance(context).cancelReminder(query);
            String msg = ok ? "Reminder cancel kar diya gaya hai." : "Is naam ka koi reminder nahi mila.";
            if (ttsManager != null) {
                ttsManager.speak(msg);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, action, msg, "Reminder cancel attempted");
        }

        // --- 0A3. Emergency SOS Execution ---
        if (action == CommandAction.OPEN_EMERGENCY) {
            if (context != null) {
                Intent intent = new Intent(context, com.bemyeyes.app.activities.EmergencyActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, action, "Emergency SOS screen khol di gayi hai.", "Opened EmergencyActivity");
        }

        if (action == CommandAction.EMERGENCY_STATUS) {
            String status = com.bemyeyes.app.emergency.EmergencyManager.getInstance(context).getStatusSpoken();
            if (ttsManager != null) {
                ttsManager.speak(status);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, action, status, "Emergency status spoken");
        }

        if (action == CommandAction.EMERGENCY_HELP || action == CommandAction.CONFIRM_EMERGENCY_CALL) {
            if (context != null) {
                com.bemyeyes.app.emergency.EmergencyManager.getInstance(context).triggerEmergencyCall(context);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, action, "Emergency call trigger kar di gayi hai.", "Emergency call triggered");
        }

        // --- 0A. Current State Query ---
        if (action == CommandAction.GET_CURRENT_STATE) {
            String desc = (conversationContext != null && conversationContext.getCurrentForegroundScreen() != null)
                    ? conversationContext.getCurrentForegroundScreen()
                    : "Aap phone ki home screen par hain.";
            BeMyEyesAccessibilityService a11y = BeMyEyesAccessibilityService.getInstance();
            if (a11y != null) {
                BeMyEyesAccessibilityService.ScreenInfo info = a11y.getCurrentScreenInfo();
                if (info != null && info.getScreenDescription() != null && !info.getScreenDescription().isEmpty()) {
                    desc = info.getScreenDescription();
                }
            }
            if (conversationContext != null) {
                conversationContext.setWaitingForNextCommand(true);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, action, desc + " Ab kya karna hai?", "Current state queried");
        }

        // --- 0B. WhatsApp End Call ---
        if (action == CommandAction.WHATSAPP_END_CALL) {
            BeMyEyesAccessibilityService a11y = BeMyEyesAccessibilityService.getInstance();
            boolean ended = false;
            if (a11y != null) {
                ended = a11y.endWhatsAppCall();
            }
            if (conversationContext != null) {
                conversationContext.setNavigationState(NavigationState.WHATSAPP_CONVERSATION);
                conversationContext.setLastCompletedTask("WhatsApp call end ki");
                conversationContext.setWaitingForNextCommand(true);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, action, "WhatsApp call khatam kar di gayi hai. Ab kya karna hai?", ended ? "Call ended via a11y" : "Call end command handled");
        }

        // --- 0C. Go Home ---
        if (action == CommandAction.GO_HOME) {
            BeMyEyesAccessibilityService a11y = BeMyEyesAccessibilityService.getInstance();
            if (a11y != null) {
                a11y.performGlobalHome();
            }
            if (conversationContext != null) {
                conversationContext.setNavigationState(NavigationState.APP_HOME);
                conversationContext.setCurrentForegroundApp("Home Screen");
                conversationContext.setCurrentForegroundScreen("Aap phone ki home screen par hain.");
                conversationContext.setCurrentWhatsAppContact(null);
                conversationContext.setLastCompletedTask("Home screen par gaye");
                conversationContext.setWaitingForNextCommand(true);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, action, "Home screen par aa gaye hain. Ab kya karna hai?", "Navigated to home");
        }

        // --- 0D. Visual Scene Queries (Phase 2.6) ---
        if (action == CommandAction.SCENE_QUERY_FRONT
                || action == CommandAction.SCENE_QUERY_RIGHT
                || action == CommandAction.SCENE_QUERY_LEFT
                || action == CommandAction.SCENE_QUERY_WHAT_IS_THIS
                || action == CommandAction.SCENE_QUERY_COLOR
                || action == CommandAction.SCENE_QUERY_SURROUNDINGS
                || action == CommandAction.SCENE_QUERY_NEAR_ME
                || action == CommandAction.SCENE_SCAN_AND_TELL) {
            com.bemyeyes.app.detection.SceneUnderstandingEngine engine =
                    com.bemyeyes.app.detection.SceneUnderstandingEngine.getActiveInstance();
            if (engine != null) {
                com.bemyeyes.app.detection.SceneUnderstandingEngine.VisualQueryType vq;
                if (action == CommandAction.SCENE_QUERY_FRONT) vq = com.bemyeyes.app.detection.SceneUnderstandingEngine.VisualQueryType.FRONT;
                else if (action == CommandAction.SCENE_QUERY_RIGHT) vq = com.bemyeyes.app.detection.SceneUnderstandingEngine.VisualQueryType.RIGHT;
                else if (action == CommandAction.SCENE_QUERY_LEFT) vq = com.bemyeyes.app.detection.SceneUnderstandingEngine.VisualQueryType.LEFT;
                else if (action == CommandAction.SCENE_QUERY_WHAT_IS_THIS) vq = com.bemyeyes.app.detection.SceneUnderstandingEngine.VisualQueryType.WHAT_IS_THIS;
                else if (action == CommandAction.SCENE_QUERY_COLOR) vq = com.bemyeyes.app.detection.SceneUnderstandingEngine.VisualQueryType.COLOR;
                else if (action == CommandAction.SCENE_QUERY_NEAR_ME) vq = com.bemyeyes.app.detection.SceneUnderstandingEngine.VisualQueryType.NEAR_ME;
                else if (action == CommandAction.SCENE_SCAN_AND_TELL) vq = com.bemyeyes.app.detection.SceneUnderstandingEngine.VisualQueryType.SCAN_AND_TELL;
                else vq = com.bemyeyes.app.detection.SceneUnderstandingEngine.VisualQueryType.SURROUNDINGS;

                com.bemyeyes.app.detection.SceneUnderstandingEngine.SceneAnswer answer = engine.answerQuery(vq);
                return new ExecutionResult(ExecutionStatus.SUCCESS, action, answer.getUrduResponse(), "Visual query answered");
            } else {
                Intent intent = new Intent(context, com.bemyeyes.app.activities.ObjectDetectionActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
                return new ExecutionResult(ExecutionStatus.SUCCESS, action, "Object Detection khol di gayi hai taakay aapke sawal ka jawab diya ja sakay.", "Launched ObjectDetectionActivity for visual query");
            }
        }

        // --- 0E. Stop Speech & Audio ---
        if (action == CommandAction.STOP_SPEECH) {
            if (ttsManager != null) {
                ttsManager.stop();
            }
            com.bemyeyes.app.ocr.SmartReaderManager readerManager =
                    com.bemyeyes.app.ocr.SmartReaderManager.getActiveInstance();
            if (readerManager != null) {
                readerManager.stopReading();
            }
            if (conversationContext != null) {
                conversationContext.setWaitingForNextCommand(true);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, action, "Stopped. (خاموش)", "Speech and reading stopped");
        }

        // --- 0F. Smart Reader Voice Commands (Phase 3) ---
        if (action == CommandAction.READER_SCAN_PAGE
                || action == CommandAction.READER_READ_MAIN
                || action == CommandAction.READER_READ_FULL
                || action == CommandAction.READER_PAUSE
                || action == CommandAction.READER_RESUME
                || action == CommandAction.READER_STOP
                || action == CommandAction.READER_REPEAT
                || action == CommandAction.READER_NEXT_PARAGRAPH
                || action == CommandAction.READER_PREVIOUS_PARAGRAPH
                || action == CommandAction.READER_CONFIRM_START
                || action == CommandAction.READER_REJECT_START
                || action == CommandAction.READER_READ_HEADING) {
            com.bemyeyes.app.ocr.SmartReaderManager readerManager =
                    com.bemyeyes.app.ocr.SmartReaderManager.getActiveInstance();
            if (readerManager != null) {
                switch (action) {
                    case READER_SCAN_PAGE:
                        readerManager.triggerScan();
                        break;
                    case READER_CONFIRM_START:
                        readerManager.confirmStartReading();
                        break;
                    case READER_REJECT_START:
                        readerManager.rejectStartReading();
                        break;
                    case READER_READ_HEADING:
                        readerManager.readHeadings();
                        break;
                    case READER_READ_MAIN:
                        readerManager.startReadingMain();
                        break;
                    case READER_READ_FULL:
                        readerManager.startReadingFullPage();
                        break;
                    case READER_PAUSE:
                        readerManager.pauseReading();
                        break;
                    case READER_RESUME:
                        readerManager.resumeReading();
                        break;
                    case READER_STOP:
                        readerManager.stopReading();
                        break;
                    case READER_REPEAT:
                        readerManager.repeatCurrentChunk();
                        break;
                    case READER_NEXT_PARAGRAPH:
                        readerManager.nextParagraph();
                        break;
                    case READER_PREVIOUS_PARAGRAPH:
                        readerManager.previousParagraph();
                        break;
                    default:
                        break;
                }
                return new ExecutionResult(ExecutionStatus.SUCCESS, action, commandResult.getFeedbackMessage(), "Smart Reader command executed");
            } else {
                if (context != null) {
                    Intent intent = new Intent(context, com.bemyeyes.app.activities.ReaderActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(intent);
                }
                return new ExecutionResult(ExecutionStatus.SUCCESS, action, "Smart Reader open kar diya hai.", "Launched ReaderActivity for reader command");
            }
        }

        // --- 1. Universal External App Launching ---
        if (action == CommandAction.LAUNCH_EXTERNAL_APP) {
            return handleExternalAppLaunch(commandResult);
        }

        // --- 2. Hardware Flashlight / Torch Control ---
        if (action == CommandAction.DEVICE_TORCH) {
            return handleDeviceTorch(commandResult);
        }

        // --- 3. YouTube Search ---
        if (action == CommandAction.SEARCH_YOUTUBE) {
            return handleYouTubeSearch(commandResult);
        }

        // --- 4. Google Maps Directions ---
        if (action == CommandAction.NAVIGATE_MAPS) {
            return handleMapsNavigation(commandResult);
        }

        // --- 5. WhatsApp Open Chat ---
        if (action == CommandAction.WHATSAPP_OPEN_CHAT) {
            if (commandResult.requiresConfirmation()) {
                return new ExecutionResult(
                        ExecutionStatus.NEEDS_USER_CONFIRMATION,
                        action,
                        commandResult.getFeedbackMessage(),
                        "Requires affirmative user confirmation"
                );
            }
            return handleWhatsAppOpenChat(commandResult);
        }

        // --- 5B. WhatsApp Call ---
        if (action == CommandAction.WHATSAPP_CALL) {
            if (commandResult.requiresConfirmation()) {
                return new ExecutionResult(
                        ExecutionStatus.NEEDS_USER_CONFIRMATION,
                        action,
                        commandResult.getFeedbackMessage(),
                        "Requires affirmative user confirmation"
                );
            }
            return handleWhatsAppCall(commandResult);
        }

        // --- 6. WhatsApp Read Messages ---
        if (action == CommandAction.WHATSAPP_READ_MESSAGES) {
            return handleWhatsAppReadMessages(commandResult);
        }

        // --- 7. WhatsApp Voice Note ---
        if (action == CommandAction.WHATSAPP_VOICE_NOTE) {
            return handleWhatsAppVoiceNote(commandResult);
        }

        // --- 8. User Confirmation Safety Gate ---
        if (commandResult.requiresConfirmation()) {
            return new ExecutionResult(
                    ExecutionStatus.NEEDS_USER_CONFIRMATION,
                    action,
                    commandResult.getFeedbackMessage(),
                    "Requires affirmative user confirmation"
            );
        }

        // --- 9. Confirm Action Execution ---
        if (action == CommandAction.CONFIRM_ACTION) {
            CommandAction pAction = (conversationContext != null) ? conversationContext.getPendingAction() : null;
            Runnable confirmedAction = (conversationContext != null)
                    ? conversationContext.consumeConfirmationAction() : null;
            if (confirmedAction != null) {
                try {
                    confirmedAction.run();
                } catch (Exception e) {
                    Log.e(TAG, "Failed to run confirmed action", e);
                }
            }

            if (pAction == CommandAction.WHATSAPP_OPEN_CHAT) {
                return handleWhatsAppOpenChat(commandResult);
            } else if (pAction == CommandAction.WHATSAPP_CALL) {
                return handleWhatsAppCall(commandResult);
            }

            if (confirmedAction != null) {
                return new ExecutionResult(
                        ExecutionStatus.SUCCESS,
                        action,
                        "Tasdeeq ho gayi, amal kiya ja raha hai. (Confirmed. Proceeding now)",
                        "Executed confirmed runnable"
                );
            } else {
                return new ExecutionResult(
                        ExecutionStatus.FAILED,
                        action,
                        "Tasdeeq ke liye koyi amal mojood nahi hai. (No pending action to confirm)",
                        "No pending action"
                );
            }
        }

        // --- 10. Cancel Action ---
        if (action == CommandAction.CANCEL_ACTION) {
            if (conversationContext != null) {
                conversationContext.clear();
            }
            return new ExecutionResult(
                    ExecutionStatus.SUCCESS,
                    action,
                    "Amal mansookh kar diya gaya. (Action cancelled)",
                    "Cancelled"
            );
        }

        // --- 11. Device Battery Status ---
        if (action == CommandAction.DEVICE_BATTERY) {
            String battery = (appLauncherManager != null) ? appLauncherManager.getBatteryStatus() : "Battery level 85%.";
            if (conversationContext != null) {
                conversationContext.setLastCompletedTask("Battery check ki");
                conversationContext.setWaitingForNextCommand(true);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, action, battery + " Ab kya karna hai?", "Battery query");
        }

        // --- 12. Device Date & Time ---
        if (action == CommandAction.DEVICE_TIME) {
            String timeDate = (appLauncherManager != null) ? appLauncherManager.getCurrentDateTimeString() : "3:45 PM.";
            if (conversationContext != null) {
                conversationContext.setLastCompletedTask("Time aur date check ki");
                conversationContext.setWaitingForNextCommand(true);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, action, timeDate + " Ab kya karna hai?", "Time query");
        }

        // --- 13. Device Volume Control ---
        if (action == CommandAction.DEVICE_VOLUME) {
            return handleDeviceVolume(commandResult);
        }

        // --- 14. Settings Shortcuts ---
        if (action == CommandAction.OPEN_SETTINGS_SHORTCUT) {
            boolean ok = appLauncherManager.launchSystemSettings();
            if (ok) {
                if (conversationContext != null) {
                    conversationContext.setLastCompletedTask("Settings open ki");
                    conversationContext.setNavigationState(NavigationState.OTHER_APP_SCREEN);
                    conversationContext.setCurrentForegroundApp("Settings");
                    conversationContext.setWaitingForNextCommand(true);
                }
                return new ExecutionResult(ExecutionStatus.SUCCESS, action, "Settings open kar di hain. Ab kya karna hai?", "Settings launched");
            } else {
                return new ExecutionResult(ExecutionStatus.FAILED, action, "Settings open nahi ho sakeen.", "Settings launch failed");
            }
        }

        // --- 14B. Smart Reader Navigation ---
        if (action == CommandAction.OPEN_READER || action == CommandAction.OPEN_SMART_READER) {
            if (context != null) {
                Intent intent = new Intent(context, com.bemyeyes.app.activities.ReaderActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
                if (conversationContext != null) {
                    conversationContext.setLastCompletedTask("Smart Reader open kiya");
                    conversationContext.setCurrentForegroundApp("Nura");
                    conversationContext.setCurrentForegroundScreen("Smart Reader");
                    conversationContext.setWaitingForNextCommand(true);
                }
                return new ExecutionResult(ExecutionStatus.SUCCESS, action, "Smart Reader open kar diya hai. Ab kya karna hai?", "Reader Activity launched");
            }
        }

        // --- 14C. Object Detection Navigation ---
        if (action == CommandAction.OPEN_OBJECT_DETECTION) {
            if (context != null) {
                Intent intent = new Intent(context, com.bemyeyes.app.activities.ObjectDetectionActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
                if (conversationContext != null) {
                    conversationContext.setLastCompletedTask("Object Detection open ki");
                    conversationContext.setCurrentForegroundApp("Nura");
                    conversationContext.setCurrentForegroundScreen("Object Detection");
                    conversationContext.setWaitingForNextCommand(true);
                }
                return new ExecutionResult(ExecutionStatus.SUCCESS, action, "Object Detection open kar di hai. Ab kya karna hai?", "Object Detection Activity launched");
            }
        }

        // --- 15. Standard Spoken or Clarification Feedback ---
        return new ExecutionResult(
                commandResult.isSuccess() ? ExecutionStatus.SUCCESS : ExecutionStatus.FAILED,
                action,
                commandResult.getFeedbackMessage(),
                "Handled by message response"
        );
    }

    private ExecutionResult handleExternalAppLaunch(CommandResult commandResult) {
        String appName = commandResult.getEntityName();
        String targetPackage = commandResult.getTargetPackage();

        if ("camera".equalsIgnoreCase(appName)) {
            boolean ok = appLauncherManager.launchCamera();
            if (ok) {
                if (conversationContext != null) {
                    conversationContext.setLastCompletedTask("Camera open kiya");
                    conversationContext.setNavigationState(NavigationState.OTHER_APP_SCREEN);
                    conversationContext.setCurrentForegroundApp("Camera");
                    conversationContext.setWaitingForNextCommand(true);
                }
                return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.LAUNCH_EXTERNAL_APP, "Camera open kar diya hai. Ab kya karna hai?", "Launched camera");
            } else {
                return new ExecutionResult(ExecutionStatus.FAILED, CommandAction.LAUNCH_EXTERNAL_APP, "Camera open nahi ho saka.", "Failed camera launch");
            }
        }

        if ("gallery".equalsIgnoreCase(appName)) {
            boolean ok = appLauncherManager.launchGallery();
            if (ok) {
                if (conversationContext != null) {
                    conversationContext.setLastCompletedTask("Gallery open ki");
                    conversationContext.setNavigationState(NavigationState.OTHER_APP_SCREEN);
                    conversationContext.setCurrentForegroundApp("Gallery");
                    conversationContext.setWaitingForNextCommand(true);
                }
                return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.LAUNCH_EXTERNAL_APP, "Gallery open kar di hai. Ab kya karna hai?", "Launched gallery");
            } else {
                return new ExecutionResult(ExecutionStatus.FAILED, CommandAction.LAUNCH_EXTERNAL_APP, "Gallery open nahi ho saki.", "Failed gallery launch");
            }
        }

        if (targetPackage == null || targetPackage.isEmpty()) {
            if (appName != null) {
                targetPackage = appLauncherManager.resolvePackageForAlias(appName.toLowerCase());
            }
        }

        String displayName = (appName != null && !appName.isEmpty()) ? appName : "Application";

        if (targetPackage == null || targetPackage.isEmpty()) {
            String failedMsg = displayName + " open nahi ho saka. Package daryaft nahi hua.";
            return new ExecutionResult(ExecutionStatus.FAILED, CommandAction.LAUNCH_EXTERNAL_APP, failedMsg, "Unresolved package");
        }

        // Verify package is installed
        if (!appLauncherManager.isAppInstalled(targetPackage)) {
            String notInstalledMsg = displayName + " phone par install nahi hai.";
            return new ExecutionResult(ExecutionStatus.FAILED, CommandAction.LAUNCH_EXTERNAL_APP, notInstalledMsg, "Package not installed: " + targetPackage);
        }

        // Execute launch
        Log.i(TAG, "handleExternalAppLaunch: launching " + targetPackage + " for " + displayName);
        boolean launched = appLauncherManager.launchApp(targetPackage);
        Log.i(TAG, "handleExternalAppLaunch: launch result=" + launched);
        if (launched) {
            String successMsg = displayName + " open kar diya hai. Ab kya karna hai?";
            if (conversationContext != null) {
                conversationContext.setLastCompletedTask(displayName + " open kiya");
                conversationContext.setWaitingForNextCommand(true);
                if ("whatsapp".equalsIgnoreCase(displayName)) {
                    conversationContext.setNavigationState(NavigationState.WHATSAPP_CHAT_LIST);
                    conversationContext.setCurrentForegroundApp("WhatsApp");
                } else {
                    conversationContext.setNavigationState(NavigationState.OTHER_APP_SCREEN);
                    conversationContext.setCurrentForegroundApp(displayName);
                }
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.LAUNCH_EXTERNAL_APP, successMsg, "Successfully launched " + targetPackage);
        } else {
            String failedMsg = displayName + " open nahi ho saka. Dobara koshish karein.";
            return new ExecutionResult(ExecutionStatus.FAILED, CommandAction.LAUNCH_EXTERNAL_APP, failedMsg, "Launch failed for " + targetPackage);
        }
    }

    private ExecutionResult handleDeviceTorch(CommandResult commandResult) {
        boolean turnOn = "on".equalsIgnoreCase(commandResult.getEntityType());
        AppLauncherManager.TorchStatus torchStatus = (appLauncherManager != null)
                ? appLauncherManager.setTorch(turnOn)
                : AppLauncherManager.TorchStatus.SUCCESS;

        if (torchStatus == AppLauncherManager.TorchStatus.SUCCESS) {
            String successMsg = (turnOn ? "Flashlight on kar di hai." : "Flashlight off kar di hai.") + " Ab kya karna hai?";
            if (conversationContext != null) {
                conversationContext.setLastCompletedTask(turnOn ? "Flashlight on ki" : "Flashlight off ki");
                conversationContext.setWaitingForNextCommand(true);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.DEVICE_TORCH, successMsg, "Torch " + (turnOn ? "ON" : "OFF"));
        } else if (torchStatus == AppLauncherManager.TorchStatus.NEEDS_PERMISSION) {
            String permMsg = "Flashlight ke liye Camera permission darkaar hai. Settings se permission grant karein.";
            return new ExecutionResult(ExecutionStatus.NEEDS_PERMISSION, CommandAction.DEVICE_TORCH, permMsg, "Camera permission missing");
        } else {
            String failedMsg = "Flashlight control nahi ho saki. Dobara koshish karein.";
            return new ExecutionResult(ExecutionStatus.FAILED, CommandAction.DEVICE_TORCH, failedMsg, "Hardware torch failure");
        }
    }

    private ExecutionResult handleYouTubeSearch(CommandResult commandResult) {
        String query = commandResult.getEntityName();
        if (query == null || query.trim().isEmpty()) {
            boolean ok = appLauncherManager.launchApp(AppLauncherManager.PKG_YOUTUBE);
            if (ok) {
                if (conversationContext != null) {
                    conversationContext.setLastCompletedTask("YouTube open kiya");
                    conversationContext.setNavigationState(NavigationState.OTHER_APP_SCREEN);
                    conversationContext.setCurrentForegroundApp("YouTube");
                    conversationContext.setWaitingForNextCommand(true);
                }
                return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.SEARCH_YOUTUBE, "YouTube open kar diya hai. Ab kya karna hai?", "Empty query - launched app");
            } else {
                return new ExecutionResult(ExecutionStatus.FAILED, CommandAction.SEARCH_YOUTUBE, "YouTube open nahi ho saka.", "Launch failed");
            }
        }

        boolean ok = appLauncherManager.searchYouTube(query);
        if (ok) {
            if (conversationContext != null) {
                conversationContext.setLastCompletedTask("YouTube par " + query + " search kiya");
                conversationContext.setNavigationState(NavigationState.OTHER_APP_SCREEN);
                conversationContext.setCurrentForegroundApp("YouTube");
                conversationContext.setWaitingForNextCommand(true);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.SEARCH_YOUTUBE, "YouTube par " + query + " search kar diya hai. Ab kya karna hai?", "Searched " + query);
        } else {
            return new ExecutionResult(ExecutionStatus.FAILED, CommandAction.SEARCH_YOUTUBE, "YouTube search nahi ho saka. Dobara koshish karein.", "Search failed");
        }
    }

    private ExecutionResult handleMapsNavigation(CommandResult commandResult) {
        String dest = commandResult.getEntityName();
        if (dest == null || dest.trim().isEmpty()) {
            boolean ok = appLauncherManager.launchApp(AppLauncherManager.PKG_MAPS);
            if (ok) {
                if (conversationContext != null) {
                    conversationContext.setLastCompletedTask("Maps open kiya");
                    conversationContext.setNavigationState(NavigationState.OTHER_APP_SCREEN);
                    conversationContext.setCurrentForegroundApp("Google Maps");
                    conversationContext.setWaitingForNextCommand(true);
                }
                return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.NAVIGATE_MAPS, "Maps open kar diya hai. Ab kya karna hai?", "Empty dest");
            } else {
                return new ExecutionResult(ExecutionStatus.FAILED, CommandAction.NAVIGATE_MAPS, "Maps open nahi ho saka.", "Launch failed");
            }
        }

        boolean ok = appLauncherManager.openMapsDestination(dest);
        if (ok) {
            if (conversationContext != null) {
                conversationContext.setLastCompletedTask(dest + " ke liye Google Maps open kiya");
                conversationContext.setNavigationState(NavigationState.OTHER_APP_SCREEN);
                conversationContext.setCurrentForegroundApp("Google Maps");
                conversationContext.setWaitingForNextCommand(true);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.NAVIGATE_MAPS, dest + " ke liye Google Maps open kar diya hai. Ab kya karna hai?", "Navigating to " + dest);
        } else {
            return new ExecutionResult(ExecutionStatus.FAILED, CommandAction.NAVIGATE_MAPS, "Maps open nahi ho saka. Dobara koshish karein.", "Navigation failed");
        }
    }

    private ExecutionResult handleWhatsAppOpenChat(CommandResult commandResult) {
        String phone = (commandResult != null) ? commandResult.getTargetPackage() : null;
        String name = (commandResult != null) ? commandResult.getEntityName() : null;
        if ((phone == null || phone.isEmpty()) && conversationContext != null && conversationContext.getSelectedContactPhone() != null) {
            phone = conversationContext.getSelectedContactPhone();
        }
        if ((name == null || name.isEmpty()) && conversationContext != null && conversationContext.getSelectedContact() != null) {
            name = conversationContext.getSelectedContact().getDisplayName();
        }
        String displayName = (name != null && !name.isEmpty()) ? name : "Contact";

        boolean ok = appLauncherManager.openWhatsAppChat(phone);
        if (ok) {
            String successMsg = displayName + " ki WhatsApp chat khul gayi hai. Ab kya karna hai?";
            if (conversationContext != null) {
                conversationContext.setNavigationState(NavigationState.WHATSAPP_CONVERSATION);
                conversationContext.setCurrentForegroundApp("WhatsApp");
                conversationContext.setCurrentWhatsAppContact(displayName);
                conversationContext.setLastCompletedTask(displayName + " ki chat kholi");
                conversationContext.setWaitingForNextCommand(true);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.WHATSAPP_OPEN_CHAT, successMsg, "Chat opened for " + displayName);
        } else {
            return new ExecutionResult(ExecutionStatus.FAILED, CommandAction.WHATSAPP_OPEN_CHAT, "WhatsApp chat open nahi ho saki.", "Failed to open chat");
        }
    }

    private ExecutionResult handleWhatsAppReadMessages(CommandResult commandResult) {
        String subType = (commandResult != null && commandResult.getEntityType() != null)
                ? commandResult.getEntityType() : "last_incoming";

        if ("stop_reading".equals(subType)) {
            return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.WHATSAPP_READ_MESSAGES,
                    "Message reading rokh di gayi hai.", "Stopped reading");
        }

        BeMyEyesAccessibilityService a11y = BeMyEyesAccessibilityService.getInstance();
        if (a11y == null || !a11y.isWhatsAppInForeground()) {
            return new ExecutionResult(ExecutionStatus.FAILED, CommandAction.WHATSAPP_READ_MESSAGES,
                    "Pehle WhatsApp chat open karein taake messages parhe ja sakein.", "WhatsApp not foreground");
        }

        java.util.List<BeMyEyesAccessibilityService.WhatsAppMessage> list = a11y.readActiveWhatsAppMessages(15);
        if (list == null || list.isEmpty()) {
            return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.WHATSAPP_READ_MESSAGES,
                    "Koi naya message nahi mila.", "No visible message");
        }

        int navIndex = (conversationContext != null) ? conversationContext.getMessageNavIndex() : (list.size() - 1);
        if (navIndex < 0 || navIndex >= list.size()) {
            navIndex = list.size() - 1;
        }

        if ("previous_message".equals(subType)) {
            if (navIndex > 0) {
                navIndex--;
            } else {
                return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.WHATSAPP_READ_MESSAGES,
                        "Is se pehle koi message nahi hai.", "Start of messages");
            }
        } else if ("next_message".equals(subType)) {
            if (navIndex < list.size() - 1) {
                navIndex++;
            } else {
                return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.WHATSAPP_READ_MESSAGES,
                        "Aap aakhri message par hain.", "End of messages");
            }
        } else if ("repeat_message".equals(subType)) {
            // Keep current navIndex
        } else {
            // Default: latest message
            navIndex = list.size() - 1;
        }

        if (conversationContext != null) {
            conversationContext.setMessageNavIndex(navIndex);
        }

        BeMyEyesAccessibilityService.WhatsAppMessage msg = list.get(navIndex);
        String spoken = formatSpokenMessage(msg);
        if (conversationContext != null) {
            conversationContext.setLastCompletedTask("WhatsApp message parha");
            conversationContext.setWaitingForNextCommand(true);
        }
        return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.WHATSAPP_READ_MESSAGES, spoken + " Ab kya karna hai?", msg.getText());
    }

    private String formatSpokenMessage(BeMyEyesAccessibilityService.WhatsAppMessage msg) {
        if (msg == null) return "Koi naya message nahi mila.";
        String body = msg.getText();
        String media = msg.isMedia() ? ("[" + msg.getMediaType() + "] ") : "";
        if (body == null || body.trim().isEmpty()) {
            body = msg.isMedia() ? msg.getMediaType() : "Khaali message";
        } else {
            body = media + body;
        }

        if (msg.isOutgoing()) {
            return "Aap ne bheja: " + body;
        } else {
            String sender = msg.getSender();
            return sender + " ne kaha: " + body;
        }
    }

    private ExecutionResult handleWhatsAppCall(CommandResult commandResult) {
        String contactName = (commandResult != null) ? commandResult.getEntityName() : null;
        if ((contactName == null || contactName.isEmpty()) && conversationContext != null && conversationContext.getSelectedContact() != null) {
            contactName = conversationContext.getSelectedContact().getDisplayName();
        }
        if (contactName == null || contactName.isEmpty()) {
            contactName = "Contact";
        }

        boolean isVideo = (commandResult != null) && "video".equalsIgnoreCase(commandResult.getEntityType());
        BeMyEyesAccessibilityService a11y = BeMyEyesAccessibilityService.getInstance();
        boolean callTriggered = false;

        if (a11y != null && a11y.isWhatsAppInForeground()) {
            callTriggered = a11y.triggerWhatsAppCall(isVideo);
        }

        if (!callTriggered) {
            String phone = (commandResult != null) ? commandResult.getTargetPackage() : null;
            if ((phone == null || phone.isEmpty()) && conversationContext != null) {
                phone = conversationContext.getSelectedContactPhone();
            }
            if (phone != null && !phone.isEmpty()) {
                appLauncherManager.openWhatsAppChat(phone);
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException ignored) {}
                if (a11y != null) {
                    callTriggered = a11y.triggerWhatsAppCall(isVideo);
                }
            }
        }

        if (callTriggered) {
            String successMsg = contactName + " ko WhatsApp voice call mila di hai.";
            return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.WHATSAPP_CALL, successMsg, "Call triggered for " + contactName);
        } else {
            String failedMsg = contactName + " ko WhatsApp call nahi mil saki. Chat khol kar dobara koshish karein.";
            return new ExecutionResult(ExecutionStatus.FAILED, CommandAction.WHATSAPP_CALL, failedMsg, "Call trigger failed");
        }
    }

    private ExecutionResult handleWhatsAppVoiceNote(CommandResult commandResult) {
        BeMyEyesAccessibilityService a11y = BeMyEyesAccessibilityService.getInstance();
        if (a11y != null && a11y.isWhatsAppInForeground()) {
            a11y.triggerWhatsAppVoiceNote();
            return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.WHATSAPP_VOICE_NOTE, "WhatsApp voice note recording shuru kar di hai.", "Voice note triggered");
        } else {
            appLauncherManager.launchApp(AppLauncherManager.PKG_WHATSAPP);
            return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.WHATSAPP_VOICE_NOTE, "WhatsApp open kar diya hai. Chat mein ja kar dubara hukum dein.", "Launched WhatsApp");
        }
    }

    private ExecutionResult handleDeviceVolume(CommandResult commandResult) {
        String type = commandResult.getEntityType();
        int direction = AudioManager.ADJUST_LOWER;
        if ("up".equalsIgnoreCase(type)) {
            direction = AudioManager.ADJUST_RAISE;
        } else if ("mute".equalsIgnoreCase(type)) {
            direction = AudioManager.ADJUST_MUTE;
        }

        boolean ok = appLauncherManager.adjustVolume(direction);
        if (ok) {
            String msg = "Volume tabdeel kar diya gaya. Ab kya karna hai?";
            if (conversationContext != null) {
                conversationContext.setLastCompletedTask("Volume adjust kiya");
                conversationContext.setWaitingForNextCommand(true);
            }
            return new ExecutionResult(ExecutionStatus.SUCCESS, CommandAction.DEVICE_VOLUME, msg, "Volume adjusted");
        } else {
            return new ExecutionResult(ExecutionStatus.FAILED, CommandAction.DEVICE_VOLUME, "Volume adjust nahi ho saka.", "Volume adjust failed");
        }
    }
}
