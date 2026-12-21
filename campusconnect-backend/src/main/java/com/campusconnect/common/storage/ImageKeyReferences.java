package com.campusconnect.common.storage;

import java.util.Collection;
import java.util.Set;

/**
 * SPI: common DEFINES it, modules IMPLEMENT it (the same dependency-inversion trick as CollabRequestStatusLookup).
 * "Which of these keys are still in use?" That keeps common free of any module import.
 */
public interface ImageKeyReferences {
    Set<String> referenced(Collection<String> keys);
}