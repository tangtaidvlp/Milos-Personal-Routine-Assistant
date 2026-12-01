package com.tom.payment.routinemanager.dto;

/** Answer of the check-in call (F023): the posted message, or {@code posted: false} with no message. */
public record CheckInResponse(boolean posted, ChatMessageDto message) {

    public static CheckInResponse notPosted() {
        return new CheckInResponse(false, null);
    }

    public static CheckInResponse posted(ChatMessageDto message) {
        return new CheckInResponse(true, message);
    }
}
