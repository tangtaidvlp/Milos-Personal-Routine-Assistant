package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.tom.payment.routinemanager.funcs.BuddyRolePrompt;
import com.tom.payment.routinemanager.service.BuddyCall;

/** Rule: Buddy's chat role text mentions reflections only while Reflection is on (F024). */
class BuddyRolePromptTest {

    @Test
    void chatTextHasNoReflectionWhileOff() {
        String off = BuddyRolePrompt.forCall(BuddyCall.CHAT, false);
        assertFalse(off.contains("getReflection"));
        assertFalse(off.contains("Reflection page"));
        assertFalse(off.contains("what really happened and is separate"));
        assertTrue(off.contains("Reflections are turned off"));
        assertTrue(off.contains("Past days: no new tasks and no time changes in the plan."));
    }

    @Test
    void chatTextIsUnchangedWhileOn() {
        String on = BuddyRolePrompt.forCall(BuddyCall.CHAT, true);
        assertTrue(on.contains("getReflection"));
        assertTrue(on.contains("on the Reflection page"));
        assertFalse(on.contains("Reflections are turned off"));
        assertNotEquals(on, BuddyRolePrompt.forCall(BuddyCall.CHAT, false));
    }

    @Test
    void chatTextCoversTheToDoListWithReflectionOnAndOff() {
        for (boolean reflection : new boolean[] {true, false}) {
            String chat = BuddyRolePrompt.forCall(BuddyCall.CHAT, reflection);
            assertTrue(chat.contains("listTodos"));
            assertTrue(chat.contains("proposeTodoDeletion"));
        }
    }

    @Test
    void otherCallsDoNotChange() {
        for (BuddyCall call : new BuddyCall[] {BuddyCall.REFLECTION_FEEDBACK, BuddyCall.CHECK_IN}) {
            assertTrue(BuddyRolePrompt.forCall(call, false).equals(BuddyRolePrompt.forCall(call, true)));
        }
    }
}
