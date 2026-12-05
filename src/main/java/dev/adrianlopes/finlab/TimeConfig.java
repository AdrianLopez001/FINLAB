package dev.adrianlopes.finlab;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * The app asks this Clock for "now" instead of calling now() directly.
 * In production it is the system clock; tests swap it for one they control,
 * so rules that depend on the time of day can be tested at any hour.
 */
@Configuration
public class TimeConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
