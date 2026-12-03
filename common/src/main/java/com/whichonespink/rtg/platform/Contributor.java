package com.whichonespink.rtg.platform;

import java.util.function.Supplier;

/**
 * Carries a provider ID and a lazy lookup for its contributor.
 *
 * <p>The loader owns instance reuse and construction failures. This handle doesn't create or cache an
 * instance until the caller asks for it.</p>
 */
public record Contributor<T>(String providerId, Supplier<T> factory) {

    public T getEntrypoint() {

        return factory.get();
    }
}
