package it.unict.isd.solar.service;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Enables the scheduled jobs, such as the removal of old processed messages. */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
