package com.tictactoe.session.adapters.in.web;

import java.time.Duration;

/**
 * How the live event stream behaves, supplied by the composition root (config) so the adapter
 * depends on nothing outside app and domain.
 *
 * @param heartbeat keep-alive comment interval while a stream is idle
 * @param timeout how long one stream stays open; EventSource then reconnects with Last-Event-ID
 */
public record StreamSettings(Duration heartbeat, Duration timeout) {}
