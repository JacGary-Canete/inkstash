package com.inkstash.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/** Enables @Async so slow work (sending email) runs off the request thread. */
@Configuration
@EnableAsync
public class AsyncConfig {
}
