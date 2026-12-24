package com.niva.backend.notification.application;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** @param apiUrl Telegram's Bot API, changed only in tests */
@ConfigurationProperties("niva.messaging.telegram")
record TelegramProperties(@DefaultValue("https://api.telegram.org") String apiUrl) {
}
