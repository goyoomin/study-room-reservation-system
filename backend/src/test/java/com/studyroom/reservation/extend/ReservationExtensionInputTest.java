package com.studyroom.reservation.extend;

import static org.assertj.core.api.Assertions.*;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.json.JsonMapper;

class ReservationExtensionInputTest {
    final JsonMapper json=JsonMapper.builder().build();
    @Test void readsAnOffsetTimestampAsAnAbsoluteEndWithoutRounding() {
        assertThat(ReservationExtensionInput.parse(json.readTree("{\"endAt\":\"2027-01-05T12:00:00.000000001+09:00\"}")).endAt()).isEqualTo(Instant.parse("2027-01-05T03:00:00.000000001Z"));
        assertThat(ReservationExtensionInput.parse(json.readTree("{\"endAt\":\"2027-01-05T03:00:00Z\"}")).endAt()).isEqualTo(Instant.parse("2027-01-05T03:00:00Z"));
    }
    @ParameterizedTest @ValueSource(strings={"2027-01-05T12:00+09:00","2027-01-05T12:00:00+09:00:30","2027-01-05T12:00:00","+10000-01-05T12:00:00Z","2027-02-30T12:00:00Z","broken","2027-01-05T12:00:00.1234567890Z"})
    void rejectsTimestampsOutsideTheOpenApiRfc3339Contract(String value) {
        assertThatThrownBy(()->ReservationExtensionInput.parse(json.valueToTree(java.util.Map.of("endAt",value)))).isInstanceOf(ExtensionFailure.class).satisfies(e->{assertThat(((ExtensionFailure)e).status()).isEqualTo(HttpStatus.BAD_REQUEST);assertThat(((ExtensionFailure)e).code()).isEqualTo("VALIDATION_ERROR");assertThat(e.getMessage()).doesNotContain(value);});
    }
    @ParameterizedTest @ValueSource(strings={"{}","null","[]","{\"endAt\":null}","{\"endAt\":42}","{\"endAt\":true}","{\"endAt\":\"2027-01-05T03:00:00Z\",\"memberId\":\"1\"}"})
    void rejectsExtraMissingAndCoercedFields(String raw) {
        assertThatThrownBy(()->ReservationExtensionInput.parse(json.readTree(raw))).isInstanceOf(ExtensionFailure.class);
    }
    @ParameterizedTest @ValueSource(strings={"0","01","-1","+1","1.0","letters","9223372036854775808","999999999999999999999999999999999999"})
    void rejectsNonCanonicalOrOverflowingIdentifiers(String raw) {
        assertThatThrownBy(()->ReservationExtensionInput.id(raw)).isInstanceOf(ExtensionFailure.class);
    }
    @Test void acceptsBigintStringBoundariesWithoutJavaScriptRounding() {
        assertThat(ReservationExtensionInput.id("9007199254740993")).isEqualTo(9007199254740993L);
        assertThat(ReservationExtensionInput.id("9223372036854775807")).isEqualTo(Long.MAX_VALUE);
        assertThatThrownBy(()->ReservationExtensionInput.id(null)).isInstanceOf(ExtensionFailure.class);
        assertThatThrownBy(()->ReservationExtensionInput.parse(null)).isInstanceOf(ExtensionFailure.class);
    }
}
