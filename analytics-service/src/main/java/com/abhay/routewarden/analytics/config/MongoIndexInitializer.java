package com.abhay.routewarden.analytics.config;

import com.abhay.routewarden.analytics.document.AccessEventDocument;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Creates the MongoDB indexes the analytics queries need (creating an existing index is a no-op):
 *   - (organizationId, timestamp) and (organizationId, routeId, timestamp): every query
 *     filters by tenant and time range, so these keep queries fast as data grows;
 *   - a TTL index on timestamp: MongoDB deletes events older than analytics.retention-days
 *     by itself.
 */
@Component
public class MongoIndexInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MongoIndexInitializer.class);

    private final MongoTemplate mongoTemplate;
    private final int retentionDays;

    public MongoIndexInitializer(MongoTemplate mongoTemplate,
                                 @Value("${analytics.retention-days}") int retentionDays) {
        this.mongoTemplate = mongoTemplate;
        this.retentionDays = retentionDays;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        try {
            IndexOperations indexes = mongoTemplate.indexOps(AccessEventDocument.class);
            indexes.createIndex(new Index().on("organizationId", Sort.Direction.ASC)
                    .on("timestamp", Sort.Direction.DESC).named("organization_timestamp"));
            indexes.createIndex(new Index().on("organizationId", Sort.Direction.ASC)
                    .on("routeId", Sort.Direction.ASC).on("timestamp", Sort.Direction.DESC)
                    .named("organization_route_timestamp"));
            indexes.createIndex(new Index().on("timestamp", Sort.Direction.ASC)
                    .expire(Duration.ofDays(retentionDays)).named("timestamp_ttl"));
            log.info("MongoDB indexes for access_events are ready (retention {} days)", retentionDays);
        }
        catch(RuntimeException exception) {
            log.warn("Could not create MongoDB indexes (is MongoDB running?): {}", exception.getMessage());
        }
    }
}
