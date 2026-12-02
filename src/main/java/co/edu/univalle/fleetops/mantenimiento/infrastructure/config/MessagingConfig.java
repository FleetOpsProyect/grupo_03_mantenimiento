package co.edu.univalle.fleetops.mantenimiento.infrastructure.config;

import co.edu.univalle.fleetops.mantenimiento.domain.port.out.EventPublisherPort;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.messaging.NoOpEventPublisherAdapter;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.messaging.SnsEventPublisherAdapter;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.awspring.cloud.sns.core.SnsTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Chooses the event publisher.
 *
 * <p>The SnsTemplate is resolved through an ObjectProvider when this bean is created. By then every
 * auto-configuration has registered its beans, so the real adapter is used whenever SNS is enabled.
 */
@Configuration
public class MessagingConfig {

    private static final Logger LOG = LoggerFactory.getLogger(MessagingConfig.class);

    @Bean
    public EventPublisherPort eventPublisher(
            ObjectProvider<SnsTemplate> snsTemplate,
            ObjectProvider<ObjectMapper> objectMapper,
            @Value("${spring.cloud.aws.sns.enabled:true}") boolean snsEnabled,
            @Value("${aws.messaging.sns.topic-arn:}") String topicArn) {
        SnsTemplate template = snsEnabled ? snsTemplate.getIfAvailable() : null;
        if (template == null) {
            LOG.warn("AWS SNS deshabilitado o sin SnsTemplate: los eventos no se publicarán (NoOpEventPublisherAdapter)");
            return new NoOpEventPublisherAdapter();
        }
        LOG.info("Publicando eventos en AWS SNS (topic por defecto: {})", topicArn.isBlank() ? "<no configurado>" : topicArn);
        return new SnsEventPublisherAdapter(template, objectMapper.getIfAvailable(ObjectMapper::new), topicArn);
    }
}
