package com.ecommerce.service;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ABTestServiceTest {

    private final ABTestService service = new ABTestService();

    @Test
    void shouldAssignStableBucketForSameInput() {
        Map<String, Object> first = service.assign("user-1", "rec_strategy");
        Map<String, Object> second = service.assign("user-1", "rec_strategy");

        assertEquals(first, second);
    }

    @Test
    void shouldRejectBlankUserId() {
        assertThrows(IllegalArgumentException.class, () -> service.assign(" ", "rec_strategy"));
    }
}
