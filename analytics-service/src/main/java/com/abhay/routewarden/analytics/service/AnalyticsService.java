package com.abhay.routewarden.analytics.service;

import com.abhay.routewarden.analytics.document.AccessEventDocument;
import com.abhay.routewarden.analytics.dto.responseDto.AccessEventResponse;
import com.abhay.routewarden.analytics.dto.responseDto.RouteStatsResponse;
import com.abhay.routewarden.analytics.dto.responseDto.SummaryResponse;
import com.abhay.routewarden.analytics.dto.responseDto.TimelinePointResponse;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationExpression;
import org.springframework.data.mongodb.core.aggregation.BooleanOperators;
import org.springframework.data.mongodb.core.aggregation.ComparisonOperators;
import org.springframework.data.mongodb.core.aggregation.ConditionalOperators;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Usage statistics computed by MongoDB aggregation pipelines. Each pipeline is
 * "$match (tenant + time range) -> $group (count / sum / avg / max) -> $sort",
 * so MongoDB does the counting and only small results come back to Java.
 */
@Service
public class AnalyticsService {

    private final MongoTemplate mongoTemplate;

    public AnalyticsService(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public SummaryResponse summary(Long organizationId, Instant from, Instant to) {
        Criteria criteria = criteria(organizationId, from, to);

        Aggregation totals = Aggregation.newAggregation(
                Aggregation.match(criteria),
                Aggregation.group()
                        .count().as("totalRequests")
                        .sum(countWhen(statusBelow(400))).as("successfulRequests")
                        .sum(countWhen(BooleanOperators.And.and(statusAtLeast(400), statusBelow(500)))).as("clientErrors")
                        .sum(countWhen(statusAtLeast(500))).as("serverErrors")
                        .sum(countWhen(ComparisonOperators.Eq.valueOf("rateLimited").equalToValue(true))).as("rateLimitedRequests")
                        .avg("durationMs").as("averageDurationMs")
                        .max("durationMs").as("maxDurationMs"));

        Document result = mongoTemplate.aggregate(totals, AccessEventDocument.class, Document.class)
                .getUniqueMappedResult();

        Aggregation byOutcome = Aggregation.newAggregation(
                Aggregation.match(criteria),
                Aggregation.group("outcome").count().as("count"),
                Aggregation.sort(Sort.Direction.DESC, "count"));

        Map<String, Long> outcomes = new LinkedHashMap<String, Long>();
        for(Document row : mongoTemplate.aggregate(byOutcome, AccessEventDocument.class, Document.class)) {
            outcomes.put(String.valueOf(row.get("_id")), longValue(row, "count"));
        }

        long total = longValue(result, "totalRequests");
        long successful = longValue(result, "successfulRequests");
        double successRate = total == 0 ? 0 : round(successful * 100.0 / total);

        return new SummaryResponse(organizationId, from, to, total, successful,
                longValue(result, "clientErrors"), longValue(result, "serverErrors"),
                longValue(result, "rateLimitedRequests"), successRate,
                round(doubleValue(result, "averageDurationMs")), longValue(result, "maxDurationMs"), outcomes);
    }

    public List<RouteStatsResponse> routes(Long organizationId, Instant from, Instant to) {
        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.match(criteria(organizationId, from, to).and("routeId").ne(null)),
                Aggregation.group("organizationId", "routeId")
                        .count().as("totalRequests")
                        .sum(countWhen(statusAtLeast(400))).as("errorRequests")
                        .sum(countWhen(ComparisonOperators.Eq.valueOf("rateLimited").equalToValue(true))).as("rateLimitedRequests")
                        .avg("durationMs").as("averageDurationMs")
                        .max("durationMs").as("maxDurationMs")
                        .max("timestamp").as("lastRequestAt"),
                Aggregation.sort(Sort.Direction.DESC, "totalRequests"),
                Aggregation.limit(200));

        List<RouteStatsResponse> response = new ArrayList<RouteStatsResponse>();
        for(Document row : mongoTemplate.aggregate(aggregation, AccessEventDocument.class, Document.class)) {
            Document id = row.get("_id", Document.class);
            Object organization = id == null ? null : id.get("organizationId");
            response.add(new RouteStatsResponse(
                    organization instanceof Number number ? number.longValue() : null,
                    id == null ? null : id.getString("routeId"),
                    longValue(row, "totalRequests"), longValue(row, "errorRequests"),
                    longValue(row, "rateLimitedRequests"), round(doubleValue(row, "averageDurationMs")),
                    longValue(row, "maxDurationMs"), instantValue(row, "lastRequestAt")));
        }
        return response;
    }

