package com.whichonespink.rtg.api.definition;

import java.util.Set;

import com.google.gson.JsonObject;

/**
 * Exposes definition documents for inspection without exposing the stored JSON for mutation.
 *
 * <p>Use keys to enumerate addresses and document to read a detached copy. A missing definition returns
 * null. Validators receive this view of the complete candidate graph, so related documents can be checked
 * together without editing the resolver's state.
 */
public interface DefinitionView {

    Set<DefinitionKey> keys();

    JsonObject document(DefinitionKey key);
}
