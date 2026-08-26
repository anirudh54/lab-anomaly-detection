package com.digiantaksh.labanomaly.api;

import com.digiantaksh.labanomaly.config.DataContext;
import com.digiantaksh.labanomaly.pipeline.BatchProcessor;
import com.digiantaksh.labanomaly.tuning.BaselineTuningService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.nio.file.Path;

/**
 * Spring Boot entry point.
 *
 * <p>The API is a second way into the same pipeline the {@code Main} CLI drives — the same
 * {@link DataContext}, the same CSV ledgers, still no database. Nothing about atomicity, the
 * single-writer assumption, or the append-only rule changes by adding this layer; it is a
 * transport, not a second implementation.
 */
@SpringBootApplication(scanBasePackages = "com.digiantaksh.labanomaly")
public class ApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(ApiApplication.class, args);
    }

    /**
     * The one shared {@link DataContext}. Sharing a single instance matters: each ledger's lock
     * lives on its {@link com.digiantaksh.labanomaly.ledger.Ledger} object, so two contexts over
     * the same directory would be two sets of locks over one set of files.
     */
    @Bean
    public DataContext dataContext(@Value("${lab.data-root:data}") String dataRoot) {
        DataContext context = new DataContext(Path.of(dataRoot));
        context.initialize();
        return context;
    }

    @Bean
    public BatchProcessor batchProcessor(DataContext dataContext) {
        return new BatchProcessor(dataContext);
    }

    @Bean
    public BaselineTuningService baselineTuningService(DataContext dataContext) {
        return new BaselineTuningService(dataContext);
    }
}