    /** One point per minute for the last {@code minutes} minutes, including minutes with no traffic. */
    public List<TimelinePointResponse> timeline(Long organizationId, int minutes) {
        Instant currentMinute = Instant.now().truncatedTo(ChronoUnit.MINUTES);
        Instant start = currentMinute.minus(minutes - 1L, ChronoUnit.MINUTES);

        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.match(criteria(organizationId, start, currentMinute.plus(1, ChronoUnit.MINUTES))),
                Aggregation.group("minuteBucket")
                        .count().as("requests")
                        .sum(countWhen(statusAtLeast(400))).as("errors"));

        Map<Instant, Document> byMinute = new HashMap<Instant, Document>();
        for(Document row : mongoTemplate.aggregate(aggregation, AccessEventDocument.class, Document.class)) {
            Object minute = row.get("_id");
            if(minute instanceof Date date) {
                byMinute.put(date.toInstant(), row);
            }
        }

        List<TimelinePointResponse> points = new ArrayList<TimelinePointResponse>();
        for(Instant minute = start; !minute.isAfter(currentMinute); minute = minute.plus(1, ChronoUnit.MINUTES)) {
            Document row = byMinute.get(minute);
            points.add(new TimelinePointResponse(minute,
                    row == null ? 0 : longValue(row, "requests"),
                    row == null ? 0 : longValue(row, "errors")));
        }
        return points;
    }

    public List<AccessEventResponse> recentEvents(Long organizationId, int limit) {
        Query query = new Query();
        if(organizationId != null) {
            query.addCriteria(Criteria.where("organizationId").is(organizationId));
        }
        query.with(Sort.by(Sort.Direction.DESC, "timestamp")).limit(limit);

        List<AccessEventResponse> response = new ArrayList<AccessEventResponse>();
        for(AccessEventDocument document : mongoTemplate.find(query, AccessEventDocument.class)) {
            response.add(AccessEventResponse.from(document));
        }
        return response;
    }

    private Criteria criteria(Long organizationId, Instant from, Instant to) {
        Criteria criteria = Criteria.where("timestamp").gte(from).lt(to);
        if(organizationId != null) {
            criteria = criteria.and("organizationId").is(organizationId);
        }
        return criteria;
    }

    /** $cond: [condition, 1, 0] - summing it counts the documents where condition is true. */
    private static AggregationExpression countWhen(AggregationExpression condition) {
        return ConditionalOperators.when(condition).then(1).otherwise(0);
    }

    private static AggregationExpression statusBelow(int status) {
        return ComparisonOperators.Lt.valueOf("statusCode").lessThanValue(status);
    }

    private static AggregationExpression statusAtLeast(int status) {
        return ComparisonOperators.Gte.valueOf("statusCode").greaterThanEqualToValue(status);
    }

    private static long longValue(Document document, String field) {
        Object value = document == null ? null : document.get(field);
        return value instanceof Number number ? number.longValue() : 0;
    }

    private static double doubleValue(Document document, String field) {
        Object value = document == null ? null : document.get(field);
        return value instanceof Number number ? number.doubleValue() : 0;
    }

    private static Instant instantValue(Document document, String field) {
        Object value = document.get(field);
        return value instanceof Date date ? date.toInstant() : null;
    }

    private static double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
