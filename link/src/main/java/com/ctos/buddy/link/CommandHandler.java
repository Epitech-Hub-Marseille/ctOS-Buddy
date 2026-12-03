package com.ctos.buddy.link;

/** Runs commands on the robot. Called on a single worker thread, in the order received. */
public interface CommandHandler {

    /** Reports the final outcome of an order command. Ignored for direct commands. */
    interface Completion {
        void succeed();

        /** @param message what the order found out, shown to the operator */
        default void succeed(String message) {
            succeed();
        }

        void fail(String message);
    }

    /**
     * Must return quickly: start the robot action and call the completion when it ends.
     * Throwing is allowed and counts as a failure of the command.
     */
    void onCommand(CommandRequest command, Completion completion) throws Exception;
}
