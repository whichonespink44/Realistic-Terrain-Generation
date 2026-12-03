package com.whichonespink.rtg.api.decoration;


/**
 * Builds a custom decoration from settings decoded by its registered codec.
 *
 * <p>Preparation happens when a brush is decoded, without a placement world. Return a non-null instance
 * whose immutable settings can safely be shared between concurrent placement attempts. Registry-dependent
 * checks belong in CustomDecoration.validate rather than world access during preparation.
 */
@FunctionalInterface
public interface DecorationFactory<T> {

    CustomDecoration prepare(T settings);
}
