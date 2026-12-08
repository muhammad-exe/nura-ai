package com.bemyeyes.app.voice;

import android.content.Context;
import com.bemyeyes.app.utils.ContactResolver;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.*;

public class VoiceActionExecutorTest {

    private ConversationContext conversationContext;
    private ContactResolver contactResolver;
    private CommandProcessor commandProcessor;

    @Before
    public void setUp() {
        contactResolver = new ContactResolver();
        commandProcessor = new CommandProcessor(contactResolver);
        conversationContext = commandProcessor.getConversationContext();
    }

    @Test
    public void testNullCommandResultReturnsFailed() {
        VoiceActionExecutor executor = new VoiceActionExecutor(null, null, null, conversationContext);
        VoiceActionExecutor.ExecutionResult result = executor.execute(null);
        assertEquals(VoiceActionExecutor.ExecutionStatus.FAILED, result.getStatus());
        assertFalse(result.isSuccess());
        assertTrue(result.getSpokenFeedback().contains("Koyi hukum nahi mila"));
    }

    @Test
    public void testCancelActionClearsContextAndReturnsSuccess() {
        conversationContext.setPendingDraftMessage("Test draft");
        VoiceActionExecutor executor = new VoiceActionExecutor(null, null, null, conversationContext);

        CommandResult cancelCmd = new CommandResult(
                CommandAction.CANCEL_ACTION, "cancel", "cancel",
                "Action cancelled", null, false, true, false
        );
        VoiceActionExecutor.ExecutionResult result = executor.execute(cancelCmd);

        assertEquals(VoiceActionExecutor.ExecutionStatus.SUCCESS, result.getStatus());
        assertTrue(result.isSuccess());
        assertNull(conversationContext.getPendingDraftMessage());
    }

    @Test
    public void testRequiresConfirmationReturnsNeedsConfirmationStatus() {
        VoiceActionExecutor executor = new VoiceActionExecutor(null, null, null, conversationContext);

        CommandResult confirmCmd = new CommandResult(
                CommandAction.PHONE_CALL, "call Ali", "call ali",
                "Kya aap Ali ko call karna chahte hain?", null, false, true, true
        );
        VoiceActionExecutor.ExecutionResult result = executor.execute(confirmCmd);

        assertEquals(VoiceActionExecutor.ExecutionStatus.NEEDS_USER_CONFIRMATION, result.getStatus());
        assertFalse(result.isSuccess());
        assertEquals("Kya aap Ali ko call karna chahte hain?", result.getSpokenFeedback());
    }

    @Test
    public void testConfirmActionWithoutPendingActionReturnsFailed() {
        VoiceActionExecutor executor = new VoiceActionExecutor(null, null, null, conversationContext);

        CommandResult confirmCmd = new CommandResult(
                CommandAction.CONFIRM_ACTION, "haan", "haan",
                "Confirmed", null, false, true, false
        );
        VoiceActionExecutor.ExecutionResult result = executor.execute(confirmCmd);

        assertEquals(VoiceActionExecutor.ExecutionStatus.FAILED, result.getStatus());
        assertFalse(result.isSuccess());
        assertTrue(result.getSpokenFeedback().contains("koyi amal mojood nahi"));
    }

    @Test
    public void testConfirmActionWithPendingActionExecutesRunnable() {
        final boolean[] executed = {false};
        conversationContext.setAwaitingConfirmation(() -> executed[0] = true);

        VoiceActionExecutor executor = new VoiceActionExecutor(null, null, null, conversationContext);

        CommandResult confirmCmd = new CommandResult(
                CommandAction.CONFIRM_ACTION, "haan", "haan",
                "Confirmed", null, false, true, false
        );
        VoiceActionExecutor.ExecutionResult result = executor.execute(confirmCmd);

        assertEquals(VoiceActionExecutor.ExecutionStatus.SUCCESS, result.getStatus());
        assertTrue(result.isSuccess());
        assertTrue(executed[0]);
    }
}
