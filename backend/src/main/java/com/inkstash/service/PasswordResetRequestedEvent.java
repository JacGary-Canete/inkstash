package com.inkstash.service;

/**
 * Published when a reset token is created. The URL contains the token, so this
 * object stays in memory only and must never be logged or returned to the client.
 */
public record PasswordResetRequestedEvent(Long userId, String resetUrl) {}
