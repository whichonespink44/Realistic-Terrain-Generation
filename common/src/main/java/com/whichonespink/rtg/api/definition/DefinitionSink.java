package com.whichonespink.rtg.api.definition;

import java.util.List;

/**
 * Collects ordered transactions from a definition contributor.
 *
 * <p>Each transaction needs a namespaced id and a nonempty list of edits. DefinitionResolver applies
 * the edits in order to a candidate copy, then validates the complete graph, including references to
 * other definitions. The transaction is accepted or rejected as a whole.
 *
 * <p>Submitting queues work rather than confirming acceptance. The sink is only valid on the contributing
 * thread during its callback, and a callback failure discards everything it queued.
 */
public interface DefinitionSink {

    void submit(String transactionId, List<DefinitionEdit> edits);
}
