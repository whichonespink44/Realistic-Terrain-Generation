package com.whichonespink.rtg.decoration.feature.ore;

/**
 * Connects native BulkSectionAccess instances to their reusable ore lookup and iteration helpers.
 * OreSectionWorkMixin supplies the implementation, keeping helper ownership with the section access
 * rather than a world or a worker thread.
 */
public interface OreSectionWork {

    OreSectionAccess rtg$oreWork();
}
