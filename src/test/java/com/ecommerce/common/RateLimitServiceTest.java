package com.ecommerce.common;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitServiceTest {

    @Test
    void shouldRejectRequestsPastLimit() {
        RateLimitService service = new RateLimitService(true, 2, 1, 60);

        assertThat(service.decide("apiKey:demo", false).allowed()).isTrue();
        assertThat(service.decide("apiKey:demo", false).allowed()).isTrue();
        assertThat(service.decide("apiKey:demo", false).allowed()).isFalse();
    }
}
