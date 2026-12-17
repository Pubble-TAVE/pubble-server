package com.pubble.pubble_server.global.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

@JsonTest
@Import(JacksonConfig.class)
class JacksonConfigTest {

    @Autowired
    private ObjectMapper objectMapper;

    record TimeHolder(LocalDateTime time) {
    }

    @Test
    void LocalDateTime은_소수점_초_없이_KST_오프셋을_붙여_직렬화() throws Exception {
        LocalDateTime time = LocalDateTime.of(2026, 12, 7, 14, 21, 30, 123_456_789);

        assertThat(objectMapper.writeValueAsString(time)).isEqualTo("\"2026-12-07T14:21:30+09:00\"");
    }

    @Test
    void 자정과_0초도_초_단위까지_직렬화() throws Exception {
        LocalDateTime midnight = LocalDateTime.of(2026, 1, 1, 0, 0);

        assertThat(objectMapper.writeValueAsString(midnight)).isEqualTo("\"2026-01-01T00:00:00+09:00\"");
    }

    @Test
    void 시간_필드가_null이어도_예외_없이_직렬화() throws Exception {
        assertThat(objectMapper.writeValueAsString(new TimeHolder(null))).isEqualTo("{\"time\":null}");
    }

    @Test
    void 테스트_JVM_기본_시간대는_KST() {
        assertThat(TimeZone.getDefault().toZoneId()).isEqualTo(ZoneId.of("Asia/Seoul"));
    }
}
