package com.bipasha.trim.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.actuate.health.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.backoff.FixedBackOff;

@Component
@Profile("distributed")
public class Delivery {
  static final String TOPIC = "url-click-events";
  private final JdbcTemplate db;
  private final TransactionTemplate tx;
  private final KafkaTemplate<String, String> producer;
  private final MeterRegistry metrics;
  private final ObjectMapper json;
  private final Clicks clicks;
  private final boolean worker;

  public Delivery(
      JdbcTemplate db,
      TransactionTemplate tx,
      KafkaTemplate<String, String> producer,
      MeterRegistry metrics,
      ObjectMapper json,
      Clicks clicks,
      org.springframework.core.env.Environment env) {
    this.db = db;
    this.tx = tx;
    this.producer = producer;
    this.metrics = metrics;
    this.json = json;
    this.clicks = clicks;
    worker = env.matchesProfiles("worker");
  }

  @Bean
  static NewTopic clickTopic() {
    return TopicBuilder.name(TOPIC).partitions(6).replicas(1).build();
  }

  @Bean
  static NewTopic deadTopic() {
    return TopicBuilder.name(TOPIC + ".DLT").partitions(6).replicas(1).build();
  }

  @Bean
  static DefaultErrorHandler retry(KafkaTemplate<String, String> kafka, MeterRegistry metrics) {
    var recoverer =
        new DeadLetterPublishingRecoverer(
            kafka,
            (record, exception) -> {
              metrics.counter("trim.kafka.dead").increment();
              return new TopicPartition(TOPIC + ".DLT", record.partition());
            });
    recoverer.setFailIfSendResultIsError(true);
    return new DefaultErrorHandler(recoverer, new FixedBackOff(1000, 3));
  }

  @Bean
  HealthIndicator kafkaHealth() {
    return () -> {
      try {
        return producer.partitionsFor(TOPIC).isEmpty()
            ? Health.down().build()
            : Health.up().build();
      } catch (Exception e) {
        return Health.down().build();
      }
    };
  }

  record Pending(UUID id, String payload) {}

  @Scheduled(fixedDelay = 200)
  public void publish() {
    if (worker) return;
    try {
      tx.executeWithoutResult(
          state -> {
            List<Pending> batch =
                db.query(
                    "select event_id,payload from outbox_events order by created_at limit 100 for"
                        + " update skip locked",
                    (rs, n) -> new Pending(rs.getObject(1, UUID.class), rs.getString(2)));
            if (batch.isEmpty()) return;
            var sends =
                batch.stream().map(e -> producer.send(TOPIC, e.id.toString(), e.payload)).toList();
            try {
              java.util.concurrent.CompletableFuture.allOf(
                      sends.toArray(java.util.concurrent.CompletableFuture[]::new))
                  .get(20, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
              Thread.currentThread().interrupt();
              throw new IllegalStateException(ex);
            } catch (Exception ex) {
              throw new IllegalStateException(ex);
            }
            db.batchUpdate(
                "delete from outbox_events where event_id=?",
                batch.stream().map(e -> new Object[] {e.id}).toList());
          });
    } catch (RuntimeException ex) {
      metrics.counter("trim.kafka.publish.failures").increment();
    }
  }

  @KafkaListener(topics = TOPIC, autoStartup = "${trim.consumer:false}", concurrency = "2")
  public void receive(String payload) throws Exception {
    try {
      clicks.consume(json.readValue(payload, Clicks.Event.class));
    } catch (Exception ex) {
      metrics.counter("trim.kafka.consume.failures").increment();
      throw ex;
    }
  }
}
