package com.epam_final_project.trainerworkload.messaging;

import jakarta.jms.ConnectionFactory;
import org.apache.activemq.RedeliveryPolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.jms.DefaultJmsListenerContainerFactoryConfigurer;
import org.springframework.boot.autoconfigure.jms.activemq.ActiveMQConnectionFactoryCustomizer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jms.config.DefaultJmsListenerContainerFactory;
import org.springframework.util.ErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

/**
 * Consumer side of the workload queue. Everything ActiveMQ-related is created by Spring Boot (connection
 * factory, listener containers, {@code JmsTemplate}); this class only adjusts it:
 * <ul>
 *   <li>{@value #LISTENER_FACTORY}: Boot's defaults and {@code spring.jms.listener.*} (concurrency per profile)
 *       plus a <b>transacted session</b>. A message is acknowledged only when the listener returns normally;
 *       when it throws, the session rolls back and the broker redelivers. Forwarding a message to the DLQ with
 *       {@code JmsTemplate} inside the listener joins the same session, so "send to DLQ" and "acknowledge the
 *       original" commit together. Not configurable on purpose: the DLQ handling relies on it.</li>
 *   <li>A {@link RedeliveryPolicy} with exponential backoff between deliveries. Its
 *       {@code maximumRedeliveries} is only a safety net: the listener moves a message to the DLQ itself on its
 *       {@code max-delivery-attempts}-th delivery. If even that keeps failing, the ActiveMQ client gives up one
 *       delivery later and the broker puts the message in its default {@code ActiveMQ.DLQ}, so nothing loops
 *       forever.</li>
 *   <li>A small queue prefetch ({@code app.jms.queue-prefetch}), so that competing consumers share a backlog
 *       instead of the first one taking it all.</li>
 * </ul>
 * No {@code MessageConverter} bean is defined: the listener gets the raw text and parses it itself
 * ({@link WorkloadMessageReader}), so that malformed JSON is a dead-letter case and not a conversion error
 * thrown before the listener runs.
 */
@Configuration
@EnableConfigurationProperties(WorkloadJmsProperties.class)
public class WorkloadJmsConfig {

    public static final String LISTENER_FACTORY = "workloadListenerContainerFactory";

    private static final Logger log = LoggerFactory.getLogger(WorkloadJmsConfig.class);

    @Bean
    public ActiveMQConnectionFactoryCustomizer workloadConnectionFactoryCustomizer(WorkloadJmsProperties properties) {
        return connectionFactory -> {
            RedeliveryPolicy policy = connectionFactory.getRedeliveryPolicy();
            WorkloadJmsProperties.Redelivery redelivery = properties.redelivery();
            policy.setInitialRedeliveryDelay(redelivery.initialDelay().toMillis());
            policy.setRedeliveryDelay(redelivery.initialDelay().toMillis());
            policy.setUseExponentialBackOff(true);
            policy.setBackOffMultiplier(redelivery.multiplier());
            policy.setMaximumRedeliveryDelay(redelivery.maxDelay().toMillis());
            // Redeliveries after the first delivery: one more than the listener needs (safety net, see above)
            policy.setMaximumRedeliveries(properties.maxDeliveryAttempts());
            connectionFactory.getPrefetchPolicy().setQueuePrefetch(properties.queuePrefetch());
        };
    }

    @Bean(name = LISTENER_FACTORY)
    public DefaultJmsListenerContainerFactory workloadListenerContainerFactory(
            DefaultJmsListenerContainerFactoryConfigurer configurer, ConnectionFactory connectionFactory) {
        DefaultJmsListenerContainerFactory factory = new DefaultJmsListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setSessionTransacted(true);
        factory.setErrorHandler(listenerErrorHandler());
        // Reconnect to the broker with growing pauses (1 s, 2 s, ... 30 s) instead of every 5 s forever
        ExponentialBackOff reconnect = new ExponentialBackOff(1_000, 2.0);
        reconnect.setMaxInterval(30_000);
        factory.setBackOff(reconnect);
        return factory;
    }

    /**
     * Called after the listener threw, i.e. for a message that will be redelivered. The listener has logged the
     * cause already, so a one-line warning without a stack trace is enough here.
     */
    static ErrorHandler listenerErrorHandler() {
        return error -> log.warn("Workload message rolled back for redelivery: {}",
                error.getCause() != null ? error.getCause().toString() : error.toString());
    }
}
