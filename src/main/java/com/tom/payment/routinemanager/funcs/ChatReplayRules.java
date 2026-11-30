package com.tom.payment.routinemanager.funcs;

import java.util.ArrayList;
import java.util.List;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.UserMessage;

/**
 * Keeps replayed turns alternating (F023, research R6): a check-in after Buddy's last reply makes two
 * assistant messages in a row, which the model wants as one. Pure.
 */
public final class ChatReplayRules {

    private ChatReplayRules() {
    }

    /** Joins consecutive messages of the same role with a blank line. */
    public static List<Message> join(List<Message> messages) {
        List<Message> result = new ArrayList<>();
        for (Message message : messages) {
            int last = result.size() - 1;
            if (last >= 0 && result.get(last).getMessageType() == message.getMessageType()) {
                result.set(last, of(message.getMessageType(), result.get(last).getText() + "\n\n" + message.getText()));
            } else {
                result.add(message);
            }
        }
        return result;
    }

    private static Message of(MessageType type, String text) {
        return type == MessageType.USER ? new UserMessage(text) : new AssistantMessage(text);
    }
}
