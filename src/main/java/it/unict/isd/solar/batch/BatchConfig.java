package it.unict.isd.solar.batch;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The threads that run the requests of a batch in parallel. */
@Configuration
public class BatchConfig {

    /** A few threads are enough: every request reads stored results, and the database pool has 10 connections. */
    static final int THREADS = 4;

    @Bean(destroyMethod = "shutdown")
    public ExecutorService batchExecutor() {
        return Executors.newFixedThreadPool(THREADS, Thread.ofPlatform().name("batch-", 1).daemon(true).factory());
    }
}
