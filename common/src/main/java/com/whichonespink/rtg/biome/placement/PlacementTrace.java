package com.whichonespink.rtg.biome.placement;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * Collects diagnostic events for a biome placement replay at one horizontal block position. The biome source
 * creates a fresh placement pipeline for the replay, so tracing doesn't add events to the live generator.
 *
 * <p>The result includes the final candidate, with detailed events from the stages that support tracing.
 * It isn't a complete explanation of every decision or a record of the biome stored in an existing chunk.
 * The event list is mutable and belongs to one replay.
 */
public final class PlacementTrace {

    private static final Gson JSON = new Gson();
    public final int x, z;
    private final JsonArray events = new JsonArray();

    public PlacementTrace(int x, int z) {

        this.x = x;
        this.z = z;
    }

    public boolean at(int x, int z) {

        return this.x == x && this.z == z;
    }

    /**
     * Adds an event with alternating field names and values. Every name must have a matching value.
     */
    public void add(String stage, Object... fields) {

        var event = new JsonObject();
        event.addProperty("stage", stage);
        for (int i = 0; i < fields.length; i += 2) {
            event.add(fields[i].toString(), JSON.toJsonTree(fields[i + 1]));
        }

        events.add(event);
    }

    public JsonObject finish(BiomeChoice result) {

        var out = new JsonObject();
        out.addProperty("trace_version", 1);
        out.addProperty("quart_block_x", x);
        out.addProperty("quart_block_z", z);
        out.addProperty("scope", "Full pipeline result; detailed decisions currently cover upland voting, mountain supporting faces and wetland support.");
        out.add("events", events);
        out.add("final_choice", JSON.toJsonTree(result));
        return out;
    }
}
