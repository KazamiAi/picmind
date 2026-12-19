package com.picmind.event;

/** Null recipient means a public image event or visibility invalidation. Payloads contain identifiers only. */
public record ImageChanged(String type, long imageId, Long recipient) { }
