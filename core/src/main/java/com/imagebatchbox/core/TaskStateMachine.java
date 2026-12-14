package com.imagebatchbox.core;

/** Guards persisted batch task transitions against impossible state changes. */
public final class TaskStateMachine {
    public enum State { PENDING, PROCESSING, SUCCEEDED, FAILED, CANCELLED }
    private TaskStateMachine() {}

    public static boolean canTransition(State from, State to) {
        if (from == null || to == null || from == to) return false;
        switch (from) {
            case PENDING:
                return to == State.PROCESSING || to == State.CANCELLED;
            case PROCESSING:
                return to == State.SUCCEEDED || to == State.FAILED || to == State.CANCELLED;
            case FAILED:
                return to == State.PENDING;
            case SUCCEEDED:
            case CANCELLED:
            default:
                return false;
        }
    }
}
