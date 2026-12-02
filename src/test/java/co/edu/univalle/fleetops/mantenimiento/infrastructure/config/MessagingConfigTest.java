package co.edu.univalle.fleetops.mantenimiento.infrastructure.config;

import co.edu.univalle.fleetops.mantenimiento.domain.port.out.EventPublisherPort;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.messaging.NoOpEventPublisherAdapter;
import co.edu.univalle.fleetops.mantenimiento.infrastructure.adapter.out.messaging.SnsEventPublisherAdapter;
import io.awspring.cloud.sns.core.SnsTemplate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * The real SnsTemplate comes from an auto-configuration, which Spring processes after the
 * application's own configuration. The fake auto-configuration below reproduces that order.
 */
class MessagingConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(MessagingConfig.class)
            .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class));

    @Test
    @DisplayName("Registers the SNS adapter when an auto-configured SnsTemplate exists")
    void shouldUseSnsAdapterWhenSnsTemplateIsAutoConfigured() {
        runner.withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class, FakeSnsAutoConfiguration.class))
                .withPropertyValues("aws.messaging.sns.topic-arn=arn:aws:sns:us-east-2:000000000000:events.fifo")
                .run(context -> {
                    assertThat(context).hasSingleBean(EventPublisherPort.class);
                    assertThat(context.getBean(EventPublisherPort.class)).isInstanceOf(SnsEventPublisherAdapter.class);
                });
    }

    @Test
    @DisplayName("Falls back to the no-op publisher when SNS is disabled")
    void shouldUseNoOpWhenSnsIsDisabled() {
        runner.withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class, FakeSnsAutoConfiguration.class))
                .withPropertyValues("spring.cloud.aws.sns.enabled=false")
                .run(context -> assertThat(context.getBean(EventPublisherPort.class))
                        .isInstanceOf(NoOpEventPublisherAdapter.class));
    }

    @Test
    @DisplayName("Falls back to the no-op publisher when there is no SnsTemplate")
    void shouldUseNoOpWhenThereIsNoSnsTemplate() {
        runner.run(context -> assertThat(context.getBean(EventPublisherPort.class))
                .isInstanceOf(NoOpEventPublisherAdapter.class));
    }

    @Configuration(proxyBeanMethods = false)
    static class FakeSnsAutoConfiguration {

        @Bean
        SnsTemplate snsTemplate() {
            return mock(SnsTemplate.class);
        }
    }
}
