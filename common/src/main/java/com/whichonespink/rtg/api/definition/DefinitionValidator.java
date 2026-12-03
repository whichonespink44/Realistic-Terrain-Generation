package com.whichonespink.rtg.api.definition;

/**
 * Checks a complete candidate definition graph before it's accepted.
 *
 * <p>DefinitionResolver validates its baseline and every edited candidate through these callbacks.
 * Throw IllegalArgumentException to reject a candidate transaction with a warning. Validation can inspect
 * cross-definition references through the view, but changing a returned document won't change the candidate.
 */
public interface DefinitionValidator {

    void validate(DefinitionView definitions);
}
