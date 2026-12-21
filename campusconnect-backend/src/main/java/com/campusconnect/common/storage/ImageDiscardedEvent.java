package com.campusconnect.common.storage;

/** Published INSIDE a transaction when a stored image is no longer used. The object is deleted after commit. */
public record ImageDiscardedEvent(String key) {}