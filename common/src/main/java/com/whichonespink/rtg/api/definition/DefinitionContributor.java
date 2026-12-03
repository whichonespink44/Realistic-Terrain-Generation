package com.whichonespink.rtg.api.definition;

/**
 * Contributes definition transactions through Fabric's rtg-definitions entrypoint.
 *
 * <p>Submit edits through the supplied sink without world access. The sink belongs to this callback's
 * thread and expires when the callback returns. DefinitionResolver applies queued transactions after a
 * successful return. If the callback throws, all transactions queued by that callback are discarded.
 *
 * <p>This integration API is experimental.
 */
public interface DefinitionContributor {

    void contribute(DefinitionSink definitions);
}
