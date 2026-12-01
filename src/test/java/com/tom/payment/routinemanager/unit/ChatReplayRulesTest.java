package com.tom.payment.routinemanager.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.UserMessage;

import com.tom.payment.routinemanager.funcs.ChatReplayRules;

/** Rule: replayed turns alternate, so a check-in next to a reply becomes one assistant turn (F023, research R6). */
class ChatReplayRulesTest {

    @Test
    void consecutiveSameRoleMessagesAreJoinedWithABlankLine() {
        List<Message> joined = ChatReplayRules.join(List.of(
                new AssistantMessage("Reply"), new AssistantMessage("Check-in"), new AssistantMessage("Again"),
                new UserMessage("Hi"), new UserMessage("Also")));
        assertEquals(2, joined.size());
        assertEquals(MessageType.ASSISTANT, joined.get(0).getMessageType());
        assertEquals("Reply\n\nCheck-in\n\nAgain", joined.get(0).getText());
        assertEquals(MessageType.USER, joined.get(1).getMessageType());
        assertEquals("Hi\n\nAlso", joined.get(1).getText());
    }

    @Test
    void alternatingTurnsAreUnchanged() {
        List<Message> turns = List.of(new UserMessage("a"), new AssistantMessage("b"), new UserMessage("c"));
        assertEquals(turns, ChatReplayRules.join(turns));
    }

    @Test
    void anEmptyListStaysEmpty() {
        assertTrue(ChatReplayRules.join(List.of()).isEmpty());
    }
}
