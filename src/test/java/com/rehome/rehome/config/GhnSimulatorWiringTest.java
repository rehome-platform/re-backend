package com.rehome.rehome.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.rehome.rehome.controller.GhnSimulatorController;
import com.rehome.rehome.repository.AccountRepository;
import com.rehome.rehome.repository.OrderRepository;
import com.rehome.rehome.repository.ReturnRequestRepository;
import com.rehome.rehome.service.GhnSimulatorService;
import com.rehome.rehome.service.GhnWebhookService;
import com.rehome.rehome.serviceImpl.GhnSimulatorServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * Công cụ giả lập GHN chỉ được tồn tại khi bật {@code app.demo.ghn-simulator-enabled=true}.
 * Mặc định (bản chạy thật) không có bean nào → endpoint 404, không ai "bắn" trạng thái giao hàng được.
 */
class GhnSimulatorWiringTest {

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withBean(AccountRepository.class, () -> mock(AccountRepository.class))
                .withBean(OrderRepository.class, () -> mock(OrderRepository.class))
                .withBean(ReturnRequestRepository.class, () -> mock(ReturnRequestRepository.class))
                .withBean(GhnWebhookService.class, () -> mock(GhnWebhookService.class))
                .withUserConfiguration(GhnSimulatorServiceImpl.class, GhnSimulatorController.class);
    }

    @Test
    void disabledByDefault() {
        runner().run(context -> assertThat(context)
                .hasNotFailed()
                .doesNotHaveBean(GhnSimulatorService.class)
                .doesNotHaveBean(GhnSimulatorController.class));
    }

    @Test
    void explicitlyDisabled() {
        runner().withPropertyValues("app.demo.ghn-simulator-enabled=false")
                .run(context -> assertThat(context)
                        .doesNotHaveBean(GhnSimulatorService.class)
                        .doesNotHaveBean(GhnSimulatorController.class));
    }

    @Test
    void enabled_registersServiceAndController() {
        runner().withPropertyValues("app.demo.ghn-simulator-enabled=true")
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .hasSingleBean(GhnSimulatorService.class)
                        .hasSingleBean(GhnSimulatorController.class));
    }
}
