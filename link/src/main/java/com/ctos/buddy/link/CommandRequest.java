package com.ctos.buddy.link;

import com.google.gson.JsonObject;

/** A command received from the server. Direct commands are live control and expect no result. */
public final class CommandRequest {
    public final String commandId;
    public final String action;
    public final JsonObject params;
    public final boolean direct;

    public CommandRequest(String commandId, String action, JsonObject params, boolean direct) {
        this.commandId = commandId;
        this.action = action;
        this.params = params;
        this.direct = direct;
    }

    public double number(String name, double fallback) {
        return params.has(name) && params.get(name).isJsonPrimitive() ? params.get(name).getAsDouble() : fallback;
    }

    public String text(String name, String fallback) {
        return params.has(name) && params.get(name).isJsonPrimitive() ? params.get(name).getAsString() : fallback;
    }
}
